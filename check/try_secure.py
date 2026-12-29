"""Links that open the secure way: the real recorder, Let's Encrypt's own test server (Pebble) and real Chrome. try_secure.py RECORDER PEBBLE PEBBLE_FOLDER"""
import atexit, json, os, re, shutil, socket, ssl, subprocess, sys, threading, time, urllib.error, urllib.request
REC, PEB, PF = sys.argv[1:4]; SRC = os.path.dirname(os.path.abspath(__file__)) + "/src/"
D = "/tmp/secure"; PORT, SAFE = 18090, 18443; KEY = "k" * 24; bad = []
def check(what, ok, more=""):
    print("  OK " if ok else "  BAD", what, "|", str(more)[:230], flush=True)
    if not ok: bad.append(what)
shutil.rmtree(D, ignore_errors=True); os.makedirs(D + "/rec"); W = D + "/pebble"; os.makedirs(W)
conf = {"key": KEY, "port": PORT, "secure_port": SAFE, "issuer": "https://localhost:14000/dir", "dir": D, "keep_free_gb": 0.2}
json.dump(conf, open(D + "/conf", "w")); json.dump({"on": False}, open(D + "/words.json", "w")); now = int(time.time() * 1000)
json.dump([dict(id=n, file=n + ".ts", title="Bread & butter " + n, channel="Channel 4", about="", start=now - 3600000, stop=now - 3510000, bytes=1, watched=False, seconds=90, fixing=False, pictures=1, locked=False) for n in ("h264", "mpeg2")], open(D + "/recordings.json", "w"))
for n in ("h264", "mpeg2"): shutil.copy(SRC + n + ".ts", D + "/rec/")
def pebble(lasts, nonces="25"):
    c = json.load(open(PF + "/test/config/pebble-config.json")); c["pebble"].update(tlsPort=SAFE, certificate=PF + "/test/certs/localhost/cert.pem", privateKey=PF + "/test/certs/localhost/key.pem")
    c["pebble"]["profiles"]["shortlived"]["validityPeriod"] = lasts; json.dump(c, open(W + "/c.json", "w"))
    p = subprocess.Popen([PEB, "-config", W + "/c.json", "-strict"], env=dict(os.environ, PEBBLE_WFE_NONCEREJECT=nonces, PEBBLE_VA_NOSLEEP="1"), stdout=open(W + "/log", "a"), stderr=subprocess.STDOUT); atexit.register(p.kill); time.sleep(1.5); return p
def start():
    p = subprocess.Popen([sys.executable, REC], env=dict(os.environ, KUETV_CONF=D + "/conf", SSL_CERT_FILE=PF + "/test/certs/pebble.minica.pem"), stdout=open(D + "/log", "a"), stderr=subprocess.STDOUT); atexit.register(p.kill)
    for _ in range(50):
        assert p.poll() is None, open(D + "/log").read()[-900:]
        try: urllib.request.urlopen(f"http://127.0.0.1:{PORT}/hello", timeout=2); break
        except OSError: time.sleep(.1)
    return p
def ask(path, method="GET", base=f"http://127.0.0.1:{PORT}", headers={}, ctx=None):
    r = urllib.request.Request(base + path, method=method, data=b"" if method in ("POST", "PUT") else None, headers=dict({"X-Key": KEY}, **headers))
    try: a = urllib.request.urlopen(r, timeout=20, context=ctx); return a.status, a.read(), a.headers
    except urllib.error.HTTPError as e: return e.code, e.read(), e.headers
def share(n="h264"): return json.loads(ask(f"/api/recordings/{n}/share", "POST")[1])
def told(): return json.loads(ask("/api/status")[1])["secure"]
def log(): return open(D + "/log").read()
def knock():
    try: s = socket.create_connection(("127.0.0.1", SAFE), timeout=5); s.sendall(b"\x16\x03\x01\x00\x05hello"); s.settimeout(3); s.recv(9); s.close()
    except OSError: pass
def until(what, limit=40):
    t = time.time()
    while time.time() - t < limit:
        if what(): return round(time.time() - t, 1)
        time.sleep(.2)
def trust():
    root = urllib.request.urlopen("https://localhost:15000/roots/0", context=ssl.create_default_context(cafile=PF + "/test/certs/pebble.minica.pem")).read().decode(); open(W + "/root.pem", "w").write(root); return ssl.create_default_context(cadata=root)
