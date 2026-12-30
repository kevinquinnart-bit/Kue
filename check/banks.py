# v2026.12.30
"""banks.py OUT: KueMoney on a pretend phone with made-up bank apps under the names Android knows the real ones by. They notify payments and share
statements; what KueMoney then holds is read out by CheckActivity, which only this build has. samples/: public sample statements, fetched by the run."""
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

# First opening
sh('logcat -c'); start(A); time.sleep(7); shot('01-home'); say('home:', words()[:300]); press('Spending'); time.sleep(3); shot('02-spending'); w = words(); say('spending:', w[:600])
check('Your banks' in w and 'Monzo' in w and 'Barclays' in w, 'the bank apps on the phone are found')
b = ask('books'); say('here', b.get('here'), 'area', b.get('area'), b.get('sign'), 'reads PDFs', b.get('pdf'), 'allowed', b.get('allowed'))
notices = json.load(open('check/notices.json'))
for n in notices:
    if n.get('when') == 'before': notify(n)
spending(); tapped('Read their notifications'); time.sleep(2); shot('03-android-asks'); top = sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"'); say(top, '|', words()[:300])
check('settings' in top.lower(), "Android's own page for it opens"); sh('input keyevent BACK'); time.sleep(2); shot('04-back-again')
if API >= 33: check('restricted setting' in words(), 'the way round it shows after a try that came to nothing', words()[-300:])
say(sh(f'cmd notification allow_listener {PK}/{PK}.NoticeListener')); time.sleep(4)
b = ask('books'); check(b.get('allowed'), 'it is allowed'); got = entries(b); want = [n['want'] for n in notices if n.get('when') == 'before']
def hid(b): return len(b.get('choices', {}).get('hidden', []))
check(sum(x not in got for x in want) == hid(b) and got, 'what was still showing is read once it is allowed', got, 'hidden by Android', hid(b))

# A day's notifications
for n in notices:
    if n.get('when') != 'before': notify(n); time.sleep(.5)
time.sleep(5); b = ask('books'); got = entries(b); want = [n['want'] for n in notices if 'want' in n] + [x for n in notices for x in n.get('want2', [])]
gone = [x for x in want if x not in got]; say('read', got); say('hidden by Android', b.get('choices', {}).get('hidden')); H0 = hid(b)
extra = [x for x in got if x not in want]; check(not extra, 'nothing else went in', len(got), 'of', len(want), extra)
wait = b.get('waiting', []); say('waiting', [(x['app'], x['pence'], x['text'], x['wording'], x['other']) for x in wait])
abroad = [x['other'] for x in wait if x['other']]; check(len(gone) + (not abroad) <= H0, 'all are read but what Android hid', gone, abroad, H0); check(abroad == ['HUF804'] or H0, "another country's money is asked about")
check(len([x for x in wait if x['wording'] and not x['other']]) == 1, 'one that is not plain is asked about'); check(not [x for x in wait if not x['wording'] and not x['other']] and not any('Example Garage' in x or 'Rightmove' in x[1] for x in got), 'nothing is read from an app that is no bank')
now = int(time.time() * 1000)
one = dict(app='com.starlingbank.android', id=20, title='Greggs', text='You spent £1.11'); notify(one, at=now); two = dict(one, id=21, title='Boots', text='You spent £2.22'); notify(two)
start(A); time.sleep(66); notify(one, at=now); notify(two); time.sleep(3); got = entries()
check(sum(x[0] == -111 for x in got) == 1, 'the same notification put up again counts once', [x for x in got if x[0] == -111]); check(sum(x[0] == -222 for x in got) == 2, 'two payments worded the same count twice', [x for x in got if x[0] == -222])
# KueMoney not running
n0 = len(entries()); country('gb'); sh('input keyevent HOME'); time.sleep(2); sh(f'kill -9 $(pidof {PK})'); time.sleep(1); say('running after it was closed:', sh(f'pidof {PK}') or 'no')
notify(dict(app='co.uk.getmondo', id=30, title='Trainline', text='You spent £3.33')); time.sleep(20); got = entries(); check(len(got) == n0 + 1 and [-333, 'Trainline', 'Monzo'] in got, 'one that came while KueMoney was closed is read, and nothing twice', len(got) - n0)

