#!/usr/bin/env python3
# KueTV's cloud recorder. Records what KueTV sends it at the set times, free version of a channel first, and serves
# the recordings to KueTV with seeking. Python 3 and ffmpeg only.
import hmac, json, os, re, shutil, subprocess, sys, tempfile, threading, time, urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

VERSION = 5  # shown in the log and to KueTV; one more with each change to what it does
CONF = os.environ.get("KUETV_CONF", "/etc/kuetv-recorder.conf")
conf = json.load(open(CONF))
KEY = conf["key"]
PORT = int(conf.get("port", 8090))
DIR = conf.get("dir", "/var/lib/kuetv")
KEEP_FREE_GB = float(conf.get("keep_free_gb", 8))
BEFORE, AFTER = 30, int(conf.get("after", 120))  # seconds started early and kept on after
os.makedirs(os.path.join(DIR, "rec"), exist_ok=True)
lock = threading.RLock()
running = {}  # plan id -> info
procs = {}  # plan id -> the ffmpeg recording it
halts = {}  # plan id -> "keep" or "drop": stopped by hand


def path(name):
    return os.path.join(DIR, name)


def load(name, empty):
    try:
        return json.load(open(path(name)))
    except Exception:
        return empty


def save(name, value):
    tmp = path(name + ".tmp")
    json.dump(value, open(tmp, "w"))
    os.replace(tmp, path(name))


def log(*words):
    print(time.strftime("%Y-%m-%d %H:%M:%S"), *words, flush=True)


def free_gb():
    return shutil.disk_usage(DIR).free / 1e9


def tidy():
    """Keeps room: deletes the oldest watched recordings first, then the oldest."""
    with lock:
        recs = load("recordings.json", [])
        while recs and free_gb() < KEEP_FREE_GB:
            watched = [r for r in recs if r.get("watched")]
            gone = min(watched or recs, key=lambda r: r["start"])
            recs.remove(gone)
            try:
                os.remove(path("rec/" + gone["file"]))
            except OSError:
                pass
            log("tidied away", gone["title"])
        save("recordings.json", recs)


class TsRejoin:
    """Joins a live MPEG-TS channel back onto a recording without repeating any of it.

    After a drop, providers start the new connection with the last few seconds they already sent, and ffmpeg's own
    reconnect does the same. Passes the stream on in whole 188-byte packets, noting the newest PTS of each stream;
    after rejoin(), each stream is left out until a frame newer than the last kept, the picture first. A new timeline
    (far behind) or anything not MPEG-TS passes straight on. The same as TsRejoin.kt in the app.
    """
    WRAP = 1 << 33
    NEW_TIMELINE = 60 * 90000

    def __init__(self, most_left_out=48 << 20):
        self.most = most_left_out
        self.carry = b""
        self.newest = {}
        self.held = set()
        self.lead = -1
        self.lead_picture = False
        self.leaving = False
        self.not_ts = False
        self.unmatched = 0
        self.left_out = 0
        self.seconds = 0.0  # of the programme really received; gaps not counted

    def rejoin(self):
        self.carry = b""
        self.left_out = 0
        if self.not_ts or self.lead < 0:
            return
        self.leaving = True
        self.held = set(self.newest)

    @classmethod
    def signed(cls, d):
        m = d % cls.WRAP
        return m - cls.WRAP if m >= cls.WRAP // 2 else m

    def keep(self, p):
        pid = ((p[1] & 0x1F) << 8) | p[2]
        start = p[1] & 0x40
        control = (p[3] >> 4) & 3
        pts, stream = -1, -1
        if start and control & 1:
            s = 4 + (1 + p[4] if control & 2 else 0)
            if s + 14 <= 188 and p[s] == 0 and p[s + 1] == 0 and p[s + 2] == 1:
                stream = p[s + 3]
                if 0xBD <= stream <= 0xEF and p[s + 7] & 0x80:
                    # Decoding time when given (B-frames make the presentation time go back and forth), else presentation.
                    k = s + 14 if p[s + 7] & 0x40 and s + 19 <= 188 else s + 9
                    b = p[k:k + 5]
                    pts = ((b[0] >> 1) & 7) << 30 | b[1] << 22 | (b[2] >> 1) << 15 | b[3] << 7 | b[4] >> 1
        if self.leaving:
            if pts >= 0 and pid in self.held:
                ahead = self.signed(pts - self.newest[pid])
                if ahead < -self.NEW_TIMELINE:
                    self.held.clear()
                    self.leaving = False
                elif ahead > 0 and (pid == self.lead or self.lead not in self.held):
                    self.held.discard(pid)
            keep = not self.leaving or (self.lead not in self.held and pid not in self.held)
            if self.leaving and self.lead not in self.held and not self.held:
                self.leaving = False
            if not keep:
                self.left_out += 188
                if self.left_out > self.most:
                    self.held.clear()
                    self.leaving = False
                return False
        if pts >= 0:
            if pid == self.lead and pid in self.newest:
                step = self.signed(pts - self.newest[pid]) / 90000
                if 0 < step <= 1.5:
                    self.seconds += step
            self.newest[pid] = pts
            picture = 0xE0 <= stream <= 0xEF
            if self.lead < 0 or (picture and not self.lead_picture):
                self.lead, self.lead_picture = pid, picture
        return True

    def feed(self, data):
        """What of [data] goes into the recording."""
        if self.not_ts:
            return data
        data = self.carry + data
        out = bytearray()
        at, n = 0, len(data)
        while at + 188 <= n:
            if data[at] != 0x47:
                at += 1
                self.unmatched += 1
                if self.unmatched > 65536 and not self.newest:
                    self.not_ts = True
                    out += data[at:]
                    self.carry = b""
                    return bytes(out)
                continue
            p = data[at:at + 188]
            if self.keep(p):
                out += p
            at += 188
        self.carry = data[at:]
        return bytes(out)


