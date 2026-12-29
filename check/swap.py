"""A server as it is today, with the recorder before and recordings of its own: it takes the new recorder and is asked to share one, as the service it is."""
import json, os, re, subprocess, time, urllib.error, urllib.request
def run(c, t=300): r = subprocess.run(c, shell=True, capture_output=True, text=True, timeout=t, executable="/bin/bash"); return (r.stdout + r.stderr).strip()
KEY = "k" * 24; src = os.environ["SRC"]; H = "http://127.0.0.1:8090"
def ask(p, method="GET", key=KEY):
    try: a = urllib.request.urlopen(urllib.request.Request(H + p, headers={"X-Key": key} if key else {}, method=method, data=b"" if method == "POST" else None), timeout=10); return a.status, a.read()
    except urllib.error.HTTPError as e: return e.code, b""
    except OSError as e: return 0, str(e).encode()
run(f"sudo mkdir -p /opt/kuetv /var/lib/kuetv/rec; sudo cp {src}/check/before.py /opt/kuetv/recorder.py; sudo cp {src}/check/src/h264.ts /var/lib/kuetv/rec/11-1.ts")
now = int(time.time() * 1000)
json.dump([dict(id="11-1", file="11-1.ts", title="One", channel="C", start=now - 7200000, stop=now - 7110000, bytes=1, watched=False, seconds=90, fixing=False, pictures=1, locked=False)], open("/tmp/recordings.json", "w"))
json.dump(dict(plans=[dict(id=99, title="Tomorrow", channel="C", start=now + 86400000, stop=now + 90000000, urls=["http://127.0.0.1:1/x.ts"], free=1)]), open("/tmp/plans.json", "w")); json.dump({"on": False}, open("/tmp/words.json", "w"))
json.dump(dict(key=KEY, port=8090, dir="/var/lib/kuetv", keep_free_gb=1), open("/tmp/conf", "w"))
y = open(src + "/cloud-recorder/cloud-init.yaml").read(); u = re.search(r"- path: /etc/systemd/system/kuetv-recorder.service\n    content: \|\n((?:      .*\n)+)", y).group(1)
open("/tmp/unit", "w").write("\n".join(l[6:] for l in u.split("\n") if "ExecStartPre" not in l))
print(run("for f in recordings plans words; do sudo cp /tmp/$f.json /var/lib/kuetv/; done; sudo cp /tmp/unit /etc/systemd/system/kuetv-recorder.service; sudo cp /tmp/conf /etc/kuetv-recorder.conf; sudo systemctl daemon-reload; sudo systemctl start kuetv-recorder")); time.sleep(4)
print("before: version", json.loads(ask("/api/status")[1])["version"], "| asked to share:", ask("/api/recordings/11-1/share", "POST")[0])
run(f"sudo cp {src}/cloud-recorder/recorder.py /opt/kuetv/recorder.py.new; sudo mv /opt/kuetv/recorder.py.new /opt/kuetv/recorder.py; sudo systemctl restart kuetv-recorder"); time.sleep(4)
s = json.loads(ask("/api/status")[1]); code, b = ask("/api/recordings/11-1/share", "POST"); link = json.loads(b)["path"]
for _ in range(60):
    x = json.loads(ask(link + "/state", key=None)[1])
    if x["ready"]: break
    time.sleep(1)
door = run("sudo ss -ltnp | grep ':443 '; sudo iptables -S INPUT | grep 'dport 443'; sudo openssl s_client -connect 127.0.0.1:443 </dev/null 2>&1 | grep -ci alert"); print("port 443:", door.replace("\n", " / "))
sec = json.loads(ask("/api/status")[1])["secure"]; print("secure:", sec)
ok = s["version"] == int(re.search(r"^VERSION = (\d+)", open(src + "/cloud-recorder/recorder.py").read(), re.M).group(1)) and door.count("443") >= 2 and sec["asked"] and not sec["why"] and s["plans"] == 1 and code == 200 and x["ready"] and ask(link, key=None)[0] == 200 and ask(link + "/v.mp4", key=None)[0] == 200
print("after: version", s["version"], "plans kept", s["plans"], "shared", code, x, "===", "swap as it should be" if ok else "SWAP NOT SO"); print(run("sudo journalctl -u kuetv-recorder --no-pager -o cat | tail -8"))