def serial(host="127.0.0.1"):
    s = ctx.wrap_socket(socket.create_connection((host, SAFE), timeout=5), server_hostname=host); c = s.getpeercert(); s.close(); return c["serialNumber"], c["subjectAltName"], c["notAfter"]

peb = pebble(80 * 3600 + 40); rec = start(); print("Before port 443 is let in")
one = share(); check("shared the old way", one["link"] is None and one["path"].startswith("/w/"), one); time.sleep(5)
check("nothing asked of the issuer yet", "newAccount" not in open(W + "/log").read() and "new-acct" not in open(W + "/log").read() and told() == {"until": 0, "asked": False, "why": ""}, told())
print("Once something comes in by it"); knock(); took = until(lambda: share()["link"]); check("a certificate, without being asked", took, (took, "s", told(), log()[-200:])); one = share(); link = one["link"]
check("the whole link is given", link == f"https://127.0.0.1:{SAFE}" + one["path"], link); S = f"https://127.0.0.1:{SAFE}"; ctx = trust(); first = serial(); check("it is for this address, and is believed", first[1] == (("IP Address", "127.0.0.1"),), first)
until(lambda: json.loads(ask(one["path"] + "/state")[1])["ready"], 60)
c, page, h = ask(one["path"], base=S, ctx=ctx); check("the page", c == 200 and b"Bread &amp; butter" in page and KEY.encode() not in page, h["Content-Type"])
until(lambda: os.path.exists(D + "/rec/h264.jpg"), 40); page = ask(one["path"], base=S, ctx=ctx)[1]; check("its picture's address is a secure one", f'content="https://127.0.0.1:{SAFE}/w/'.encode() in page and b"http://" not in page, re.findall(rb"og:image[^>]*", page))
size = os.path.getsize(D + "/rec/h264.mp4"); c, b, h = ask(one["path"] + "/v.mp4", base=S, ctx=ctx, headers={"Range": "bytes=100-199"}); check("a part of the recording", c == 206 and len(b) == 100 and h["Content-Range"] == f"bytes 100-199/{size}")
c, b, h = ask(one["path"] + "/v.mp4", base=S, ctx=ctx); check("all of it, byte for byte", b == open(D + "/rec/h264.mp4", "rb").read(), len(b))
for m, p in (("GET", "/api/status"), ("GET", "/api/recordings"), ("GET", "/v/h264.ts"), ("GET", f"/v/h264.ts?key={KEY}"), ("POST", "/api/recordings/h264/share"), ("DELETE", "/api/recordings/h264"), ("PUT", "/api/plans")): check(f"nothing else by that port, even with the key: {m} {p[:22]}", ask(p, m, base=S, ctx=ctx)[0] == 403)
check("the old kind of link still works", ask(one["path"])[0] == 200)
check("the key and certificate are for this server's own eyes", oct(os.stat(D + "/tls").st_mode)[-3:] == "700", sorted(os.listdir(D + "/tls")))
print("Awkward callers"); slow = [socket.create_connection(("127.0.0.1", SAFE)) for _ in range(60)]; t = time.time(); c = ask(one["path"], base=S, ctx=ctx)[0]; check("60 that say nothing hold nobody up", c == 200 and time.time() - t < 1.5, round(time.time() - t, 2)); [s.close() for s in slow]
for junk in (b"GET / HTTP/1.1\r\n\r\n", b"\x16\x03\x01\xff\xff" + os.urandom(400), b"\x00"):
    s = socket.create_connection(("127.0.0.1", SAFE)); s.sendall(junk); s.settimeout(4)
    try: s.recv(100)
    except OSError: pass
    s.close()
