# v2026.12.30
"""starling.py OUT: Starling's own page in KueMoney on a pretend phone, and what Starling itself answers to a token that is no token."""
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
def notify(n, **k):
    n = dict(n, **k); q = shlex.quote
    c = f"am broadcast --user 0 -n '{n['app']}/bank.Bank$Say' --ei id {n['id']}" + ''.join(f' --es {x} {q(n[x])}' for x in ('title', 'text', 'big', 'lines') if x in n)
    if 'at' in n: c += f" --el when {n['at']}"
    for x in ('sum', 'group'): c += f' --ez {x} true' if n.get(x) else ''
    r = script(c)
    if 'result=0' not in r: say('NOT SENT', n, r[-300:])
def ask(what, wait=60):
    sh(f'rm -f {D}/files/{what}.json'); sh(f'am start -n {PK}/{PK}.CheckActivity --es do {what}'); end = time.time() + wait
    while time.time() < end:
        time.sleep(1)
        if sh(f'ls {D}/files/{what}.json 2>/dev/null').strip().endswith('.json'):
            run(['adb', 'pull', f'{D}/files/{what}.json', f'/tmp/{what}.json']); return json.load(open(f'/tmp/{what}.json'))
    say('NO ANSWER', what); return {}
def entries(b=None): return sorted([t['pence'], t['text'], t['account']] for t in (b or ask('books')).get('txns', []))
def words(): return ' | '.join(n['text'] for n in nodes() if n['text'])
W, H = [int(v) for v in re.search(r'(\d+)x(\d+)', sh('wm size')).groups()]
def seek(text, whole=True, times=9):
    """Goes down the page until the words are on it."""
    was = None
    for k in range(times):
        n = find(text, whole); now = words()
        if n and H * .06 < n['b'][1] < (H * .97 if now == was else H * .85): return n
        was = now
        sh(f'input swipe {W // 2} {int(H * .72)} {W // 2} {int(H * .42)} 400'); time.sleep(.9)
    say('NOT ON THE PAGE:', text, '|', words()[:500]); return None
def tapped(text, whole=True, times=9):
    n = seek(text, whole, times)
    if n: tap(n); time.sleep(1.2)
    return bool(n)
def up():
    for k in range(5): sh(f'input swipe {W // 2} {int(H * .35)} {W // 2} {int(H * .85)} 200')
    time.sleep(.8)
def spending(): country('gb'); start(A); time.sleep(2.5); press('Spending'); time.sleep(1.5)
say('screen', W, H, 'API', API, 'extension S', sh('getprop build.version.extensions.s'), 'country', sh('getprop gsm.sim.operator.iso-country'), 'clock', sh('getprop persist.sys.timezone'))
def country(c): sh(f'setprop gsm.sim.operator.iso-country {c}; setprop gsm.operator.iso-country {c}')
country('gb'); sh('setprop persist.sys.timezone Europe/London; cmd time_zone_detector set_auto_detection_enabled false; am broadcast -a android.intent.action.TIMEZONE_CHANGED --es time-zone Europe/London')
for f in sorted(os.listdir('apk/banks')): say(f, run(['adb', 'install', '-r', '-g', 'apk/banks/' + f], 200)[-60:])
say(run(['adb', 'install', '-r', '-g', f'apk/new/{A}.apk'], 300)[-60:])


start(A); time.sleep(7); press('Spending'); time.sleep(2); tapped('Your banks'); time.sleep(2); shot('1-banks'); tapped('Starling Bank'); time.sleep(2); shot('2-starling'); say(words()[:900])
n = seek('Starling token'); check(bool(n), "Starling's own link is there")
if n:
    sh(f"input tap {W // 3} {n['b'][3] + int(H * .035)}"); time.sleep(1); sh('input text notatoken'); sh('input keyevent 111'); time.sleep(1); tapped('Link Starling'); time.sleep(9); shot('3-refused'); w = words(); check("didn't accept the token" in w, 'Starling itself answers and refuses it', w[:900])
check(not crashes(A), 'nothing fell over', crashes(A)); say('FAILED' if FAIL else 'ALL GOOD', len(FAIL))
