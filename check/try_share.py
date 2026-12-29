"""Sharing a recording by a link: the real recorder, and the page in real Chrome."""
import atexit, json, os, re, shutil, socket, subprocess, sys, time, urllib.error, urllib.request
SRC = os.path.dirname(os.path.abspath(__file__)) + "/src/"; D = "/tmp/share"; PORT = 18090; KEY = "k" * 24
REC = sys.argv[1] if len(sys.argv) > 1 else "/home/claude/kue/cloud-recorder/recorder.py"
bad = []
def check(what, ok, more=""):
    print("  OK " if ok else "  BAD", what, "|", str(more)[:200], flush=True)
    if not ok: bad.append(what)
shutil.rmtree(D, ignore_errors=True); os.makedirs(D + "/rec")
json.dump({"key": KEY, "port": PORT, "dir": D, "keep_free_gb": 0.2, "after": 5}, open(D + "/conf", "w"))
json.dump({"on": False}, open(D + "/words.json", "w"))
now = int(time.time() * 1000); secs = dict(h264=90, mpeg2=60, hevc=40, two=60, mid=88)
json.dump([dict(id=n, file=n + ".ts", title="Tom & <b>Jerry</b> " + n, channel="Channel 4", about='Says "hello" & </script><script>document.title="stolen"</script>', start=now - 3600000 - i * 60000,
                stop=now - 3600000 - i * 60000 + s * 1000, bytes=1, watched=False, seconds=s, fixing=False, pictures=1, locked=False) for i, (n, s) in enumerate(secs.items())]
          + [dict(id="lock", file="lock.ts", title="Locked", channel="", start=now - 9000000, stop=now - 8000000, bytes=1, pictures=1, locked=True)], open(D + "/recordings.json", "w"))
for n in secs: shutil.copy(SRC + n + ".ts", D + "/rec/")
open(D + "/rec/lock.ts", "wb").write(b"G" * 188)
lines = [{"to": 30.0, "words": [[1.0, 1.4, "Hello"], [1.5, 1.9, "there."], [20.0, 20.5, "Good"], [20.6, 21.0, "<bye>."]], "whole": True}]
open(D + "/rec/h264.words", "w").write("".join(json.dumps(x) + "\n" for x in lines))
def start():
    p = subprocess.Popen([sys.executable, REC], env=dict(os.environ, KUETV_CONF=D + "/conf"), stdout=open(D + "/log", "a"), stderr=subprocess.STDOUT)
    atexit.register(p.kill)
    for _ in range(50):
        assert p.poll() is None, open(D + '/log').read()[-800:]
        try: urllib.request.urlopen(f"http://127.0.0.1:{PORT}/hello", timeout=2); break
        except OSError: time.sleep(.1)
    return p
def ask(path, method="GET", key=KEY, headers={}, raw=False):
    r = urllib.request.Request(f"http://127.0.0.1:{PORT}{path}", method=method, data=b"" if method == "POST" else None, headers=dict({"X-Key": key} if key else {}, **headers))
    try: a = urllib.request.urlopen(r, timeout=30); b = a.read(); return a.status, b if raw else json.loads(b or b"null"), a.headers
    except urllib.error.HTTPError as e: b = e.read(); return e.code, b, e.headers
def ready(link, limit=120):
    t = time.time(); most = 0
    while time.time() - t < limit:
        s = ask(link + "/state", key=None)[1]; most = max(most, s["done"])
        if s["ready"] or s["why"]: return s, round(time.time() - t, 1), most
        time.sleep(.3)
    return s, None, most
def streams(f): return [(x["codec_name"], x.get("codec_tag_string"), x.get("field_order")) for x in json.loads(subprocess.run(["ffprobe", "-v", "error", "-show_streams", "-of", "json", f], capture_output=True, text=True).stdout)["streams"]]
def length(f): return float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", f], capture_output=True, text=True).stdout)

