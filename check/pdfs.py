# v2026.12.30
"""pdfs.py OUT: only the last part of banks.py: every sample statement read by Android itself."""
from look import *
import json, shlex
ready(); A = 'kuemoney'; PK = P(A); D = f'/data/data/{PK}'; FAIL = []; API = int(sh('getprop ro.build.version.sdk'))
def stopped(kind, e, where):
    import traceback; say('STOPPED', ' '.join(traceback.format_exception(kind, e, where))[-900:]); say('crashes', crashes(A)); say(sh('logcat -d -t 80', 60)[-4000:])
sys.excepthook = stopped
def check(ok, *what):
    say('ok  ' if ok else 'BAD ', *what)
    if not ok: FAIL.append(' '.join(str(w) for w in what)[:300])
def script(c):
    open('/tmp/c.sh', 'w').write(c + '\n'); run(['adb', 'push', '/tmp/c.sh', '/data/local/tmp/c.sh']); return sh('sh /data/local/tmp/c.sh')
def ask(what, wait=60):
    sh(f'rm -f {D}/files/{what}.json'); sh(f'am start -n {PK}/{PK}.CheckActivity --es do {what}'); end = time.time() + wait
    while time.time() < end:
        time.sleep(1)
        if sh(f'ls {D}/files/{what}.json 2>/dev/null').strip().endswith('.json'):
            run(['adb', 'pull', f'{D}/files/{what}.json', f'/tmp/{what}.json']); return json.load(open(f'/tmp/{what}.json'))
    say('NO ANSWER', what); return {}
def words(): return ' | '.join(n['text'] for n in nodes() if n['text'])
say(run(['adb', 'install', '-r', '-g', f'apk/new/{A}.apk'], 300)[-60:]); start(A); time.sleep(6); PDF = True
# Every sample statement, read by Android itself
if PDF:
    sh(f'mkdir -p {D}/files/pdf'); L = json.load(open('samples/list.json')); uid = sh(f'stat -c %u {D}')
    for f in L: run(['adb', 'push', 'samples/all/' + f, f'{D}/files/pdf/{f}'], 100)
    sh(f'chown -R {uid}:{uid} {D}/files; restorecon -R {D}/files'); r = ask('pdf', 1500); json.dump(r, open(f'{OUT}/pdf.json', 'w')); T = [0, 0, 0, 0]
    for f, x in L.items():
        g = r.get(f, {}); left = list(x); ok = 0
        for t in g.get('txns', []):
            if t in left: left.remove(t); ok += 1
        T = [T[0] + (ok == len(x) == len(g.get('txns', []))), T[1] + ok, T[2] + len(x), T[3] + len(g.get('txns', []))]
        say(f.ljust(40), 'want', len(x), 'got', len(g.get('txns', [])), 'right', ok, 'ADDS' if g.get('adds') else '', g.get('error', ''), g.get('ms'), 'ms', g.get('pages'), 'pages')
    say('SAMPLES exact', T[0], 'of', len(L), '; right', T[1], 'of', T[2], '; given', T[3]); say('crashes', crashes(A))
say('FAILED' if FAIL else 'ALL GOOD', len(FAIL)); [say('  -', f) for f in FAIL]