def reason(said):
    """What went wrong, from ffmpeg's own words, in a few plain ones. Never an address: those hold the login."""
    text = re.sub(r"\S+://\S+", "", said)
    for sign, words in (("401", "login refused"), ("403", "refused by the provider"), ("404", "channel not found"), ("451", "blocked"),
                        ("458", "provider already in use"), ("509", "provider already in use"), ("5XX", "provider error"), ("timed out", "no answer"),
                        ("refused", "no answer"), ("resolve", "address not found"), ("Invalid data", "not a video stream")):
        if sign in text:
            return words
    return "no picture sent"


def ep_of(plan):
    """The episode's mark, only for a series set to record: a programme picked by itself is always recorded."""
    return plan.get("ep") if plan.get("series") else None


def remember(plan, seconds):
    """An episode recorded nearly whole is never recorded again, even once deleted."""
    length = max((plan["stop"] - plan["start"]) / 1000, 1)
    if plan.get("ep") and seconds >= length * 0.9:
        with lock:
            have = load("have.json", {})
            have[plan["ep"]] = int(time.time() * 1000)
            save("have.json", have)


def later(plan, name, seconds):
    """A recording with gaps, or none at all: the provider's own kept copy is fetched overnight."""
    length = max((plan["stop"] - plan["start"]) / 1000, 1)
    if not plan.get("catchup") or seconds >= length * 0.99:
        return False
    with lock:
        jobs = [j for j in load("fix.json", []) if j["name"] != name]
        jobs.append({"name": name, "plan": plan, "seconds": seconds, "tries": 0})
        save("fix.json", jobs)
    log("will fetch a clean copy of", plan["title"], "overnight; got", int(seconds), "of", int(length), "s")
    return True