# What the person says
spending(); shot('05-spending'); check(tapped('Money out'), 'asked which way it went'); shot('06-asked'); time.sleep(1); b = ask('books'); check([-890, 'Payment', 'Monzo'] in entries(b) or any(x[0] == -890 for x in entries(b)), 'answered, it goes in', [x for x in entries(b) if x[0] == -890], b.get('choices', {}).get('wordings'))
notify(dict(app='co.uk.getmondo', id=31, title='Notice', text='Holiday pot, £9.10')); time.sleep(3); check(any(x[0] == -910 for x in entries()), 'the next one worded the same goes in by itself')
spending(); tapped('Your banks'); time.sleep(1.5); tapped('Another app'); time.sleep(2.5); shot('06-apps'); check(not find('Example Mail'), 'mail is not offered'); check(tapped('York Credit Union'), 'an app not listed can be chosen'); time.sleep(1)
notify(dict(app='com.example.creditunion', id=3, title='Payment', text='You paid £30.00 to Example Garage')); time.sleep(3); check([-3000, 'Example Garage', 'York Credit Union'] in entries(), 'and its payment goes in')
spending(); n = None
if abroad: check(tapped('Metró'), 'the foreign one can be tapped'); shot('07-foreign'); n = find('Amount'); say(words()[:400])
if n:
    sh(f"input tap {W // 2} {n['b'][3] + int(H * .035)}"); time.sleep(1); sh('input text 1.77'); time.sleep(.6); sh('input keyevent 111'); time.sleep(.6); shot('08-foreign-typed'); tapped('Save'); time.sleep(1)
    b = ask('books'); check(any(x[0] == -177 and x[2] == 'Revolut' for x in entries(b)) and not [x for x in b['waiting'] if x['other']], 'what it came to goes in', [x for x in entries(b) if x[0] == -177])
spending(); tapped('Your banks'); time.sleep(2); tapped('Starling Bank'); time.sleep(1.5); up(); shot('09-starling'); check(tapped('Link Starling', True, 6), "Starling's own link is there"); start(A); time.sleep(1); sh('input keyevent BACK'); time.sleep(1); shot('09-banks'); say('banks:', words()[:700]); tapped('Monzo'); time.sleep(1.5); shot('10-monzo'); say('Monzo:', words()[:700])
check(tapped('Read its notifications'), 'one bank can be left out'); time.sleep(1); notify(dict(app='co.uk.getmondo', id=32, title='Zizzi', text='You spent £4.44')); time.sleep(3); check(not any(x[0] == -444 for x in entries()), 'left out, nothing of it is read')
start(A); time.sleep(2); shot('11-left-out'); sh('input keyevent BACK'); time.sleep(1.5); tapped('Monzo'); time.sleep(1.5); tapped('Read its notifications'); time.sleep(1); notify(dict(app='co.uk.getmondo', id=33, title='Zizzi', text='You spent £5.55')); time.sleep(3); check(any(x[0] == -555 for x in entries()), 'and read again once it is back on')
sh('input keyevent BACK'); time.sleep(1); sh('input keyevent BACK'); time.sleep(1); say('after going back twice:', words()[:120])

# Statements shared from a bank's app
def give(app, files):
    uid = sh(f'stat -c %u /data/data/{app}'); sh(f'mkdir -p /data/data/{app}/files')
    for f in files: run(['adb', 'push', f, '/data/local/tmp/f']); sh(f"cp /data/local/tmp/f '/data/data/{app}/files/{os.path.basename(f)}'")
    sh(f'chown -R {uid}:{uid} /data/data/{app}/files; restorecon -R /data/data/{app}/files')
def read_it():
    for k in range(30):
        time.sleep(1)
        if 'Reading it' not in words(): break
    time.sleep(1)
def share(app, names, type, act='android.intent.action.SEND'):
    r = sh(f"am start -n {app}/bank.Bank --es files '{names}' --es type '{type}' --es act {act}"); time.sleep(3); read_it(); return r
