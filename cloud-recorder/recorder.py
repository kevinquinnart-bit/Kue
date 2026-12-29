#!/usr/bin/env python3
# KueTV's cloud recorder. Records what KueTV sends it at the set times, free version of a channel first, and serves
# the recordings to KueTV with seeking, and the words said in them for their subtitles. One can be shared by a link of
# its own, which any browser plays. Python 3, ffmpeg and openssl only.
import array, base64, ctypes, hashlib, hmac, html, ipaddress, json, os, platform, random, re, secrets, shutil, socket
import ssl, subprocess, sys, tempfile, threading, time, urllib.error, urllib.parse, urllib.request, zipfile
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from operator import add, mul

VERSION = 9  # shown in the log and to KueTV; one more with each change to what it does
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
asked = {}  # recording id -> when KueTV last asked for some of it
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
    """Keeps room: the copies made for links go first, then the oldest watched recordings, then the oldest."""
    for copy in sorted((path("rec/" + n) for n in os.listdir(path("rec")) if n.endswith(".mp4")), key=os.path.getmtime):
        if free_gb() >= KEEP_FREE_GB:
            break
        os.remove(copy)
        log("tidied away a shared copy")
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


def crc(section):
    c = 0xFFFFFFFF
    for b in section:
        c ^= b << 24
        for _ in range(8):
            c = (c << 1 ^ 0x04C11DB7 if c & 0x80000000 else c << 1) & 0xFFFFFFFF
    return c.to_bytes(4, "big")