def still(f, at):
    """Whether what was recorded from byte [at] of [f] is a card, not a channel: a picture that doesn't change, or half a
    minute with no sound at all. Free versions show one when they are off."""
    src = "subfile,,start,%d,end,0,,:%s" % (at // 188 * 188, f)
    low = ["nice", "-n", "15", "ffmpeg", "-hide_banner", "-nostats"]
    try:
        v = subprocess.run(low + ["-loglevel", "error", "-skip_frame", "nokey", "-i", src, "-t", "40", "-an", "-vf", "scale=32:18,format=gray", "-f", "rawvideo", "pipe:1"],
                           stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=120).stdout
        size = 32 * 18
        shots = [v[k:k + size] for k in range(0, len(v) - size + 1, size)]
        if len(shots) >= 4 and max(sum(abs(a - b) for a, b in zip(shots[0], x)) / size for x in shots[1:]) < 3:
            return "a still picture"
        a = subprocess.run(low + ["-i", src, "-t", "40", "-vn", "-af", "volumedetect", "-f", "null", "-"],
                           stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=120).stderr.decode("utf-8", "replace")
        loud = re.search(r"max_volume: (-?[\d.]+|-inf) dB", a)
        if loud and (loud.group(1) == "-inf" or float(loud.group(1)) < -60):
            return "no sound"
    except Exception as e:
        log("couldn't check the picture:", e)
    return ""


def bad_now():
    """The free addresses found showing a card in the last day."""
    since = time.time() - 24 * 3600
    return {u: t for u, t in load("bad.json", {}).items() if t > since}


def photo(rec):
    """A picture from the recording itself, about a third of the way in."""
    f, jpg = path("rec/" + rec["file"]), path("rec/" + rec["id"] + ".jpg")
    length = max((rec["stop"] - rec["start"]) / 1000, 60)
    for part in (0.35, 0.1, 0):
        try:
            subprocess.run(["nice", "-n", "15", "ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-ss", str(int(length * part)), "-skip_frame", "nokey", "-i", f,
                            "-an", "-vf", "thumbnail=12,scale=480:-2", "-frames:v", "1", "-q:v", "5", "-f", "image2", jpg + ".new"],
                           stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=180)
        except subprocess.TimeoutExpired:
            pass
        if os.path.exists(jpg + ".new") and os.path.getsize(jpg + ".new") > 1000:
            os.replace(jpg + ".new", jpg)
            return True
    return False


def photographer():
    """One at a time, a photo for each recording that has none; and any left from deleted ones cleared."""
    tried = {}
    while True:
        time.sleep(20)
        try:
            with lock:
                recs = load("recordings.json", [])
            ids = {r["id"] for r in recs}
            for n in os.listdir(path("rec")):
                if n.endswith(".jpg") and n[:-4] not in ids:
                    os.remove(path("rec/" + n))
            for rec in recs:
                if not os.path.exists(path("rec/" + rec["id"] + ".jpg")) and tried.get(rec["id"], 0) < 2:
                    tried[rec["id"]] = tried.get(rec["id"], 0) + 1
                    photo(rec)
                    break
        except Exception as e:
            log("photographer:", e)


def halt(pid, how):
    """Stops a recording being made now: "keep" what there is, or "drop" it."""
    if pid not in running:
        return False
    halts[pid] = how
    p = procs.get(pid)
    if p:
        try:
            p.kill()
        except OSError:
            pass
    return True


def record(plan):
    """Records one plan to its stop time, from the first of its addresses that plays; on a break, carries on."""
    pid = str(plan["id"])
    name = pid + "-" + str(int(plan["start"] / 1000)) + ".ts"
    out = path("rec/" + name)
    stop = plan["stop"] / 1000 + AFTER
    urls = [u for u in plan.get("urls", []) if u] or [plan.get("url", "")]
    free = set(urls[:plan.get("free", 0)])
    bad = bad_now()
    # A free version found showing a card today goes to the back.
    urls = [u for u in urls if u not in bad] + [u for u in urls if u in bad]
    ua = plan.get("ua") or "KueTV"
    tidy()
    log("recording", plan["title"], "on", plan.get("channel"), "with", len(urls), "addresses")
    i, fails = 0, 0
    joining = TsRejoin()
    runs = 0
    why = {}  # address number -> why it gave nothing
    with open(out, "r+b" if os.path.exists(out) else "w+b") as f, tempfile.TemporaryFile() as said:
        while time.time() < stop - 5 and pid not in halts:
            url = urls[i % len(urls)]
            if url in bad and any(u not in bad for u in urls):
                i += 1
                continue
            left = int(stop - time.time())
            before = f.tell()
            # Each ffmpeg starts on a fresh connection: the provider may send its last few seconds again.
            if runs:
                joining.rejoin()
            runs += 1
            # The channel's own times kept (-copyts), so what is sent again can be known and left out. The limit (-t)
            # goes before -i: after it, with -copyts, it is measured on the channel's own clock, long past it already,
            # and nothing at all is written.
            cmd = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-user_agent", ua, "-rw_timeout", "20000000", "-t", str(left),
                   "-i", url, "-map", "0:v?", "-map", "0:a?", "-map", "0:s?", "-c", "copy", "-copyts", "-f", "mpegts", "pipe:1"]
            said.seek(0)
            said.truncate()
            p = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=said)
            procs[pid] = p
            if pid in halts:
                p.kill()
            running[pid]["source"] = i % len(urls)
            # On the provider's one connection, or on a free version: KueTV keeps off the provider in the first case.
            if "free" in plan:
                running[pid]["provider"] = url not in free
            # A free version is looked at after 40 seconds: a card means the next address, and what was kept of it goes.
            began, looked = time.time(), []
            while True:
                chunk = p.stdout.read1(1 << 18)
                if not chunk:
                    break
                f.write(joining.feed(chunk))
                if url in free and len(urls) > 1 and not looked and time.time() - began > 40 and url not in bad:
                    looked.append(None)
                    f.flush()
                    threading.Thread(target=lambda b=before: looked.append(still(out, b)), daemon=True).start()
                if len(looked) > 1 and looked[1]:
                    p.kill()
                    break
            p.wait()
            if len(looked) > 1 and looked[1] and pid not in halts:
                log("a card, not the channel, on address", i % len(urls), "of", plan.get("channel"), "-", looked[1])
                why[i % len(urls)] = "the free version is off"
                bad[url] = time.time()
                with lock:
                    save("bad.json", dict(bad_now(), **{url: time.time()}))
                f.seek(before)
                f.truncate()
                joining = TsRejoin()
                i += 1
                continue
            if joining.left_out:
                log("joined again on", plan.get("channel"), "and left out", joining.left_out, "bytes sent twice")
            got = f.tell() - before
            if time.time() >= stop - 5:
                break
            # Nothing came: the next address; something came then stopped: the same again after a pause.
            if got < 64_000:
                said.seek(0)
                why[i % len(urls)] = reason(said.read(20_000).decode("utf-8", "replace"))
                i += 1
                fails += 1
                if fails >= len(urls) * 3:
                    time.sleep(30)
                    fails = 0
            time.sleep(3)
        size = f.tell()
    halted = halts.pop(pid, None)
    procs.pop(pid, None)
    if halted == "drop":
        with lock:
            running.pop(pid, None)
        try:
            os.remove(out)
        except OSError:
            pass
        log("stopped by hand and dropped:", plan["title"])
        return
    fixing = not halted and later(plan, name, joining.seconds if size >= 500_000 else 0)
    with lock:
        running.pop(pid, None)
        if size < 500_000:
            try:
                os.remove(out)
            except OSError:
                pass
            because = ", ".join(dict.fromkeys(why.values())) or "no picture sent"
            log("nothing recorded for", plan["title"], "because", because)
            failed = load("failed.json", [])
            failed.append({"id": plan["id"], "title": plan["title"], "channel": plan.get("channel", ""), "start": plan["start"], "at": int(time.time() * 1000), "why": because + (", trying catch-up tonight" if fixing else "")})
            save("failed.json", failed[-50:])
            return
        if not halted:
            remember(plan, joining.seconds)
        recs = load("recordings.json", [])
        recs = [r for r in recs if r["file"] != name]
        recs.append({"id": name[:-3], "file": name, "title": plan["title"], "channel": plan.get("channel", ""),
                     "start": plan["start"], "stop": plan["stop"], "bytes": size, "watched": False,
                     "seconds": int(joining.seconds), "fixing": fixing, "about": plan.get("about", ""), "series": bool(plan.get("series"))})
        save("recordings.json", recs)
    log("recorded", plan["title"], round(size / 1e9, 2), "GB")