rec = start(); print("Who may do what")
check("no sharing without the recorder's key", ask("/api/recordings/h264/share", "POST", key=None)[0] == 403)
check("one that isn't there", ask("/api/recordings/nope/share", "POST")[0] == 404)
check("a locked one is turned away", ask("/api/recordings/lock/share", "POST")[0] == 409)
code, one, _ = ask("/api/recordings/h264/share", "POST"); link = one["path"]
check("a link comes back at once", code == 200 and re.fullmatch(r"/w/[\w-]{22}", link), one)
check("good for a week", abs(one["until"] - time.time() * 1000 - 7 * 86400e3) < 60e3)
check("the key is nowhere in it", KEY not in link)
check("the same one again", ask("/api/recordings/h264/share", "POST")[1]["path"] == link)
check("KueTV is told which are shared", {r["id"]: r["shared"] > 0 for r in ask("/api/recordings")[1]}["h264"] and not {r["id"]: r["shared"] for r in ask("/api/recordings")[1]}["two"])
code, page, h = ask(link, key=None, raw=True); text = page.decode()
check("the page opens with no key", code == 200 and "Tom &amp; &lt;b&gt;Jerry" in text, h["Content-Type"])
check("nothing of the guide's words runs", "</script><script>document" not in text)
check("not for search engines", "noindex" in h["X-Robots-Tag"] and KEY not in text)
for p in ("/api/recordings", "/api/status", "/v/h264.ts", "/p/h264.jpg", "/s/h264"): check("the link opens nothing else: " + p, ask(p, key=None)[0] == 403 and ask(link + p, key=None)[0] == 404)
for p in ("/w/x", "/w/" + "a" * 22, "/w/%2e%2e/etc", link[:-1], link + "/../../conf", link + "/v.mp4/x"): check("not a link: " + p[:30], ask(p, key=None)[0] in (404, 410), ask(p, key=None)[0])
print("Every kind of recording made to play")
links = {"h264": link}
for n in secs:
    if n != "h264": links[n] = ask(f"/api/recordings/{n}/share", "POST")[1]["path"]
for n in secs:
    s, took, most = ready(links[n]); f = D + f"/rec/{n}.mp4"; ok = s["ready"]
    check(n, ok and abs(length(f) - secs[n]) < 6, (took, "s", "most said", most, streams(f) if ok else s, round(length(f), 1) if ok else 0))
v = lambda n: streams(D + f"/rec/{n}.mp4")
check("a picture browsers know is left as it is", v("h264")[0][0] == "h264" and v("hevc")[0][:2] == ("hevc", "hvc1"))
check("one they don't is made into one they do", v("mpeg2")[0][0] == "h264" and v("mpeg2")[0][2] in (None, "progressive", "unknown"), v("mpeg2"))
check("the sound as AAC, one of it", all([x[0] for x in v(n)][1:] == ["aac"] for n in secs))
raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-ss", "5", "-t", "1", "-i", D + "/rec/two.mp4", "-map", "0:a:0", "-ac", "1", "-ar", "8000", "-f", "s16le", "-"], capture_output=True).stdout
import array; a = array.array("h", raw); hz = sum(1 for x, y in zip(a, a[1:]) if x < 0 <= y) / (len(a) / 8000)
check("the English of two languages", 860 < hz < 900, round(hz))
print("Watching")
size = os.path.getsize(D + "/rec/h264.mp4")
c, b, h = ask(link + "/v.mp4", key=None, headers={"Range": "bytes=100-199"}, raw=True); check("a part of it", c == 206 and len(b) == 100 and h["Content-Range"] == f"bytes 100-199/{size}" and h["Content-Type"] == "video/mp4")
c, b, h = ask(link + "/v.mp4", key=None, headers={"Range": "bytes=junk"}, raw=True); check("nonsense asked for gives all of it", c == 200 and len(b) == size)
c, b, h = ask(link + "/s.vtt", key=None, raw=True); check("its subtitles", c == 200 and b"WEBVTT" in b and b"Hello there." in b and b"&lt;bye&gt;" in b, b[:160])
s = socket.create_connection(("127.0.0.1", PORT)); s.sendall(b"\x16\x03\x01\x02\x00\x01\x00"); s.settimeout(5); t = time.time(); got = s.recv(10); check("asked the secure way: hung up on at once", got == b"" and time.time() - t < 1, round(time.time() - t, 2))
from playwright.sync_api import sync_playwright
os.makedirs("/tmp/shots", exist_ok=True)
with sync_playwright() as p:
    CHROME = next((c for c in ("/usr/bin/google-chrome", "/opt/google/chrome/chrome") if os.path.exists(c)), None)
    b = p.chromium.launch(**({"executable_path": CHROME} if CHROME else {}), args=["--autoplay-policy=no-user-gesture-required", "--mute-audio"])
    if not CHROME: print("  (a browser without this kind of picture: only the page is tried here)")
    for n, size_ in () if not CHROME else (("h264", dict(width=390, height=844)), ("mpeg2", dict(width=1280, height=900)), ("two", dict(width=390, height=844)), ("mid", dict(width=390, height=844))):
        g = b.new_page(viewport=size_, device_scale_factor=2); wrong = []; g.on("pageerror", lambda e: wrong.append(str(e))); g.goto(f"http://127.0.0.1:{PORT}{links[n]}")
        g.wait_for_function("document.getElementById('v').readyState >= 1", timeout=20000)
        g.evaluate("document.getElementById('v').play()"); time.sleep(2.5)
        g.evaluate("document.getElementById('v').currentTime = 30"); time.sleep(2)
        x = g.evaluate("(() => { const v = document.getElementById('v'); return [v.currentTime, v.videoWidth, v.duration, v.error && v.error.message, v.textTracks.length, document.title, v.getVideoPlaybackQuality().totalVideoFrames] })()")
        check("plays in Chrome, and can be wound: " + n, 31 < x[0] < 36 and x[1] > 0 and not x[3] and x[6] > 20 and not wrong and "Jerry" in x[5], (x, wrong))
        g.screenshot(path=f"/tmp/shots/{n}.png", full_page=True); g.close()
    g = b.new_page(); g.goto(f"http://127.0.0.1:{PORT}/w/nothing"); check("an ended link says so", "This link has ended" in g.inner_text("body")); g.screenshot(path="/tmp/shots/ended.png"); b.close()