csv = 'Date,Description,Amount\n01/12/2026,EXAMPLE HOMES RENT,-850.00\n03/12/2026,ACME LTD,1200.00\n'; open('/tmp/december.csv', 'w').write(csv)
give('co.uk.getmondo', ['samples/monzo.pdf', '/tmp/december.csv', 'samples/locked.pdf']); give('com.barclays.android.barclaysmobilebanking', ['samples/barclays.pdf', 'samples/hsbc.pdf'])
say('takes a shared PDF:', sh('cmd package query-activities --brief -a android.intent.action.SEND -t application/pdf | grep kuemoney'))
PDF = b.get('pdf'); before = len(entries()); share('co.uk.getmondo', 'monzo.pdf', 'application/pdf'); shot('12-shared-pdf'); w = words(); say('shared:', w[:700])
if PDF:
    check('8 entries' in w and "Adds up to the statement's own balances." in w, 'a statement shared from the bank is read and adds up'); check('Monzo' in w, 'and KueMoney knows whose it is')
    check(tapped('Bring in 8'), 'it can be brought in'); time.sleep(1.5); got = entries(); check(len(got) == before + 8, 'all of it went in', len(got) - before)
    share('co.uk.getmondo', 'monzo.pdf', 'application/pdf'); w = words(); check('Bring in 0' in w or 'Already in KueMoney' in w, 'the same one again brings nothing new', w[:300]); shot('13-again'); tapped('Not now')
    share('com.barclays.android.barclaysmobilebanking', 'barclays.pdf,hsbc.pdf', 'application/pdf', 'android.intent.action.SEND_MULTIPLE'); w = words(); check('18 entries' in w, 'two at once', w[:300]); shot('14-two'); tapped('Not now')
    share('co.uk.getmondo', 'locked.pdf', 'application/pdf'); w = words(); check('This statement is locked' in w, 'a locked one asks for its password', w[:200]); shot('15-locked'); n = find("The statement's password")
    if n:
        sh(f"input tap {W // 3} {n['b'][3] + int(H * .035)}"); time.sleep(1); sh('input text wrong'); sh('input keyevent 111'); time.sleep(.5); tapped('Open it'); time.sleep(1); read_it(); check("isn't its password" in words(), 'a wrong password is said', words()[:200])
        n = find("The statement's password") or n; sh(f"input tap {W // 3} {n['b'][3] + int(H * .035)}"); time.sleep(1); sh('input keyevent MOVE_END ' + 'DEL ' * 8); sh('input text York1'); sh('input keyevent 111'); time.sleep(.5); tapped('Open it'); time.sleep(1); read_it(); w = words(); check('9 entries' in w, 'and the right one opens it', w[:300]); shot('16-unlocked'); tapped('Not now')
else: check("can't read a PDF" in w or 'Choose CSV' in w, 'a phone that cannot read a PDF says so', w[:300])
before = len(entries()); share('co.uk.getmondo', 'december.csv', 'text/csv', 'android.intent.action.VIEW'); w = words(); shot('17-csv'); check('2 entries' in w, 'a CSV opened from the bank is read', w[:300]); tapped('Bring in 2'); time.sleep(1.5); check(len(entries()) == before + 2, 'and brought in')
check(not crashes(A), 'nothing fell over', crashes(A)); spending(); shot('18-spending')
if H0: tapped('Your banks'); time.sleep(1.5); shot('18-hidden'); check('Android hid' in words(), 'it says what Android hid'); press("Open Android's settings"); time.sleep(2); shot('18-settings'); say('settings:', words()[:300]); check('settings' in sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"').lower(), "Android's notification settings open"); sh('input keyevent BACK')

# In other countries
for c, sign, bank in (('ie', '€', 'An Post Money'), ('us', '$', 'Chase')):
    sh(f'pm clear {PK}; pm grant {PK} android.permission.POST_NOTIFICATIONS'); country(c); start(A); time.sleep(4); b = ask('books'); check(b.get('area') == c.upper() and b.get('sign') == sign, 'a phone from', c, 'has its own banks and money', b.get('area'), b.get('sign'))
    press('Spending'); time.sleep(1.5); press('Your banks'); time.sleep(1.5); tapped('Other banks in', False); time.sleep(1); check(bool(seek(bank, True, 14)), bank, 'is listed'); shot('19-' + c)
country('gb'); sh(f'pm clear {PK}; pm grant {PK} android.permission.POST_NOTIFICATIONS'); start(A); time.sleep(4)
# With Android's own reader of notifications turned off (Enhanced notifications), none is hidden
if H0:
    sh(f'cmd notification allow_listener {PK}/{PK}.NoticeListener'); sh('am start -a android.settings.NOTIFICATION_SETTINGS'); time.sleep(3); say('switch', tapped('Enhanced notifications', False, 14)); time.sleep(2); shot('20-enhanced'); say(words()[:900]); start(A); time.sleep(2)
    for n in notices: notify(dict(n, id=n['id'] + 100)); time.sleep(.3)
    time.sleep(4); b = ask('books'); got = entries(b); check(all(x in got for x in want) and not hid(b), 'with Enhanced notifications off all are read', [x for x in want if x not in got], hid(b))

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