def fetch(job):
    """The provider's kept copy of one programme, whole; put in place of the recording when more of it came."""
    plan, name = job["plan"], job["name"]
    length = (plan["stop"] - plan["start"]) / 1000
    out, new = path("rec/" + name), path("rec/" + name + ".new")
    joining, runs = TsRejoin(most_left_out=1 << 40), 0
    ends = time.time() + length + 1800
    log("fetching a clean copy of", plan["title"])
    with open(new, "wb") as f, tempfile.TemporaryFile() as said:
        while runs < 4 and joining.seconds < length and time.time() < ends and quiet(300):
            if runs:
                joining.rejoin()
                time.sleep(10)
            runs += 1
            cmd = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-user_agent", plan.get("ua") or "KueTV", "-rw_timeout", "30000000",
                   "-t", str(int(length + 600)), "-i", plan["catchup"], "-map", "0:v?", "-map", "0:a?", "-map", "0:s?", "-c", "copy", "-copyts", "-f", "mpegts", "pipe:1"]
            p = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=said)
            while True:
                chunk = p.stdout.read(1 << 18)
                if not chunk:
                    break
                f.write(joining.feed(chunk))
                # A recording is about to start: the provider's connection is its.
                if not quiet(60):
                    p.kill()
                    break
            p.wait()
        size = f.tell()
    if joining.seconds <= job["seconds"] + 1 or size < 500_000:
        os.remove(new)
        log("the clean copy of", plan["title"], "was no better:", int(joining.seconds), "s")
        return False
    with lock:
        os.replace(new, out)
        recs = load("recordings.json", [])
        old = next((r for r in recs if r["file"] == name), {})
        recs = [r for r in recs if r["file"] != name]
        recs.append({"id": name[:-3], "file": name, "title": plan["title"], "channel": plan.get("channel", ""), "start": plan["start"], "stop": plan["stop"],
                     "bytes": size, "watched": old.get("watched", False), "seconds": int(joining.seconds), "fixing": False,
                     "about": plan.get("about", ""), "series": bool(plan.get("series"))})
        try:
            os.remove(path("rec/" + name[:-3] + ".jpg"))
        except OSError:
            pass
        save("recordings.json", recs)
        save("failed.json", [x for x in load("failed.json", []) if x["id"] != plan["id"]])
    remember(plan, joining.seconds)
    log("clean copy of", plan["title"], "kept:", int(joining.seconds), "of", int(length), "s")
    return True