print("Not too many at once, and ending it")
json_ = lambda f: json.load(open(D + "/" + f))
def from_(i, path):
    c = socket.create_connection(("127.0.0.1", PORT), source_address=(f"127.0.0.{i}", 0)); c.sendall(f"GET {path} HTTP/1.1\r\nHost: x\r\nRange: bytes=0-10\r\nConnection: close\r\n\r\n".encode()); said = b""
    while x := c.recv(4096): said += x
    return said.decode("latin1")
check("three devices", all(" 206 " in from_(i, link + "/v.mp4") for i in (2, 3)) and ask(link + "/state", key=None)[1]["why"] == "")
check("a fourth gets none of it", " 429 " in from_(4, link + "/v.mp4"))
check("and is told why", "already" in from_(4, link + "/state"))
rec.kill(); rec.wait(); rec = start(); check("the link works on after a restart", ask(link, key=None, raw=True)[0] == 200 and ask(link + "/state", key=None)[1]["ready"])
check("ended by hand", ask("/api/recordings/h264/share", "DELETE")[1] == {"ended": True} and ask(link, key=None)[0] == 410 and ask(link + "/v.mp4", key=None)[0] == 404)
check("its copy is gone, the recording isn't", not os.path.exists(D + "/rec/h264.mp4") and os.path.exists(D + "/rec/h264.ts"))
new = ask("/api/recordings/h264/share", "POST")[1]["path"]; check("shared again: a new link, the old one stays dead", new != link and ask(link, key=None)[0] == 410)
ask("/api/recordings/two", "DELETE"); time.sleep(3); check("deleting a recording ends its link", ask(links["two"], key=None)[0] == 410 and not os.path.exists(D + "/rec/two.mp4"))
rec.kill(); rec.wait(); sh = json_("shares.json"); [x.update(until=int(time.time() * 1000) + 3000) for x in sh if x["id"] == "mpeg2"]; json.dump(sh, open(D + "/shares.json", "w")); rec = start(); time.sleep(7)
check("over by itself when its week is up", ask(links["mpeg2"], key=None)[0] == 410 and not os.path.exists(D + "/rec/mpeg2.mp4") and os.path.exists(D + "/rec/mpeg2.ts"))
rec.kill(); rec.wait(); cf = json_("conf"); free = shutil.disk_usage(D).free / 1e9; cf["keep_free_gb"] = free - 0.005; json.dump(cf, open(D + "/conf", "w")); rec = start()
check("no room for a copy: said straight away", ask("/api/recordings/mpeg2/share", "POST")[0] == 507)
rec.kill(); rec.wait(); print(open(D + "/log").read()[-1500:]); print("===", "all as they should be" if not bad else "NOT SO: " + "; ".join(bad))