class OnePicture:
    """A recording holding the same channel in several sizes, made into one holding only the best of them.

    Up to version 5 every size a channel was offered in was recorded, ten at once for some: a file many times too big,
    with parts missing where they couldn't all arrive in time. Works on the packets themselves, so no time in it moves.
    """
    PICTURES = (0x01, 0x02, 0x1B, 0x24)
    SOUNDS = (0x03, 0x04, 0x0F, 0x11, 0x81, 0x87)

    def __init__(self, f):
        self.f = f
        self.table = -1  # the packet number of the list of streams
        self.head, self.streams = b"", []  # (kind, pid, its bytes in the list)
        self.clock = -1
        with open(f, "rb") as src:
            start = src.read(4 << 20)
        at = next((i for i in range(188) if start[i:i + 1] == b"G" and start[i + 188:i + 189] == b"G" and start[i + 376:i + 377] == b"G"), None)
        self.first = at
        if at is None:
            return
        for p in range(at, len(start) - 187, 188):
            pid = (start[p + 1] & 0x1F) << 8 | start[p + 2]
            if start[p] != 0x47 or not start[p + 1] & 0x40 or not start[p + 3] & 0x10:
                continue
            s = p + 4 + (1 + start[p + 4] if start[p + 3] & 0x20 else 0)
            s += 1 + start[s]
            if pid == 0 and self.table < 0:
                self.table = (start[s + 10] & 0x1F) << 8 | start[s + 11]
            elif pid == self.table:
                size = 3 + ((start[s + 1] & 0x0F) << 8 | start[s + 2])
                # A list longer than one packet is left alone.
                if s + size > p + 188:
                    return
                about = (start[s + 10] & 0x0F) << 8 | start[s + 11]
                self.head = start[s:s + 12 + about]
                self.clock = (start[s + 8] & 0x1F) << 8 | start[s + 9]
                q = s + 12 + about
                while q + 5 <= s + size - 4:
                    n = 5 + ((start[q + 3] & 0x0F) << 8 | start[q + 4])
                    self.streams.append((start[q], (start[q + 1] & 0x1F) << 8 | start[q + 2], start[q:q + n]))
                    q += n
                return

    def pictures(self):
        return [pid for kind, pid, _ in self.streams if kind in self.PICTURES]

    def packets(self):
        with open(self.f, "rb") as src:
            src.seek(self.first)
            while True:
                d = src.read(188 * 8192)
                n = len(d) // 188 * 188
                if not n:
                    return
                yield d, n

    def held(self):
        """For each picture: the seconds of the programme it has, and its size."""
        got = {pid: [set(), 0] for pid in self.pictures()}
        for d, n in self.packets():
            for p in range(0, n, 188):
                if d[p] != 0x47:
                    raise ValueError("not whole packets")
                g = got.get((d[p + 1] & 0x1F) << 8 | d[p + 2])
                if g is None:
                    continue
                g[1] += 188
                if d[p + 1] & 0x40 and d[p + 3] & 0x10:
                    s = p + 4 + (1 + d[p + 4] if d[p + 3] & 0x20 else 0)
                    if s + 14 <= p + 188 and d[s:s + 3] == b"\0\0\1" and d[s + 7] & 0x80:
                        g[0].add(((d[s + 9] >> 1 & 7) << 30 | d[s + 10] << 22 | d[s + 11] >> 1 << 15 | d[s + 12] << 7 | d[s + 13] >> 1) // 90000)
        return got

    def best(self):
        """The picture to keep, or None when no single one has the programme: each may hold a part of it."""
        try:
            got = self.held()
        except ValueError:
            return None
        whole = len(set().union(*(g[0] for g in got.values()))) if got else 0
        full = [pid for pid, g in got.items() if len(g[0]) >= whole * 0.9]
        log("in", os.path.basename(self.f) + ":", ", ".join("%d s %d MB" % (len(g[0]), g[1] >> 20) for g in got.values()), "of", whole, "s")
        return max(full, key=lambda pid: got[pid][1]) if whole and full else None

    def write(self, out, keep):
        """Writes the recording to [out] with the picture [keep], its sound and its subtitles."""
        drop = set(self.pictures()) - {keep}
        # Each size with its own copy of the same sound: only the kept picture's.
        sounds = [pid for kind, pid, _ in self.streams if kind in self.SOUNDS]
        if len(sounds) == len(self.pictures()):
            drop |= set(sounds) - {sounds[self.pictures().index(keep)]}
        kept = b"".join(x for _, pid, x in self.streams if pid not in drop)
        body = bytearray(self.head + kept)
        size = len(body) - 3 + 4
        body[1] = body[1] & 0xF0 | size >> 8
        body[2] = size & 0xFF
        body = bytes(body) + crc(body)
        with open(out, "wb") as f:
            for d, n in self.packets():
                parts, since = [], 0
                for p in range(0, n, 188):
                    pid = (d[p + 1] & 0x1F) << 8 | d[p + 2]
                    if pid == self.table and d[p + 1] & 0x40:
                        parts += (d[since:p], d[p:p + 3], bytes([0x10 | d[p + 3] & 0x0F, 0]), body, b"\xff" * (183 - len(body)))
                    elif pid in drop:
                        parts.append(d[since:p])
                        # The recording's clock travels with the first picture: kept, without its picture.
                        if pid == self.clock and d[p + 3] & 0x20 and d[p + 4] >= 7 and d[p + 5] & 0x10:
                            parts += (b"G", bytes([d[p + 1] & 0x1F, d[p + 2], 0x20 | d[p + 3] & 0x0F, 183, d[p + 5] & 0x90]), d[p + 6:p + 12], b"\xff" * 176)
                    else:
                        continue
                    since = p + 188
                parts.append(d[since:n])
                f.write(b"".join(parts))


def forget(rec):
    """A recording that can't be played doesn't count as having the episode: its next showing is recorded."""
    done = rec["stop"] + AFTER * 1000
    with lock:
        have = load("have.json", {})
        left = {ep: at for ep, at in have.items() if not -30_000 < at - done < 240_000}
        if len(left) < len(have):
            save("have.json", left)
            log("will record", rec["title"], "again when it is next on")


def slimmer():
    """Once for each recording, while nothing records and it isn't being watched: whether it can be played at all, and
    only its best picture kept."""
    while True:
        time.sleep(15)
        try:
            with lock:
                rec = next((r for r in load("recordings.json", []) if "pictures" not in r and time.time() - asked.get(r["id"], 0) > 300), None)
            if rec is None or not quiet(60):
                continue
            f, new = path("rec/" + rec["file"]), path("rec/" + rec["file"] + ".one")
            one = OnePicture(f)
            many, size = len(one.pictures()), 0
            dead = rec.get("locked", False) or locked(f)
            if dead and "locked" not in rec:
                log("can't be played, locked:", rec["title"])
                forget(rec)
            if many > 1 and not dead:
                keep = one.best()
                if keep is not None and free_gb() * 1e9 > os.path.getsize(f) + 1e9:
                    one.write(new, keep)
                    size = os.path.getsize(new)
            with lock:
                recs = load("recordings.json", [])
                x = next((r for r in recs if r["id"] == rec["id"]), None)
                if x is not None:
                    x["pictures"] = many
                    x["locked"] = dead
                    if size > 500_000:
                        log("kept the best of", many, "pictures in", x["title"], "-", os.path.getsize(f) >> 20, "MB is now", size >> 20)
                        os.replace(new, f)
                        x["bytes"] = size
                    save("recordings.json", recs)
            if os.path.exists(new):
                os.remove(new)
        except Exception as e:
            log("slimmer:", e)
            time.sleep(300)


class Watch:
    """Stops an ffmpeg that has gone quiet, or gone past its time: a channel can stay open and send nothing for ever, and
    the recording would never end."""
    QUIET = 60

    def __init__(self, p, ends):
        self.heard = time.time()
        threading.Thread(target=self.go, args=(p, ends), daemon=True).start()

    def go(self, p, ends):
        while p.poll() is None:
            if time.time() > ends or time.time() - self.heard > self.QUIET:
                try:
                    p.kill()
                except OSError:
                    pass
                return
            time.sleep(2)


maps = {}  # address -> which of its streams to record


def picked(url, ua, free):
    """What to record of an address: its best picture, and all its sound and subtitles.

    A playlist (or a free version, which may be one) can offer the same channel in many sizes. ffmpeg fetches every one
    it is told to keep, so it is told one. The provider's own streams have one picture, and are not opened twice.
    None when nothing is there.
    """
    if not free and not re.search(r"\.(m3u8|mpd)\b", url):
        return ["-map", "0:v:0?", "-map", "0:a?", "-map", "0:s?"]
    if url in maps:
        return maps[url]
    if not shutil.which("ffprobe"):
        return []
    try:
        said = subprocess.run(["ffprobe", "-v", "error", "-user_agent", ua, "-rw_timeout", "15000000", "-show_entries",
                               "stream=index,codec_type,codec_name,width,height,bit_rate:stream_tags=variant_bitrate:stream_disposition=attached_pic", "-of", "json", url],
                              stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=45).stdout
        streams = json.loads(said or b"{}").get("streams", [])
    except Exception:
        streams = []
    rate = lambda s: int((s.get("tags") or {}).get("variant_bitrate") or s.get("bit_rate") or 0)
    pictures = [s for s in streams if s.get("codec_type") == "video" and s.get("height") and not (s.get("disposition") or {}).get("attached_pic")]
    if not streams:
        return None
    # Left to ffmpeg: the largest picture and one sound.
    if not pictures:
        return []
    fits = [s for s in pictures if s["height"] <= 1088] or pictures
    best = max(fits, key=lambda s: (s["height"], s.get("codec_name") == "h264", rate(s)))
    sounds = [s for s in streams if s.get("codec_type") == "audio"]
    # Each size can bring its own copy of the same sound: then only the one that comes with the best picture.
    if len(sounds) == len(pictures) > 1:
        same = [s for s in sounds if rate(s) == rate(best)] if rate(best) else []
        sounds = same[:1] or [max(sounds, key=lambda s: int(s.get("bit_rate") or 0))]
    subs = [s for s in streams if s.get("codec_type") == "subtitle" and s.get("codec_name") in ("dvb_subtitle", "dvb_teletext")]
    if len(pictures) > 1:
        log("offered in", len(pictures), "sizes; recording", str(best.get("width")) + "x" + str(best["height"]))
        subs = subs[:1]
    found = [a for s in [best] + sounds + subs for a in ("-map", "0:%d" % s["index"])]
    maps[url] = found
    return found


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


def started(plan):
    """What KueTV is told of a recording being made."""
    return {"title": plan["title"], "channel": plan.get("channel", ""), "start": plan["start"], "until": plan["stop"],
            "source": 0, "ep": ep_of(plan)}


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


def sealed(url, ua):
    """Whether a playlist says it is locked with a key only its own player has. Such a version can't be recorded."""
    if not re.search(r"\.(m3u8|mpd)\b", url):
        return False
    try:
        import urllib.request
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": ua}), timeout=15) as a:
            text = a.read(1 << 20).decode("utf-8", "replace")
    except Exception:
        return False
    return "<ContentProtection" in text or bool(re.search(r"#EXT-X-(SESSION-)?KEY:.*(SAMPLE-AES|widevine|playready|streamingkeydelivery|edef8ba9)", text, re.I))


def locked(f, at=0):
    """Whether what was recorded from byte [at] of [f] can't be played by anything: neither sound nor picture comes out."""
    try:
        said = subprocess.run(["nice", "-n", "15", "ffmpeg", "-hide_banner", "-nostats", "-skip_frame", "nokey", "-i", "subfile,,start,%d,end,0,,:%s" % (at // 188 * 188, f), "-t", "20",
                               "-map", "0:v:0?", "-map", "0:a:0?", "-af", "volumedetect", "-f", "null", "-"],
                              stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=180).stderr.decode("utf-8", "replace")
    except Exception as e:
        log("couldn't check that it plays:", e)
        return False
    heard = max([int(n) for n in re.findall(r"n_samples: (\d+)", said)] or [0])
    wrong = len(re.findall(r"Error submitting packet|Error while decoding|error while decoding|decode_slice_header error|not allocated", said))
    return heard < 50_000 and wrong > 50


def still(f, at):
    """Whether what was recorded from byte [at] of [f] is a card, not a channel: a picture that doesn't change, or half a
    minute with no sound at all. Free versions show one when they are off."""
    src = "subfile,,start,%d,end,0,,:%s" % (at // 188 * 188, f)
    low = ["nice", "-n", "15", "ffmpeg", "-hide_banner", "-nostats"]
    if locked(f, at):
        return "locked"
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
    """One at a time, a photo for each recording that has none; and what is left of deleted ones cleared."""
    tried = {}
    while True:
        time.sleep(20)
        try:
            with lock:
                recs = load("recordings.json", [])
                now = tuple(k + "-" for k in running)
            ids = {r["id"] for r in recs}
            for n in os.listdir(path("rec")):
                of_one = n.endswith((".jpg", ".words", ".words.new"))
                if of_one and n.split(".")[0] not in ids and not n.startswith(now):
                    os.remove(path("rec/" + n))
            for rec in recs:
                if not os.path.exists(path("rec/" + rec["id"] + ".jpg")) and tried.get(rec["id"], 0) < 2:
                    tried[rec["id"]] = tried.get(rec["id"], 0) + 1
                    photo(rec)
                    break
        except Exception as e:
            log("photographer:", e)


# The words said in a recording, written down for its subtitles. They are made out here, by a words model kept on this
# server: no sound leaves it. English only.
HEARD_RATE = 16000  # so many numbers a second is what the model listens to
KIT = os.environ.get("KUETV_KIT", "https://github.com/kevinquinnart-bit/Kue/releases/download/kuetv-subtitles/")
# What is fetched for it, once, and the sum each file must have: the engine for this processor, and one of two models.
PARTS = {
    "recorder-engine-x86_64": "088955379c6cfa997e6ca42915a17a78a3109cfd4540f3f08c8f075b668e1ffd",
    "recorder-engine-aarch64": "0faa855b21987565f0ff27f441f6e4312a23c65ce65080c8cbe8fa5484b60512",
    "recorder-words-large": "5f0ea69ca6fdfb00a3d3768471a35c9518b4b29916e7d0fd698f37ebfcb4e46f",
    "recorder-words-small": "3a91010d481c86a95a5ca0a2a4935a53f44475e26ce83d0374732867160a30bf",
}
LINE = 42  # letters
making = {}  # the recording being listened to now: its id and title, and how far it has got in seconds
trouble = {}  # why no words can be made, and when to try again
hear_again = {}  # recording id -> when to listen to it next, after something went wrong
hear_more = {}  # the same for one being made now: when there will be more of it
hear_tries = {}  # recording id -> how often that has gone wrong


def machine():
    """The memory in MB, how much of it is free, how much of the swap is, and the number of processors."""
    said = {}
    try:
        for line in open("/proc/meminfo"):
            name, _, rest = line.partition(":")
            said[name] = int(rest.split()[0]) >> 10
    except (OSError, ValueError, IndexError):
        pass
    return said.get("MemTotal", 0), said.get("MemAvailable", 0), said.get("SwapFree", 0), len(os.sched_getaffinity(0))


def model():
    """The best model there is the memory for, or None. The large one needs 800 MB, most of it only on loan from the
    disk; the small one needs 400 MB, which can be swapped."""
    whole, free, swap, _ = machine()
    if whole >= 1800 and free >= 1000:
        return "recorder-words-large"
    return "recorder-words-small" if free + swap >= 700 and free >= 150 else None


def strong():
    """Whether the words can be made while something records, without getting in its way."""
    whole, _, _, cores = machine()
    return whole >= 1800 and cores >= 2


def kept(part):
    """The folder of one part of the kit, fetched when it isn't there. None when it can't be had now."""
    if part not in PARTS:
        trouble["why"] = "this kind of server can't make them"
        return None
    to = path("words/" + part + "-" + PARTS[part][:8])
    if os.path.isdir(to):
        return to
    if time.time() < trouble.get("again", 0):
        return None
    import urllib.request
    os.makedirs(path("words"), exist_ok=True)
    zipped = to + ".zip"
    try:
        with urllib.request.urlopen(KIT + part + ".zip", timeout=60) as a, open(zipped, "wb") as f:
            size = int(a.headers.get("Content-Length") or 0)
            if free_gb() * 1e9 - size * 3 < KEEP_FREE_GB * 1e9:
                raise OSError("no room on the server for what makes them")
            log("fetching", part, size >> 20, "MB")
            total = hashlib.sha256()
            while True:
                chunk = a.read(1 << 20)
                if not chunk:
                    break
                total.update(chunk)
                f.write(chunk)
        if total.hexdigest() != PARTS[part]:
            raise OSError("what makes them didn't arrive whole")
        shutil.rmtree(to + ".new", ignore_errors=True)
        with zipfile.ZipFile(zipped) as z:
            z.extractall(to + ".new")
        os.replace(to + ".new", to)
        trouble.pop("why", None)
        return to
    except Exception as e:
        log("couldn't fetch", part + ":", e)
        own = isinstance(e, OSError) and not getattr(e, "reason", None)
        trouble.update(why=str(e) if own else "what makes them couldn't be fetched", again=time.time() + 3600)
        return None
    finally:
        if os.path.exists(zipped):
            os.remove(zipped)


class Ear:
    """The engine, called straight from its library."""

    TEXT, NUMBER, NUMBERS = ctypes.c_char_p, ctypes.c_int32, ctypes.POINTER(ctypes.c_float)

    class Setup(ctypes.Structure):
        """Its settings, up to the last of them used here; the rest, left empty, are its own."""

    Setup._fields_ = [("rate", NUMBER), ("bands", NUMBER), ("encoder", TEXT), ("decoder", TEXT), ("joiner", TEXT),
                      ("other_models", TEXT * 6), ("other_numbers", NUMBER * 3), ("another_model", TEXT),
                      ("tokens", TEXT), ("threads", NUMBER), ("debug", NUMBER), ("runs_on", TEXT), ("kind", TEXT),
                      ("rest", ctypes.c_char * 4096)]

    class Heard(ctypes.Structure):
        """What it made out: [count] pieces of words, each with when it was said, for how long, and how sure it is."""

    Heard._fields_ = [("text", TEXT), ("at", NUMBERS), ("count", NUMBER), ("joined", TEXT),
                      ("pieces", ctypes.POINTER(TEXT)), ("others", TEXT * 4), ("lasted", NUMBERS), ("sure", NUMBERS)]

    def __init__(self, engine, model, threads):
        ctypes.CDLL(os.path.join(engine, "libonnxruntime.so"), mode=ctypes.RTLD_GLOBAL)
        self.lib = lib = ctypes.CDLL(os.path.join(engine, "libsherpa-onnx-c-api.so"))
        one, count = ctypes.c_void_p, ctypes.c_int32
        for name, gives, takes in (
                ("SherpaOnnxCreateOfflineRecognizer", one, [one]),
                ("SherpaOnnxCreateOfflineStream", one, [one]),
                ("SherpaOnnxAcceptWaveformOffline", None, [one, count, one, count]),
                ("SherpaOnnxDecodeOfflineStream", None, [one, one]),
                ("SherpaOnnxGetOfflineStreamResult", ctypes.POINTER(self.Heard), [one]),
                ("SherpaOnnxDestroyOfflineRecognizerResult", None, [one]),
                ("SherpaOnnxDestroyOfflineStream", None, [one])):
            f = getattr(lib, name)
            f.restype, f.argtypes = gives, takes
        # The files of a model, and how it is to use the memory, are looked for where it is started.
        os.chdir(model)
        setup = self.Setup(rate=HEARD_RATE, bands=80, encoder=b"encoder.int8.onnx", decoder=b"decoder.int8.onnx",
                           joiner=b"joiner.int8.onnx", tokens=b"tokens.txt", threads=threads,
                           runs_on=b"cpu:engine.config", kind=b"nemo_transducer")
        self.engine = lib.SherpaOnnxCreateOfflineRecognizer(ctypes.byref(setup))
        if not self.engine:
            raise OSError("the words engine didn't start")

    def words(self, sound):
        """[start, end, word] of each word in [sound], in seconds from its beginning, and how sure of them it is."""
        lib = self.lib
        stream = lib.SherpaOnnxCreateOfflineStream(self.engine)
        lib.SherpaOnnxAcceptWaveformOffline(stream, HEARD_RATE, sound.buffer_info()[0], len(sound))
        lib.SherpaOnnxDecodeOfflineStream(self.engine, stream)
        told = lib.SherpaOnnxGetOfflineStreamResult(stream)
        h = told.contents
        found = []
        for i in range(h.count):
            piece, at = h.pieces[i].decode("utf-8", "replace"), h.at[i]
            ends = at + max(h.lasted[i] if h.lasted else 0, 0.08)
            if piece.startswith((" ", "\u2581")) or not found:
                found.append([at, ends, piece.strip(" \u2581")])
            else:
                # A full stop is only known of some time after the word before it has been said.
                found[-1][1:] = [ends if piece.isalnum() else found[-1][1], found[-1][2] + piece]
        sure = sum(h.sure[i] for i in range(h.count)) / h.count if h.count and h.sure else 0
        lib.SherpaOnnxDestroyOfflineRecognizerResult(told)
        lib.SherpaOnnxDestroyOfflineStream(stream)
        return [w for w in found if w[2]], sure


def beginning(f):
    """The time in the recording [f] that KueTV's player counts from, on the channel's own clock, in seconds."""
    one, clock = OnePicture(f), TsRejoin()
    listed = {pid for _, pid, _ in one.streams}
    for d, n in one.packets() if listed else ():
        for p in range(0, n, 188):
            if (d[p + 1] & 0x1F) << 8 | d[p + 2] in listed:
                clock.keep(d[p:p + 188])
                if clock.newest:
                    return next(iter(clock.newest.values())) / 90000
    raise ValueError("no times in the recording")


def as_ffmpeg_has_it(f, start):
    """The second [start] of the channel's clock in [f], as ffmpeg counts them: the clock starts again from nought about
    once a day, and ffmpeg counts on, or from below nought."""
    ask = ["ffprobe", "-v", "error", "-show_entries", "format=start_time", "-of", "default=nk=1:nw=1", f]
    said = subprocess.run(ask, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=120)
    day = TsRejoin.WRAP / 90000
    try:
        return start + round((float(said.stdout) - start) / day) * day
    except ValueError:
        return start


def told_as(stream):
    """What the list of streams says of one, by the number of each note on it."""
    notes, at = {}, 5
    while at + 2 <= len(stream):
        notes[stream[at]] = stream[at + 2:at + 2 + stream[at + 1]]
        at += 2 + stream[at + 1]
    return notes


def spoken(f):
    """Which sound of [f] to listen to, as ffmpeg is told it; None when it has none."""
    sounds, streams = [], OnePicture(f).streams
    for kind, pid, x in streams:
        notes = told_as(x)
        if kind in OnePicture.SOUNDS or kind == 0x06 and notes.keys() & {0x6A, 0x7A, 0x7C}:
            language = notes.get(0x0A, b"").ljust(4, b"\0")
            # English before any other, and the programme before one with the picture described.
            sounds.append((language[3] == 3, language[:3].lower() != b"eng", len(sounds), pid))
    return "0:i:%d" % min(sounds)[3] if sounds else None if streams else "0:a:0"


def quietest(x, a, b):
    """The middle of the quietest quarter of a second in [x] from [a] to [b]: where to cut without cutting a word."""
    step = HEARD_RATE // 50
    loud = [sum(map(mul, y, y)) for y in (x[k:k + step] for k in range(a, b - step + 1, step))]
    n = min(12, len(loud))
    now = sum(loud[:n])
    best, at = now, 0
    for k in range(1, len(loud) - n + 1):
        now += loud[k + n - 1] - loud[k - 1]
        if now < best:
            best, at = now, k
    return a + (at + n // 2) * step


def written(rid):
    """What has been written down of a recording: up to which second, the words, and whether that is all of it."""
    to, words, whole = 0.0, [], False
    try:
        with open(path("rec/" + rid + ".words"), encoding="utf-8") as f:
            for line in f:
                # One cut off half way is the last: where it was stopped.
                if not line.endswith("\n"):
                    break
                x = json.loads(line)
                to, whole = x.get("to", to), x.get("whole", False)
                words += x.get("words", [])
    except (OSError, ValueError):
        pass
    return to, words, whole


def listen(rid, whole, threads, engine, model):
    """Writes down what is said in a recording, from where it was left. [whole]: it is all there, so to its very end.

    Run as a process of its own: the model takes a lot of memory, and only gives it back by ending. The sound is heard
    twenty seconds at a time, cut where it is quietest, with a second of what is on either side for the words at the
    edges.
    """
    ctypes.CDLL(None).prctl(1, 9)  # ends when the recorder does
    try:
        with open("/proc/self/oom_score_adj", "w") as f:
            f.write("900")  # the first to go when the server runs out of memory
    except OSError:
        pass
    f, notes = path("rec/" + rid + ".ts"), path("rec/" + rid + ".words")
    longest, lap = 20 * HEARD_RATE, HEARD_RATE
    done = written(rid)[0]
    if os.path.exists(notes):
        with open(notes, encoding="utf-8") as was, open(notes + ".new", "w", encoding="utf-8") as out:
            out.writelines(line for line in was if line.endswith("\n"))
        os.replace(notes + ".new", notes)
    sound = spoken(f)
    if sound is None and whole:
        with open(notes, "a", encoding="utf-8") as out:
            out.write(json.dumps({"to": done, "words": [], "whole": True}) + "\n")
        return
    at = max(done - 1, 0)
    cut = int((done - at) * HEARD_RATE)
    start = as_ffmpeg_has_it(f, beginning(f)) + at
    lift = 100_000 if start < 0 else 0  # seconds: no times below nought go from one step to the next
    ear = Ear(engine, model, threads)
    # The faintest hiss under it all: the model hears worse in perfect silence.
    hiss = array.array("f", (random.uniform(-0.001, 0.001) for _ in range(longest + lap)))
    low = ["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-copyts"]
    skip = ["-ss", "%.3f" % (at - 3)] if at > 3 else []
    take = low + skip + ["-i", f, "-map", sound or "0:a:0", "-ac", "1", "-ar", str(HEARD_RATE), "-c:a", "pcm_s16le",
                         "-output_ts_offset", str(lift), "-f", "nut", "pipe:1"]
    # Each word is where it was said: gaps in the sound become silence. Apart from the first step, because that starts
    # afresh each time the sound changes, from two channels to six at the end of the adverts.
    whole_of_it = "aresample=async=1:first_pts=%d" % round((start + lift) * HEARD_RATE)
    fill = low + ["-f", "nut", "-i", "pipe:0", "-af", whole_of_it, "-f", "f32le", "pipe:1"]
    with tempfile.TemporaryFile() as said, open(notes, "a", encoding="utf-8") as out:
        first = subprocess.Popen(take, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=said)
        second = subprocess.Popen(fill, stdin=first.stdout, stdout=subprocess.PIPE, stderr=said)
        first.stdout.close()
        x, ended, some = array.array("f"), False, False
        while True:
            while not ended and len(x) < longest + lap:
                b = second.stdout.read(1 << 18)
                x.frombytes(b[:len(b) // 4 * 4])
                ended = not b
                some = some or not ended
            if not some:
                said.seek(0)
                raise OSError("no sound came out of it. " + said.read(300).decode("utf-8", "replace").split("\n")[0])
            rest = ended and len(x) <= longest + lap
            if rest and not whole:
                break
            end = len(x) if rest else quietest(x, longest - 8 * HEARD_RATE, longest)
            piece, found = x[:end + lap], []
            if len(piece) > HEARD_RATE // 4 and max(piece) - min(piece) > 0.002:
                found, sure = ear.words(array.array("f", map(add, piece, hiss)))
                # Another language, or only noise.
                if sure < -0.3:
                    found = []
            fits = lambda t: cut <= t * HEARD_RATE and (rest or t * HEARD_RATE < end)
            said_here = [[round(at + a, 2), round(at + b, 2), w] for a, b, w in found if fits(a)]
            line = {"to": round(at + end / HEARD_RATE, 2), "words": said_here}
            if rest:
                line["whole"] = True
            out.write(json.dumps(line, ensure_ascii=False) + "\n")
            out.flush()
            if rest:
                break
            gone = max(0, end - lap)
            del x[:gone]
            at += gone / HEARD_RATE
            cut = end - gone
        second.stdout.close()
        for p in (first, second):
            p.wait()


def in_two(words):
    """The words of one subtitle, on one line or on two of much the same length. None when they are too many."""
    said = [w[2] for w in words]
    whole = " ".join(said)
    if len(whole) <= LINE or len(said) == 1:
        return whole
    best = None
    for i in range(1, len(said)):
        top, foot = " ".join(said[:i]), " ".join(said[i:])
        if max(len(top), len(foot)) > LINE:
            continue
        cost = abs(len(top) - len(foot)) - (24 if top[-1] in ".?!" else 8 if top[-1] in ",;:" else 0)
        if best is None or cost < best[0]:
            best = cost, top + "\n" + foot
    return best[1] if best else None


def subtitles_of(words):
    """The words set as subtitles: [first second, last second, text] of each. A new one at a pause, at the end of a
    sentence when there is enough before it, and when two lines are full."""
    found, now = [], []

    def close(n):
        nonlocal now
        found.append([now[0][0], now[n - 1][1], in_two(now[:n])])
        now = now[n:]

    for w in words:
        if now:
            pause, ended = w[0] - now[-1][1], now[-1][2][-1:] in ".?!"
            long = len(" ".join(x[2] for x in now)) > LINE * 0.8
            if pause > 1.5 or w[1] - now[0][0] > 7 or ended and (pause > 0.35 or long):
                close(len(now))
            elif in_two(now + [w]) is None:
                # Full: ends with a sentence, or else at a comma, so that what belongs together stays together.
                ends = [i for i in range(len(now), len(now) // 3, -1) if now[i - 1][2][-1:] in ".?!"]
                ends += [i for i in range(len(now), len(now) // 2, -1) if now[i - 1][2][-1:] in ",;:"]
                close(ends[0] if ends else len(now))
        now.append(w)
    if now:
        close(len(now))
    # Each stays up long enough to read, until the next at the most.
    for x, after in zip(found, found[1:] + [None]):
        x[1] = max(x[1] + 0.4, x[0] + max(1.2, len(x[2]) / 16))
        if after:
            x[1] = min(x[1], after[0] - 0.04)
    return found


words_kept = {}  # recording id -> its notes as they were last read, and the subtitles made of them


def subtitles(rid):
    """The subtitles of a recording so far: up to where they go, whether that is all, and [first, last, text] of each,
    in thousandths of a second."""
    try:
        about = os.stat(path("rec/" + rid + ".words"))
    except OSError:
        return None
    mark = about.st_mtime_ns, about.st_size
    kept_mark, made = words_kept.get(rid, (None, None))
    if kept_mark == mark:
        return made
    to, words, whole = written(rid)
    found = subtitles_of(words)
    # The last one may go on in what is still to be heard.
    if found and not whole and to - words[-1][1] < 2:
        to = found.pop()[0]
    lines = [[int(a * 1000), int(b * 1000), re.sub(r"(?<=\w)(?=[$£€])", " ", t)] for a, b, t in found]
    made = {"to": int(to * 1000), "whole": whole, "lines": lines}
    with lock:
        while len(words_kept) > 3:
            words_kept.pop(next(iter(words_kept)))
        words_kept[rid] = mark, made
    return made


def forget_words(rid):
    """What was written down is of a recording that has changed: it is listened to again."""
    try:
        os.remove(path("rec/" + rid + ".words"))
    except OSError:
        pass


def words_wanted():
    return load("words.json", {}).get("on", True)


def watched(rid):
    """Whether KueTV is playing it now."""
    return time.time() - asked.get(rid, 0) < 90


def unheard(rec):
    """Whether the words of a recording are still to be written down: not tried yet, or in vain by an older recorder."""
    return not rec.get("locked") and ("words" not in rec or rec["words"] == "failed" and rec.get("tried") != VERSION)


def next_to_hear():
    """The recording whose words are wanted most, and whether it is all there: one being watched, then one being made
    now, then the newest. None when there is nothing to do or this server is busy."""
    able = strong()
    if not words_wanted() or not able and not quiet(60):
        return None
    now = time.time()
    with lock:
        ready = [(r["id"], True, r["title"], r["start"]) for r in load("recordings.json", []) if unheard(r)]
        # In pieces of a few minutes, as they come.
        going = [(k + "-" + str(int(v["start"] / 1000)), False, v["title"], v["start"]) for k, v in running.items()
                 if now - v["start"] / 1000 > 90 and now > hear_more.get(k + "-" + str(int(v["start"] / 1000)), 0)]
    left = [x for x in ready + (going if able else [])
            if now > hear_again.get(x[0], 0) and os.path.exists(path("rec/" + x[0] + ".ts"))]
    return max(left, key=lambda x: (watched(x[0]), not x[1], x[3]), default=None)


def heard_to(rid):
    """Up to which second a recording has been listened to, from the last thing written down."""
    try:
        with open(path("rec/" + rid + ".words"), "rb") as f:
            f.seek(max(0, os.path.getsize(f.name) - (1 << 16)))
            return json.loads(f.read().split(b"\n")[-2])["to"]
    except (OSError, ValueError, LookupError):
        return 0


def hear(rid, whole, title):
    """Has the words of one recording written down by a process of its own, and stops it when something comes first."""
    part = model()
    if part is None:
        trouble["why"] = "not enough memory on the server"
    engine = part and kept("recorder-engine-" + platform.machine())
    ears = engine and kept(part)
    if not ears:
        hear_again[rid] = time.time() + 600
        return
    trouble.pop("why", None)
    cores = machine()[3]
    threads = max(1, min(4, cores // 2 if running else cores))
    cmd = ["nice", "-n", "19", sys.executable, os.path.abspath(__file__), "--listen", rid,
           "whole" if whole else "so far", str(threads), engine, ears]
    # In a group of its own: a server that runs out of memory then ends this alone, and not the recorder with it.
    if os.path.isdir("/run/systemd/system") and os.geteuid() == 0 and shutil.which("systemd-run"):
        cmd = ["systemd-run", "--scope", "--quiet", "--collect", "-p", "CPUWeight=1", "-p", "IOWeight=1"] + cmd
    began = moved = time.time()
    making.update(id=rid, title=title, to=heard_to(rid))
    stopped = False
    with tempfile.TemporaryFile() as said:
        nothing = subprocess.DEVNULL
        p = subprocess.Popen(cmd, stdin=nothing, stdout=nothing, stderr=said, start_new_session=True)
        while p.poll() is None:
            time.sleep(1)
            to, first = heard_to(rid), next_to_hear()
            if to > making["to"]:
                making["to"], moved = to, time.time()
            another = first and first[0] != rid and watched(first[0]) and not watched(rid)
            unwanted = not words_wanted() or not os.path.exists(path("rec/" + rid + ".ts"))
            if another or unwanted or not strong() and not quiet(60) or time.time() - moved > 900:
                stopped = True
                try:
                    os.killpg(p.pid, 9)
                except OSError:
                    p.kill()
                break
        p.wait()
        said.seek(0)
        wrong = said.read().decode("utf-8", "replace").strip().split("\n")[-1] if p.returncode else ""
    if stopped:
        return
    if wrong or p.returncode:
        hear_tries[rid] = hear_tries.get(rid, 0) + 1
        hear_again[rid] = time.time() + 600
        log("couldn't write down the words of", title + ":", wrong or "it was stopped")
    elif not whole:
        hear_more[rid] = time.time() + (60 if watched(rid) else 150)
        return
    to, words, done = written(rid)
    if done or hear_tries.get(rid, 0) >= 3:
        with lock:
            recs = load("recordings.json", [])
            for x in recs:
                if x["id"] == rid:
                    x.update(words="made" if words else "none" if done else "failed", tried=VERSION)
            save("recordings.json", recs)
        took = int(time.time() - began)
        length = int(to // 60)
        log("words written down:", len(words), "in", title + ",", length, "minutes of it, in", took, "s with", part)


def words_status():
    """For KueTV: whether words are made, of what now, how many recordings are left, and what is wrong if not."""
    whole, free, swap, cores = machine()
    with lock:
        left = [r for r in load("recordings.json", []) if unheard(r)]
    now = dict(making)
    return {"on": words_wanted(), "now": now.get("title", ""), "now_to": int(now.get("to", 0)), "left": len(left),
            "why": trouble.get("why", ""), "large": (model() or "").endswith("large"), "memory": whole, "free": free,
            "swap": swap, "cores": cores, "kind": platform.machine()}


def writer():
    """The words of each recording, one after another."""
    while True:
        time.sleep(5)
        try:
            job = next_to_hear()
            if job:
                hear(*job[:3])
        except Exception as e:
            log("writer:", e)
            time.sleep(300)
        making.clear()


# A recording shared by a link of its own. The link opens a page with that one recording on it and nothing else of the
# recorder's: its letters can't be guessed, the recorder's own key is never in it, and it ends by itself.
SHARED_DAYS = 7
AT_ONCE = 3  # devices that can watch one link at the same time
making_copy = {}  # recording id -> how much of its copy is made, of 1
no_copy = {}  # recording id -> why there is none: "room" or "failed"
copy_tries = {}  # recording id -> how often its copy went wrong
watching = {}  # link -> {address: when it last asked for some of the recording}


def shares():
    """The links that work now, each with its recording and when it ends."""
    now = time.time() * 1000
    return [s for s in load("shares.json", []) if s["until"] > now]


def shared_copy(rid):
    return path("rec/" + rid + ".mp4")


def room_for(rec):
    """Whether a copy of a recording fits, with the room that is always kept left over."""
    return free_gb() - os.path.getsize(path("rec/" + rec["file"])) * 1.05 / 1e9 > KEEP_FREE_GB


def share(rec):
    """The link of a recording: a new one, or the one it has, good for another week."""
    with lock:
        now = shares()
        one = next((s for s in now if s["id"] == rec["id"]), None)
        if one is None:
            one = {"link": secrets.token_urlsafe(16), "id": rec["id"]}
            now.append(one)
        one["until"] = int((time.time() + SHARED_DAYS * 86400) * 1000)
        save("shares.json", now)
    no_copy.pop(rec["id"], None)
    copy_tries.pop(rec["id"], None)
    return one


def unshare(rid):
    """Ends the link of a recording. Its copy goes too."""
    with lock:
        now = shares()
        left = [s for s in now if s["id"] != rid]
        save("shares.json", left)
    try:
        os.remove(shared_copy(rid))
    except OSError:
        pass
    return len(left) < len(now)


def is_shared(rid):
    return any(s["id"] == rid for s in shares())


def being_watched(link, but=""):
    """How many devices are watching a link now, leaving [but] out."""
    since = time.time() - 60
    now = {who: at for who, at in watching.get(link, {}).items() if at > since}
    watching[link] = now
    return len([who for who in now if who != but])


def copy_for_browsers(rec):
    """The copy of a recording that every browser plays: its picture as it is where they know that kind, made into one
    they do where not, and its sound as AAC."""
    rid, f, out = rec["id"], path("rec/" + rec["file"]), shared_copy(rec["id"])
    ask = ["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
           "stream=codec_name:format=duration", "-of", "json", f]
    said = json.loads(subprocess.run(ask, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                     timeout=120).stdout or b"{}")
    kind = (said.get("streams") or [{}])[0].get("codec_name", "")
    length = float(said.get("format", {}).get("duration") or 0) or max((rec["stop"] - rec["start"]) / 1000, 1)
    picture = {"h264": ["-c:v", "copy"], "hevc": ["-c:v", "copy", "-tag:v", "hvc1"]}.get(
        kind, ["-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p", "-vf", "yadif=deint=interlaced"])
    sound = spoken(f)
    cmd = ["nice", "-n", "19", "ffmpeg", "-hide_banner", "-nostats", "-loglevel", "error", "-progress", "pipe:1", "-y",
           "-fflags", "+genpts+discardcorrupt", "-err_detect", "ignore_err", "-i", f, "-map", "0:v:0"] + picture
    if sound:
        cmd += ["-map", sound + ("?" if sound.startswith("0:a") else ""), "-c:a", "aac", "-b:a", "160k", "-ac", "2",
                "-af", "aresample=async=1000"]
    cmd += ["-max_muxing_queue_size", "4096", "-movflags", "+faststart", "-f", "mp4", out + ".new"]
    p = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    try:
        for line in p.stdout:
            name, _, value = line.strip().partition("=")
            if name == "out_time_us" and value.lstrip("-").isdigit():
                making_copy[rid] = min(max(int(value) / 1e6 / length, 0), 0.99)
            elif name == "progress" and (not is_shared(rid) or free_gb() < KEEP_FREE_GB / 2):
                p.kill()
        done = p.wait() == 0 and os.path.getsize(out + ".new") > 50_000
        if done and is_shared(rid):
            os.replace(out + ".new", out)
        return done
    finally:
        p.kill()
        p.wait()
        if os.path.exists(out + ".new"):
            os.remove(out + ".new")


def sharer():
    """One at a time, the copy of each recording that has a link; and what is left of links that ended cleared."""
    while True:
        time.sleep(2)
        try:
            with lock:
                recs = {r["id"]: r for r in load("recordings.json", [])}
                now = shares()
                live = [s for s in now if s["id"] in recs]
                if len(live) < len(load("shares.json", [])):
                    save("shares.json", live)
            for n in os.listdir(path("rec")):
                if n.endswith((".mp4", ".mp4.new")) and all(n.split(".")[0] != s["id"] for s in live):
                    os.remove(path("rec/" + n))
            for s in reversed(live):
                rec = recs[s["id"]]
                rid, got = s["id"], rec.get("seconds") or 0
                # Made again when a cleaner copy of the recording has come since, unless somebody is watching.
                better = got > s.get("seconds", got) + 5 and not being_watched(s["link"])
                if os.path.exists(shared_copy(rid)) and not better or copy_tries.get(rid, 0) >= 3:
                    continue
                if not room_for(rec):
                    no_copy[rid] = "room"
                    continue
                no_copy.pop(rid, None)
                making_copy[rid], began = 0, time.time()
                if copy_for_browsers(rec):
                    with lock:
                        kept = shares()
                        for x in kept:
                            if x["id"] == rid:
                                x.update(seconds=got, late=words_late(path("rec/" + rec["file"])))
                        save("shares.json", kept)
                    log("ready to share:", rec["title"], "in", int(time.time() - began), "s")
                elif is_shared(rid):
                    copy_tries[rid] = copy_tries.get(rid, 0) + 1
                    if copy_tries[rid] >= 3:
                        no_copy[rid] = "failed"
                    log("couldn't make the shared copy of", rec["title"])
                break
        except Exception as e:
            log("sharer:", e)
            time.sleep(30)
        making_copy.clear()


def words_late(f):
    """How many seconds after the start of its shared copy a recording's subtitles count from."""
    ask = ["ffprobe", "-v", "error", "-show_entries", "format=start_time", "-of", "default=nk=1:nw=1", f]
    try:
        said = subprocess.run(ask, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=120)
        late = as_ffmpeg_has_it(f, beginning(f)) - float(said.stdout)
        return round(late, 3) if abs(late) < 60 else 0
    except (ValueError, OSError, subprocess.TimeoutExpired):
        return 0


def as_vtt(lines, late):
    """Subtitles the way a browser reads them."""
    clock = lambda ms: "%02d:%02d:%02d.%03d" % (ms // 3_600_000, ms // 60_000 % 60, ms // 1000 % 60, ms % 1000)
    shift = lambda ms: max(0, int(ms + late * 1000))
    each = ("%s --> %s\n%s\n" % (clock(shift(a)), clock(shift(b)), html.escape(t, quote=False)) for a, b, t in lines)
    return "WEBVTT\n\n" + "\n".join(each)


PAGE = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex, nofollow">
<meta name="theme-color" content="#0D1624">
<title>TITLE</title>
HEAD
<style>
* { box-sizing: border-box }
body { margin: 0; background: #0D1624; color: #EEF2F8; font: 17px/1.5 system-ui, sans-serif }
main { max-width: 960px; margin: 0 auto; padding: 0 0 32px }
.k { padding: 14px 18px; font-weight: 700; color: #E3BF36 }
.screen { position: relative; background: #000; aspect-ratio: 16 / 9; display: grid; place-items: center }
video { position: absolute; inset: 0; width: 100%; height: 100% }
.wait { padding: 18px; text-align: center }
.bar { width: 220px; height: 6px; margin: 14px auto 0; border-radius: 3px; background: #26334A; overflow: hidden }
.bar i { display: block; height: 100%; width: 0; background: #E3BF36; transition: width .5s }
.about { padding: 18px }
h1 { margin: 0; font-size: 26px; line-height: 1.25 }
.when { color: #E3BF36; margin: 6px 0 12px }
.ends { color: #A9B6CC; font-size: 15px; margin-top: 18px }
[hidden] { display: none !important }
</style>
</head>
<body>
<main>
<div class="k">KueTV</div>
BODY
</main>
</body>
</html>
"""

WATCH = """<div class="screen">
<video id="v" controls playsinline preload="metadata" controlslist="nodownload" poster="LINK/p.jpg" hidden></video>
<div class="wait" id="w"><span id="t">Getting it ready…</span><div class="bar" id="b"><i id="i"></i></div></div>
</div>
<div class="about">
<h1>TITLE</h1>
<div class="when"><span id="d"></span>CHANNEL</div>
<div>ABOUT</div>
<div class="ends">This link works until <span id="u"></span>. For you to watch, not to pass on.</div>
</div>
<script>
const at = (ms, o) => new Date(ms).toLocaleString([], Object.assign({weekday: "short", day: "numeric", month: "short"}, o));
const el = id => document.getElementById(id), v = el("v");
if (START) el("d").textContent = at(START, {hour: "2-digit", minute: "2-digit"}) + SEP;
el("u").textContent = at(UNTIL, {});
const say = t => { v.hidden = true; el("w").hidden = false; el("b").hidden = true; el("t").textContent = t };
async function look() {
  let s;
  try { s = await (await fetch("LINK/state", {cache: "no-store"})).json() } catch (e) { return setTimeout(look, 5000) }
  if (s.why) return say(s.why);
  if (!s.ready) {
    el("i").style.width = Math.round(s.done * 100) + "%";
    el("t").textContent = "Getting it ready… " + (s.done ? Math.round(s.done * 100) + "%" : "");
    return setTimeout(look, 2000);
  }
  if (s.words && !v.querySelector("track")) {
    const t = document.createElement("track");
    t.kind = "subtitles"; t.label = "English"; t.srclang = "en"; t.src = "LINK/s.vtt";
    v.append(t);
  }
  el("w").hidden = true; v.hidden = false;
  if (!v.src) v.src = "LINK/v.mp4";
}
v.addEventListener("error", async () => {
  let s = {};
  try { s = await (await fetch("LINK/state", {cache: "no-store"})).json() } catch (e) {}
  say(s.why || "This browser couldn't play it. Try Chrome or Safari.");
});
look();
</script>"""

ENDED = """<div class="about"><h1>This link has ended</h1>
<p>Ask the person who sent it for a new one.</p></div>"""


# Links that open the secure way (https), so that no browser warns of them. It takes a certificate for this server's own
# address, which Let's Encrypt gives for nothing to whoever answers there. One lasts six days, so a new one is fetched
# every three. Letting port 443 in to this server is what asks for it, and agrees to their terms
# (https://letsencrypt.org/repository/): until something has come in by that port, nothing is asked of them.
LETS_ENCRYPT = "https://acme-v02.api.letsencrypt.org/directory"
ISSUER = conf.get("issuer", LETS_ENCRYPT)
SECURE_PORT = int(conf.get("secure_port", 443))
HALF_USED = 80 * 3600  # seconds left at which a new one is fetched: more often than this, and they stop giving them
OWN_NAME = "1.3.6.1.5.5.7.1.31"  # what the proof is kept under in a certificate (RFC 8737)
knocked = threading.Event()  # something has come in by the secure port
# The certificate in use, the proof while one is asked for, and when KueTV last came by the address it is for.
secure = {"now": None, "proof": None, "until": 0, "why": "", "met": 0}


def b64(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def openssl(*words, told=b""):
    done = subprocess.run(["openssl", *words], input=told, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=60)
    if done.returncode:
        raise RuntimeError("openssl " + words[0] + ": " + done.stderr.decode(errors="replace").strip()[-200:])
    return done.stdout


def known_from_outside(address):
    """Whether a certificate can be had for an address: Let's Encrypt gives them for those on the internet only."""
    try:
        return ipaddress.ip_address(address).version == 4 and (ISSUER != LETS_ENCRYPT or ipaddress.ip_address(address).is_global)
    except ValueError:
        return False


def met_at(host):
    """Keeps the address that KueTV reaches this server at: the server can't tell by itself. Another one takes its place
    only once nothing has come by it for an hour, so that two in use don't go on swapping."""
    address = host.partition(":")[0]
    if not known_from_outside(address):
        return
    with lock:
        if address != load("secure.json", {}).get("address"):
            if time.time() - secure["met"] < 3600:
                return
            save("secure.json", {"address": address})
        secure["met"] = time.time()


class Issuer:
    """Whoever gives the certificates, asked the way they are all asked (RFC 8555)."""

    def __init__(self):
        self.key = path("tls/account.key")
        if not os.path.exists(self.key):
            openssl("genrsa", "-out", self.key, "2048")
        number = openssl("rsa", "-in", self.key, "-noout", "-modulus").decode().strip().partition("=")[2]
        self.public = {"e": "AQAB", "kty": "RSA", "n": b64(bytes.fromhex(number))}
        self.mark = b64(hashlib.sha256(json.dumps(self.public, separators=(",", ":")).encode()).digest())
        self.account = self.once = None
        self.places = json.loads(self.send(ISSUER)[0])
        self.account = self.ask(self.places["newAccount"], {"termsOfServiceAgreed": True})[1]["Location"]

    def send(self, url, body=None):
        r = urllib.request.Request(url, body, {"Content-Type": "application/jose+json", "User-Agent": "KueTV-recorder/%d" % VERSION})
        with urllib.request.urlopen(r, timeout=60) as a:
            self.once = a.headers.get("Replay-Nonce") or self.once
            return a.read(), a.headers

    def ask(self, url, what=None, tries=5):
        """Asks for something, signed. Without [what] it only looks."""
        if self.once is None:
            self.send(self.places["newNonce"])
        who = {"kid": self.account} if self.account else {"jwk": self.public}
        top = b64(json.dumps(dict(who, alg="RS256", nonce=self.once, url=url)).encode())
        text = "" if what is None else b64(json.dumps(what).encode())
        sign = b64(openssl("dgst", "-sha256", "-sign", self.key, told=(top + "." + text).encode()))
        self.once = None
        try:
            return self.send(url, json.dumps({"protected": top, "payload": text, "signature": sign}).encode())
        except urllib.error.HTTPError as e:
            said = e.read().decode(errors="replace")
            self.once = e.headers.get("Replay-Nonce")
            if "badNonce" in said and tries > 1:
                return self.ask(url, what, tries - 1)
            raise RuntimeError("%d %s" % (e.code, said[:300])) from None

    def when_done(self, url):
        """What is at [url] once it is settled."""
        for _ in range(40):
            now = json.loads(self.ask(url)[0])
            if now["status"] in ("valid", "ready"):
                return now
            if now["status"] not in ("pending", "processing"):
                why = [c["error"].get("detail", "") for c in now.get("challenges", []) if c.get("error")]
                raise RuntimeError(" ".join(why) or str(now.get("error") or now["status"]))
            time.sleep(1.5)
        raise RuntimeError("no answer in time")

    def certificate(self, address):
        """A new certificate for [address], and its key, as one text."""
        order = {"identifiers": [{"type": "ip", "value": address}]}
        if "shortlived" in self.places.get("meta", {}).get("profiles", {}):
            order["profile"] = "shortlived"
        said, heads = self.ask(self.places["newOrder"], order)
        said, order = json.loads(said), heads["Location"]
        for one in said["authorizations"]:
            ways = json.loads(self.ask(one)[0])
            if ways["status"] == "valid":
                continue
            way = next(c for c in ways["challenges"] if c["type"] == "tls-alpn-01")
            proof = hashlib.sha256((way["token"] + "." + self.mark).encode()).hexdigest()
            asks_for(address, "-x509", "-days", "2", "-out", path("tls/proof.pem"), extra=OWN_NAME + "=critical,DER:04:20:" + proof)
            secure["proof"] = shown(path("tls/proof.pem"), "acme-tls/1", path("tls/new.key"))
            self.ask(way["url"], {})
            self.when_done(one)
        self.ask(said["finalize"], {"csr": b64(asks_for(address, "-outform", "DER"))})
        done = self.when_done(order)
        while "certificate" not in done:
            time.sleep(1.5)
            done = self.when_done(order)
        return open(path("tls/new.key")).read() + self.ask(done["certificate"])[0].decode()


def asks_for(address, *how, extra=""):
    """Asks for a certificate for [address], or makes one here (-x509), with a key of its own in tls/new.key."""
    with open(path("tls/ask.conf"), "w") as f:
        f.write("[req]\ndistinguished_name=who\nprompt=no\n%s=more\n[who]\n" % ("x509_extensions" if extra else "req_extensions"))
        f.write("[more]\nsubjectAltName=critical,IP:%s\n%s\n" % (address, extra))
    openssl("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", path("tls/new.key"))
    return openssl("req", "-new", "-sha256", "-subj", "/", "-config", path("tls/ask.conf"), "-key", path("tls/new.key"), *how)


def shown(cert, speaks, key=None):
    made = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    made.load_cert_chain(cert, key)
    made.set_alpn_protocols([speaks])
    return made


def put_to_use():
    """Takes up the certificate that is kept, when it is for the address this server is at and still good."""
    kept, address = path("tls/now.pem"), load("secure.json", {}).get("address")
    if not address or not os.path.exists(kept):
        return
    ends = ssl.cert_time_to_seconds(openssl("x509", "-in", kept, "-noout", "-enddate").decode().strip().partition("=")[2])
    fits = b"does match" in openssl("x509", "-in", kept, "-noout", "-checkip", address)
    secure.update(now=shown(kept, "http/1.1") if fits else None, until=ends if fits else 0)


def secure_link(link):
    """The whole of a link that opens the secure way, or None while there is no certificate."""
    if not secure["now"] or secure["until"] < time.time() + 600:
        return None
    port = "" if SECURE_PORT == 443 else ":%d" % SECURE_PORT
    return "https://" + load("secure.json", {}).get("address", "") + port + "/w/" + link


def securer():
    """Fetches a certificate, and the next one when half its time is gone. After a no it waits longer each time."""
    wait = again = 0
    address = None
    while True:
        time.sleep(3)
        try:
            now = load("secure.json", {}).get("address")
            if now != address:
                address, wait, again = now, 0, 0
                secure.update(now=None, until=0)
                put_to_use()
            if not address or time.time() < again or secure["until"] > time.time() + HALF_USED:
                continue
            if not knocked.is_set() and not os.path.exists(path("tls/now.pem")):
                continue
            os.makedirs(path("tls"), mode=0o700, exist_ok=True)
            text = Issuer().certificate(address)
            with open(path("tls/now.pem.new"), "w") as f:
                f.write(text)
            os.replace(path("tls/now.pem.new"), path("tls/now.pem"))
            put_to_use()
            secure["why"], wait = "", 0
            log("links are secure until", time.strftime("%Y-%m-%d %H:%M", time.localtime(secure["until"])))
        except Exception as e:
            wait = min(max(wait * 2, 900), 6 * 3600)
            again, secure["why"] = time.time() + wait, str(e)[:300]
            log("no certificate:", e)
        finally:
            secure["proof"] = None


def let_in(port):
    """Opens a port in this server's own firewall, as setting it up did for the first one."""
    rule = ["INPUT", "-p", "tcp", "--dport", str(port), "-j", "ACCEPT"]
    if os.geteuid() or not shutil.which("iptables"):
        return
    quiet_ = dict(stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=60)
    if subprocess.run(["iptables", "-C"] + rule, **quiet_).returncode:
        subprocess.run(["iptables", "-I", rule[0], "1"] + rule[1:], **quiet_)
        if shutil.which("netfilter-persistent"):
            subprocess.run(["netfilter-persistent", "save"], **quiet_)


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


def carry_on(f):
    """Goes to the end of [f], a recording cut short, and gives what puts the rest onto it without repeating any."""
    size = f.seek(0, 2) // 188 * 188
    f.truncate(size)
    f.seek(max(0, size - (8 << 20)) // 188 * 188)
    joining = TsRejoin()
    joining.feed(f.read())
    try:
        joining.seconds = (joining.newest[joining.lead] - beginning(f.name) * 90000) % TsRejoin.WRAP / 90000
    except (ValueError, LookupError):
        joining.seconds = 0.0
    return joining


def pick_up():
    """What was being recorded when the recorder was stopped in the middle: the rest of it, or, over by now, what there
    is of it."""
    for pid, plan in load("now.json", {}).items():
        log("picking up", plan["title"], "where it was cut short")
        with lock:
            running[pid] = started(plan)
        threading.Thread(target=record, args=(plan,), daemon=True).start()


def record(plan):
    """Records one plan to its stop time, from the first of its addresses that plays; on a break, carries on."""
    pid = str(plan["id"])
    with lock:
        save("now.json", dict(load("now.json", {}), **{pid: plan}))
    try:
        record_it(plan)
    finally:
        with lock:
            running.pop(pid, None)
            save("now.json", {k: v for k, v in load("now.json", {}).items() if k != pid})


def record_it(plan):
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
    with ThreadPoolExecutor(8) as many:
        shut = {u for u, no in zip(urls, many.map(lambda u: sealed(u, ua), urls)) if no}  # locked versions
    if shut:
        log("left out", len(shut), "locked of", len(urls), "addresses of", plan.get("channel"))
        why.update({n: "this version is locked" for n, u in enumerate(urls) if u in shut})
    with open(out, "r+b" if os.path.exists(out) else "w+b") as f, tempfile.TemporaryFile() as said:
        if os.path.getsize(out):
            joining, runs = carry_on(f), 1
        while time.time() < stop - 5 and pid not in halts:
            if len(shut) >= len(set(urls)):
                break
            url = urls[i % len(urls)]
            if url in shut:
                i += 1
                continue
            if url in bad and any(u not in bad and u not in shut for u in urls):
                i += 1
                continue
            what = picked(url, ua, url in free)
            if what is None:
                why[i % len(urls)] = "no answer"
                i += 1
                fails += 1
                time.sleep(30 if fails % (len(urls) * 3) == 0 else 1)
                continue
            left = int(stop - time.time())
            if left < 1:
                break
            before = f.tell()
            # Each ffmpeg starts on a fresh connection: the provider may send its last few seconds again.
            if runs:
                joining.rejoin()
            runs += 1
            # The channel's own times kept (-copyts), so what is sent again can be known and left out. The limit (-t)
            # goes before -i: after it, with -copyts, it is measured on the channel's own clock, long past it already,
            # and nothing at all is written.
            cmd = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-user_agent", ua, "-rw_timeout", "20000000", "-t", str(left),
                   "-i", url] + what + ["-c", "copy", "-copyts", "-f", "mpegts", "pipe:1"]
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
            # Looked at after 40 seconds: a card in place of a free version, or a locked picture anywhere, means the next
            # address, and what was kept of it goes.
            began, looked = time.time(), []
            watch = Watch(p, stop + 15)
            while True:
                chunk = p.stdout.read1(1 << 18)
                if not chunk:
                    break
                watch.heard = time.time()
                f.write(joining.feed(chunk))
                if not looked and time.time() - began > 40 and url not in bad:
                    looked.append(None)
                    f.flush()
                    card = url in free and len(urls) > 1
                    threading.Thread(target=lambda b=before, c=card: looked.append(still(out, b) if c else "locked" if locked(out, b) else ""), daemon=True).start()
                if len(looked) > 1 and looked[1]:
                    p.kill()
                    break
            p.wait()
            if len(looked) > 1 and looked[1] and pid not in halts:
                log("a card, not the channel, on address", i % len(urls), "of", plan.get("channel"), "-", looked[1])
                if looked[1] == "locked":
                    why[i % len(urls)] = "this version is locked"
                    shut.add(url)
                else:
                    why[i % len(urls)] = "the free version is off"
                    bad[url] = time.time()
                    with lock:
                        save("bad.json", dict(bad_now(), **{url: time.time()}))
                f.seek(before)
                f.truncate()
                forget_words(name[:-3])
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
                maps.pop(url, None)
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
    dead = size >= 500_000 and locked(out)
    if dead:
        log("what was recorded of", plan["title"], "can't be played: locked")
    fixing = not halted and later(plan, name, joining.seconds if size >= 500_000 and not dead else 0)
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
        if not halted and not dead:
            remember(plan, joining.seconds)
        recs = load("recordings.json", [])
        recs = [r for r in recs if r["file"] != name]
        recs.append({"id": name[:-3], "file": name, "title": plan["title"], "channel": plan.get("channel", ""),
                     "start": plan["start"], "stop": plan["stop"], "bytes": size, "watched": False,
                     "seconds": int(joining.seconds), "fixing": fixing, "about": plan.get("about", ""), "series": bool(plan.get("series")), "locked": dead})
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
                   "-t", str(int(length + 600)), "-i", plan["catchup"]] + (picked(plan["catchup"], plan.get("ua") or "KueTV", False) or []) + ["-c", "copy", "-copyts", "-f", "mpegts", "pipe:1"]
            p = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=said)
            watch = Watch(p, ends)
            while True:
                chunk = p.stdout.read1(1 << 18)
                if not chunk:
                    break
                watch.heard = time.time()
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
        forget_words(name[:-3])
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
                        running[pid] = started(plan)
                        done.add(pid)
                        save("done.json", sorted(done)[-2000:])
                        threading.Thread(target=record, args=(plan,), daemon=True).start()
        except Exception as e:
            log("scheduler:", e)
        time.sleep(10)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    way = "http"

    def handle(self):
        """A browser tries a link the secure way first. That is hung up on at once, for it to go on without waiting."""
        try:
            self.connection.settimeout(30)
            first = self.connection.recv(1, socket.MSG_PEEK)
            self.connection.settimeout(None)
            if first and first != b"\x16":
                super().handle()
        except OSError:
            pass

    def log_message(self, *a):
        pass

    def allowed(self):
        q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        given = self.headers.get("X-Key") or (q.get("key") or [""])[0]
        right = hmac.compare_digest(given.encode(), KEY.encode())
        if right:
            met_at(self.headers.get("Host", ""))
        return right

    def reply(self, code, value=None, text=None, kind="text/plain"):
        body = (text if text is not None else json.dumps(value)).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json" if text is None else kind)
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
        if r == "/robots.txt":
            return self.reply(200, text="User-agent: *\nDisallow: /\n")
        if r.startswith("/w/"):
            return self.shared(*(r[3:].split("/", 1) + [""])[:2], head)
        if not self.allowed():
            return self.reply(403, {"error": "key"})
        if r == "/api/status":
            with lock:
                plans = load("plans.json", {"at": 0, "plans": []})
                have = load("have.json", {})
                told = "id", "title", "channel", "start", "stop", "series"
                return self.reply(200, {"version": VERSION, "free_gb": round(free_gb(), 1), "plans": len(plans["plans"]), "at": plans.get("at", 0),
                                        "recording": [dict(v, id=k) for k, v in running.items()], "failed": load("failed.json", [])[-10:],
                                        "have": [p["id"] for p in plans["plans"] if ep_of(p) in have], "bad": list(bad_now()),
                                        "set": [{k: p.get(k) for k in told} for p in plans["plans"]],
                                        "fixing": len(load("fix.json", [])), "words": words_status(),
                                        "secure": {"until": int(secure["until"] * 1000), "asked": knocked.is_set(), "why": secure["why"]}})
        if r == "/api/recordings":
            with lock:
                until = {s["id"]: s["until"] for s in shares()}
                recs = sorted(load("recordings.json", []), key=lambda x: -x["start"])
                return self.reply(200, [dict(x, shared=until.get(x["id"], 0)) for x in recs])
        if r.startswith("/v/"):
            return self.video(r[3:].removesuffix(".ts"), head)
        if r.startswith("/p/"):
            return self.photo(r[3:].removesuffix(".jpg"))
        if r.startswith("/s/"):
            return self.subtitles(r[3:])
        self.reply(404, {"error": "no"})

    def shared(self, link, part, head):
        """What a link gives to whoever has it: the page, how far its copy is, the recording, a picture, its words."""
        with lock:
            one = next((s for s in shares() if hmac.compare_digest(s["link"].encode(), link.encode())), None)
            rec = one and next((x for x in load("recordings.json", []) if x["id"] == one["id"]), None)
        if rec is None:
            page = PAGE.replace("TITLE", "This link has ended").replace("HEAD", "").replace("BODY", ENDED)
            return self.page(410 if not part else 404, page, head)
        rid, who = rec["id"], self.client_address[0]
        ready = os.path.exists(shared_copy(rid))
        full = being_watched(link, but=who) >= AT_ONCE
        if part == "":
            return self.page(200, self.watch_page(one, rec), head)
        if part == "state":
            why = {"room": "The recorder is short of room. Try again later.", "failed": "This recording can't be played in a browser."}
            said = "It is being watched on %d devices already. Try again later." % AT_ONCE if full and ready else why.get(no_copy.get(rid), "")
            return self.reply(200, {"ready": ready, "done": round(making_copy.get(rid, 0), 3), "why": "" if ready and not full else said,
                                    "words": bool((subtitles(rid) or {}).get("lines"))})
        if part == "p.jpg":
            return self.photo(rid)
        if part == "s.vtt":
            return self.reply(200, text=as_vtt((subtitles(rid) or {}).get("lines", []), one.get("late", 0)), kind="text/vtt; charset=utf-8")
        if part == "v.mp4" and ready:
            if full:
                return self.reply(429, {"error": "busy"})
            if not head:
                watching.setdefault(link, {})[who] = time.time()
            return self.send_file(shared_copy(rid), "video/mp4", head, lambda: watching.setdefault(link, {}).update({who: time.time()}))
        self.reply(404, {"error": "no"})

    def watch_page(self, one, rec):
        """The page of a shared recording. What the guide said comes from outside, so none of it is taken as part of the page."""
        plain = lambda text: html.escape(str(text or ""), quote=True)
        link = "/w/" + one["link"]
        host = self.headers.get("Host", "")
        about = rec.get("about", "")
        told = " · ".join(x for x in (rec.get("channel", ""), about[:200]) if x)
        head = '<meta property="og:type" content="video.other">\n<meta property="og:site_name" content="KueTV">\n'
        head += '<meta property="og:title" content="%s">\n<meta property="og:description" content="%s">' % (plain(rec["title"]), plain(told))
        if re.fullmatch(r"[\w.:\[\]-]+", host) and os.path.exists(path("rec/" + rec["id"] + ".jpg")):
            head += '\n<meta property="og:image" content="%s://%s%s/p.jpg">' % (self.way, host, link)
        put = {"LINK": link, "TITLE": plain(rec["title"]), "CHANNEL": plain(rec.get("channel", "")), "ABOUT": plain(about),
               "START": str(int(rec.get("start") or 0)), "UNTIL": str(int(one["until"])), "SEP": '" · "' if rec.get("channel") else '""'}
        body = re.sub("LINK|TITLE|CHANNEL|ABOUT|START|UNTIL|SEP", lambda m: put[m.group()], WATCH)
        parts = {"TITLE": put["TITLE"], "HEAD": head, "BODY": body}
        return re.sub("TITLE|HEAD|BODY", lambda m: parts[m.group()], PAGE)

    def page(self, code, text, head):
        body = text.encode()
        self.send_response(code)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("X-Robots-Tag", "noindex, nofollow")
        self.send_header("X-Frame-Options", "DENY")
        self.end_headers()
        if not head:
            self.wfile.write(body)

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

    def subtitles(self, rid):
        """The subtitles made of a recording, or of one being made: those from [from] on, and up to where they go."""
        with lock:
            rec = next((x for x in load("recordings.json", []) if x["id"] == rid), None)
            known = rec is not None or any(rid.startswith(k + "-") for k in running)
        if not known:
            return self.reply(404, {"error": "no"})
        asked[rid] = time.time()
        since = int((urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query).get("from") or ["0"])[0])
        found = dict(subtitles(rid) or {"to": 0, "whole": False, "lines": []})
        found["lines"] = [x for x in found["lines"] if x[0] >= since]
        # None will come: it holds none, or they can't be made of it.
        rec = rec or {}
        found["never"] = rec.get("words") in ("none", "failed") or bool(rec.get("locked")) or not words_wanted()
        self.reply(200, found)

    def video(self, rid, head):
        with lock:
            rec = next((x for x in load("recordings.json", []) if x["id"] == rid), None)
        live = next((k for k in running if rid.startswith(k + "-")), None)
        asked[rid] = time.time()
        f = path("rec/" + rid + ".ts")
        if (rec is None and live is None) or not os.path.exists(f):
            return self.reply(404, {"error": "no"})
        self.send_file(f, "video/mp2t", head)

    def send_file(self, f, kind, head, still=lambda: None):
        """A file, or the part of it asked for. [still]: told as each piece has gone."""
        size = os.path.getsize(f)
        rng = self.headers.get("Range", "")
        first, last = 0, size - 1
        partial = False
        if re.match(r"bytes=(\d+-\d*|-\d+)$", rng):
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
        self.send_header("Content-Type", kind)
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
                still()
                left -= len(chunk)

    def body(self):
        n = int(self.headers.get("Content-Length", "0") or 0)
        return json.loads(self.rfile.read(n) or b"{}")

    def do_PUT(self):
        if not self.allowed():
            return self.reply(403, {"error": "key"})
        if self.route() == "/api/words":
            on = bool(self.body().get("on", True))
            with lock:
                save("words.json", {"on": on})
            log("words for subtitles:", "on" if on else "off")
            return self.reply(200, words_status())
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
        # A link of its own for one recording, for anybody to watch it with.
        if r.startswith("/api/recordings/") and r.endswith("/share"):
            with lock:
                rec = next((x for x in load("recordings.json", []) if x["id"] == r.split("/")[3]), None)
            if rec is None or not os.path.exists(path("rec/" + rec["file"])):
                return self.reply(404, {"error": "no"})
            if rec.get("locked"):
                return self.reply(409, {"error": "locked"})
            if not os.path.exists(shared_copy(rec["id"])) and not room_for(rec):
                return self.reply(507, {"error": "room"})
            one = share(rec)
            log("shared:", rec["title"])
            return self.reply(200, {"path": "/w/" + one["link"], "until": one["until"], "link": secure_link(one["link"])})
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
        if r.startswith("/api/recordings/") and r.endswith("/share"):
            return self.reply(200, {"ended": unshare(r.split("/")[3])})
        if r.startswith("/api/recordings/"):
            rid = r.split("/")[3]
            unshare(rid)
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


class SecureHandler(Handler):
    """What comes in by the secure port: the shared recordings, and nothing else of the recorder's."""
    way = "https"

    def setup(self):
        # Here, on a thread of its own, so that one that is slow to begin holds nobody else up.
        self.request.settimeout(30)
        self.request.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)
        if self.request.recv(1, socket.MSG_PEEK):
            knocked.set()
        self.request = self.server.door.wrap_socket(self.request, server_side=True)
        super().setup()

    def handle(self):
        try:
            BaseHTTPRequestHandler.handle(self)
        except OSError:
            pass

    def finish(self):
        try:
            super().finish()
        finally:
            self.connection.close()

    def allowed(self):
        return False

    def send_file(self, *a, **k):
        self.connection.settimeout(3600)  # paused, it asks for nothing for a while
        super().send_file(*a, **k)
        self.connection.settimeout(30)


class SecureServer(ThreadingHTTPServer):
    def __init__(self, at):
        super().__init__(at, SecureHandler)
        self.door = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        self.door.sni_callback = self.which

    def which(self, sock, name, door):
        """Whoever gives the certificates asks for this address by its number turned round (RFC 8738), to see the proof."""
        proof = secure["proof"] if (name or "").rstrip(".").endswith(".in-addr.arpa") else None
        if not proof and not secure["now"]:
            return ssl.ALERT_DESCRIPTION_INTERNAL_ERROR
        sock.context = proof or secure["now"]

    def handle_error(self, request, client):
        pass


def secure_side():
    """Answers by the secure port too, where this server has it free."""
    try:
        server = SecureServer(("0.0.0.0", SECURE_PORT))
        let_in(SECURE_PORT)
    except Exception as e:
        secure["why"] = str(e)
        return log("no secure links:", e)
    threading.Thread(target=securer, daemon=True).start()
    server.serve_forever()


SOURCE = "https://raw.githubusercontent.com/kevinquinnart-bit/Kue/main/cloud-recorder/recorder.py"


def updater():
    """Every hour, while nothing is recording: if a newer recorder is on GitHub, stop, and the service starts it."""
    me = os.path.abspath(__file__)
    while True:
        time.sleep(3600)
        try:
            with lock:
                busy = bool(running) or (night() and bool(load("fix.json", [])))
            busy = busy or bool(making_copy) or any(being_watched(s["link"]) for s in shares())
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


def main():
    log("KueTV cloud recorder", VERSION, "on port", PORT, "free", round(free_gb(), 1), "GB")
    # Failures kept with no reason are cleared.
    save("failed.json", [x for x in load("failed.json", []) if x.get("why")])
    pick_up()
    for work in (scheduler, updater, fixer, photographer, slimmer, writer, sharer, secure_side):
        threading.Thread(target=work, daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()


if __name__ == "__main__":
    if sys.argv[1:2] == ["--listen"]:
        listen(sys.argv[2], sys.argv[3] == "whole", int(sys.argv[4]), sys.argv[5], sys.argv[6])
    else:
        main()