def quiet(ahead):
    """Nothing recording, and nothing about to within [ahead] seconds."""
    now = time.time() * 1000
    with lock:
        return not running and not any(p["start"] - ahead * 1000 <= now < p["stop"] for p in load("plans.json", {"plans": []})["plans"] if str(p["id"]) not in set(load("done.json", [])))


def night():
    from zoneinfo import ZoneInfo
    from datetime import datetime
    return 2 <= datetime.now(ZoneInfo("Europe/London")).hour < 7


def fixer():
    """Between 2 and 7 in the morning, one after another, the clean copies wanted."""
    while True:
        time.sleep(60)
        try:
            with lock:
                jobs = load("fix.json", [])
            if not jobs or not night() or not quiet(900):
                continue
            job = jobs[0]
            tidy()
            ok = fetch(job)
            with lock:
                jobs = [j for j in load("fix.json", []) if j["name"] != job["name"]]
                job["tries"] += 1
                if not ok and job["tries"] < 3:
                    jobs.append(job)
                else:
                    recs = load("recordings.json", [])
                    for x in recs:
                        if x["file"] == job["name"]:
                            x["fixing"] = False
                    save("recordings.json", recs)
                save("fix.json", jobs)
            if not ok:
                time.sleep(1800)
        except Exception as e:
            log("fixer:", e)