check("nonsense changes nothing", ask(one["path"], base=S, ctx=ctx)[0] == 200 and "Traceback" not in log())
from playwright.sync_api import sync_playwright
os.makedirs("/tmp/shots", exist_ok=True); home = W + "/home"; db = home + "/.pki/nssdb"; os.makedirs(db); [subprocess.run(["certutil", "-d", "sql:" + db, *a], check=True) for a in (["-N", "--empty-password"], ["-A", "-t", "C,,", "-n", "root", "-i", W + "/root.pem"])] if shutil.which("certutil") else None
CHROME = next((c for c in ("/usr/bin/google-chrome", "/opt/google/chrome/chrome") if os.path.exists(c)), None)
if CHROME and shutil.which("certutil"):
    with sync_playwright() as p:
        b = p.chromium.launch(executable_path=CHROME, env=dict(os.environ, HOME=home), args=["--autoplay-policy=no-user-gesture-required", "--mute-audio", "--enable-features=HttpsFirstBalancedMode"]); g = b.new_page(viewport=dict(width=390, height=844), device_scale_factor=2); wrong = []; g.on("pageerror", lambda e: wrong.append(str(e))); r = g.goto(link)
        g.wait_for_function("document.getElementById('v').readyState >= 1", timeout=20000); g.evaluate("document.getElementById('v').play()"); time.sleep(2); g.evaluate("document.getElementById('v').currentTime = 30"); time.sleep(2)
        x = g.evaluate("(() => { const v = document.getElementById('v'); return [isSecureContext, v.currentTime, v.videoWidth, v.error && v.error.message] })()"); check("Chrome opens it as secure, and plays and winds it", x[0] and 31 < x[1] < 36 and x[2] > 0 and not x[3] and not wrong, (b.version, x, r.security_details(), wrong)); g.screenshot(path="/tmp/shots/secure.png")
        again = until(lambda: serial()[0] != first[0], 90); at = g.evaluate("document.getElementById('v').currentTime"); check("the next certificate comes when half the time is gone, and the one watching sees nothing of it", again is not None and at > 33 and not g.evaluate("!!document.getElementById('v').error"), (again, "s", at)); b.close()
else: print("  (no Chrome here that can be told to trust the test server)"); check("the next certificate comes when half the time is gone", until(lambda: serial()[0] != first[0], 90))
print("Started again, another address, and the issuer away"); peb.kill(); peb.wait(); rec.kill(); rec.wait(); n = log().count("links are secure until"); rec = start(); check("the certificate is kept", until(lambda: share()["link"], 10) is not None and log().count("links are secure until") == n, n)
peb = pebble(144 * 3600); two = lambda p="/api/status", m="GET": ask(p, m, headers={"Host": f"127.0.0.2:{PORT}"}); two(); check("a second address doesn't take over from one in use", json.load(open(D + "/secure.json"))["address"] == "127.0.0.1")
rec.kill(); rec.wait(); rec = start(); two(); took = until(lambda: "127.0.0.2" in (json.loads(two("/api/recordings/h264/share", "POST")[1])["link"] or "")); ctx = trust(); check("a new address, a new certificate", took and serial("127.0.0.2")[1] == (("IP Address", "127.0.0.2"),), (took, "s"))
rec.kill(); rec.wait(); rec = start()
for h in ("example.com", "recorder.local:1", "::1", "[::1]:80", "", "999.1.1.1", "127.0.0.2.evil"): ask("/api/status", headers={"Host": h})
check("only an address counts as one", json.load(open(D + "/secure.json"))["address"] == "127.0.0.2"); two()
got = log().count("links are secure until"); time.sleep(8); check("and no more are fetched than needed", log().count("links are secure until") == got, got)
peb.kill(); peb.wait(); rec.kill(); rec.wait(); shutil.rmtree(D + "/tls"); rec = start(); knock(); took = until(lambda: told()["why"], 20); one = share("mpeg2"); check("the issuer doesn't answer: the old way, and it says why", took and one["link"] is None and ask(one["path"])[0] == 200, told())
time.sleep(8); check("it doesn't go on asking", log().count("no certificate:") == 1, log().count("no certificate:"))
rec.kill(); rec.wait(); hold = socket.socket(); hold.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); hold.bind(("0.0.0.0", SAFE)); hold.listen(); rec = start(); time.sleep(1); check("the port taken by something else: the recorder goes on without", told()["why"] and share()["link"] is None, told()); hold.close()
rec.kill(); rec.wait(); conf.pop("issuer"); conf["secure_port"] = SAFE; json.dump(conf, open(D + "/conf", "w")); os.remove(D + "/secure.json"); shutil.rmtree(D + "/tls", ignore_errors=True); rec = start(); knock(); ask("/api/status", headers={"Host": "192.168.1.20:8090"}); time.sleep(5); check("a recorder at home never asks Let's Encrypt", told()["why"] == "" and not os.path.exists(D + "/tls"), told())
rec.kill(); rec.wait(); print(log()[-1800:]); print("===", "all as they should be" if not bad else "NOT SO: " + "; ".join(bad))