def scheduler():
    while True:
        try:
            now = time.time() * 1000
            with lock:
                done = set(load("done.json", []))
                for plan in load("plans.json", {"plans": []})["plans"]:
                    pid = str(plan["id"])
                    if pid in running or pid in done:
                        continue
                    if plan["start"] - BEFORE * 1000 <= now < plan["stop"]:
                        ep = ep_of(plan)
                        if ep and (ep in load("have.json", {}) or any(v.get("ep") == ep for v in running.values())):
                            done.add(pid)
                            save("done.json", sorted(done)[-2000:])
                            log("already have this episode of", plan["title"], "- not recorded again")
                            continue
                        running[pid] = {"title": plan["title"], "channel": plan.get("channel", ""), "start": plan["start"], "until": plan["stop"], "source": 0, "ep": ep}
                        done.add(pid)
                        save("done.json", sorted(done)[-2000:])
                        threading.Thread(target=record, args=(plan,), daemon=True).start()
        except Exception as e:
            log("scheduler:", e)
        time.sleep(10)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def allowed(self):
        q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        given = self.headers.get("X-Key") or (q.get("key") or [""])[0]
        return hmac.compare_digest(given.encode(), KEY.encode())

    def reply(self, code, value=None, text=None):
        body = (text if text is not None else json.dumps(value)).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json" if text is None else "text/plain")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def route(self):
        return urllib.parse.urlparse(self.path).path.rstrip("/") or "/"

    def do_HEAD(self):
        self.do_GET(head=True)

    def do_GET(self, head=False):
        r = self.route()
        if r == "/hello":
            return self.reply(200, text="KueTV cloud recorder")
        if not self.allowed():
            return self.reply(403, {"error": "key"})
        if r == "/api/status":
            with lock:
                plans = load("plans.json", {"at": 0, "plans": []})
                have = load("have.json", {})
                return self.reply(200, {"version": VERSION, "free_gb": round(free_gb(), 1), "plans": len(plans["plans"]), "at": plans.get("at", 0),
                                        "recording": [dict(v, id=k) for k, v in running.items()], "failed": load("failed.json", [])[-10:],
                                        "have": [p["id"] for p in plans["plans"] if ep_of(p) in have], "bad": list(bad_now()),
                                        "set": [{k: p.get(k) for k in ("id", "title", "channel", "start", "stop", "series")} for p in plans["plans"]], "fixing": len(load("fix.json", []))})
        if r == "/api/recordings":
            with lock:
                return self.reply(200, sorted(load("recordings.json", []), key=lambda x: -x["start"]))
        if r.startswith("/v/"):
            return self.video(r[3:].removesuffix(".ts"), head)
        if r.startswith("/p/"):
            return self.photo(r[3:].removesuffix(".jpg"))
        self.reply(404, {"error": "no"})

    def photo(self, rid):
        with lock:
            known = any(x["id"] == rid for x in load("recordings.json", []))
        f = path("rec/" + rid + ".jpg")
        if not known or not os.path.exists(f):
            return self.reply(404, {"error": "no"})
        body = open(f, "rb").read()
        self.send_response(200)
        self.send_header("Content-Type", "image/jpeg")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def video(self, rid, head):
        with lock:
            rec = next((x for x in load("recordings.json", []) if x["id"] == rid), None)
        live = next((k for k in running if rid.startswith(k + "-")), None)
        f = path("rec/" + rid + ".ts")
        if (rec is None and live is None) or not os.path.exists(f):
            return self.reply(404, {"error": "no"})
        size = os.path.getsize(f)
        rng = self.headers.get("Range", "")
        first, last = 0, size - 1
        partial = False
        if rng.startswith("bytes="):
            a, _, b = rng[6:].partition("-")
            if a:
                first = int(a)
                last = min(int(b), size - 1) if b else size - 1
            elif b:
                first = max(size - int(b), 0)
            partial = True
            if first > last:
                self.send_response(416)
                self.send_header("Content-Range", "bytes */%d" % size)
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
        self.send_response(206 if partial else 200)
        self.send_header("Content-Type", "video/mp2t")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(last - first + 1))
        if partial:
            self.send_header("Content-Range", "bytes %d-%d/%d" % (first, last, size))
        self.end_headers()
        if head:
            return
        with open(f, "rb") as src:
            src.seek(first)
            left = last - first + 1
            while left > 0:
                chunk = src.read(min(1 << 20, left))
                if not chunk:
                    break
                self.wfile.write(chunk)
                left -= len(chunk)

    def body(self):
        n = int(self.headers.get("Content-Length", "0") or 0)
        return json.loads(self.rfile.read(n) or b"{}")

    def do_PUT(self):
        if not self.allowed():
            return self.reply(403, {"error": "key"})
        if self.route() != "/api/plans":
            return self.reply(404, {"error": "no"})
        sent = self.body()
        with lock:
            kept = load("plans.json", {"at": 0, "plans": []})
            # An older list than the one kept (from a device that hasn't caught up) is turned away.
            if sent.get("at", 0) < kept.get("at", 0):
                return self.reply(409, {"at": kept.get("at", 0)})
            now = time.time() * 1000
            plans = [p for p in sent.get("plans", []) if p.get("stop", 0) > now]
            save("plans.json", {"at": sent.get("at", 0), "plans": plans})
        log("plans:", len(plans))
        self.reply(200, {"plans": len(plans)})

    def do_POST(self):
        if not self.allowed():
            return self.reply(403, {"error": "key"})
        r = self.route()
        if r.startswith("/api/recordings/") and r.endswith("/watched"):
            rid = r.split("/")[3]
            with lock:
                recs = load("recordings.json", [])
                for x in recs:
                    if x["id"] == rid:
                        x["watched"] = True
                save("recordings.json", recs)
            return self.reply(200, {"ok": True})
        # Set again by hand after being cancelled: recorded after all.
        if r.startswith("/api/plans/") and r.endswith("/again"):
            with lock:
                save("done.json", [x for x in load("done.json", []) if x != r.split("/")[3]])
            return self.reply(200, {"ok": True})
        self.reply(404, {"error": "no"})

    def do_DELETE(self):
        if not self.allowed():
            return self.reply(403, {"error": "key"})
        r = self.route()
        # One set to record: taken off, and stopped if it is being recorded now (?keep=1 keeps what there is of it).
        if r.startswith("/api/plans/"):
            pid = r.split("/")[3]
            keep = "keep=1" in urllib.parse.urlparse(self.path).query
            with lock:
                kept = load("plans.json", {"at": 0, "plans": []})
                kept["plans"] = [p for p in kept["plans"] if str(p["id"]) != pid]
                save("plans.json", kept)
                done = load("done.json", [])
                if pid not in done:
                    save("done.json", sorted(done + [pid])[-2000:])
            stopped = halt(pid, "keep" if keep else "drop")
            log("cancelled by hand:", pid, "(was recording)" if stopped else "")
            return self.reply(200, {"stopped": stopped})
        if r.startswith("/api/recordings/"):
            rid = r.split("/")[3]
            with lock:
                recs = load("recordings.json", [])
                gone = [x for x in recs if x["id"] == rid]
                save("recordings.json", [x for x in recs if x["id"] != rid])
                save("fix.json", [j for j in load("fix.json", []) if j["name"] != rid + ".ts"])
            for x in gone:
                try:
                    os.remove(path("rec/" + x["file"]))
                except OSError:
                    pass
            return self.reply(200, {"deleted": len(gone)})
        self.reply(404, {"error": "no"})


SOURCE = "https://raw.githubusercontent.com/kevinquinnart-bit/Kue/main/cloud-recorder/recorder.py"


def updater():
    """Every hour, while nothing is recording: if a newer recorder is on GitHub, stop, and the service starts it."""
    import urllib.request
    me = os.path.abspath(__file__)
    while True:
        time.sleep(3600)
        try:
            with lock:
                busy = bool(running) or (night() and bool(load("fix.json", [])))
            if busy:
                continue
            new = urllib.request.urlopen(SOURCE, timeout=30).read()
            if b"VERSION = " not in new or new == open(me, "rb").read():
                continue
            compile(new, me, "exec")
            with open(me + ".new", "wb") as f:
                f.write(new)
            os.replace(me + ".new", me)
            log("newer recorder found; starting it")
            os._exit(0)
        except Exception as e:
            log("update check failed:", e)


if __name__ == "__main__":
    log("KueTV cloud recorder", VERSION, "on port", PORT, "free", round(free_gb(), 1), "GB")
    # Failures kept with no reason are cleared.
    save("failed.json", [x for x in load("failed.json", []) if x.get("why")])
    threading.Thread(target=scheduler, daemon=True).start()
    threading.Thread(target=updater, daemon=True).start()
    threading.Thread(target=fixer, daemon=True).start()
    threading.Thread(target=photographer, daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
