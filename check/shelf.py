# v2026.12.29.2
"""shelf.py OUT: what KueBooks puts on the shelf from a folder of the phone, picked with the phone's own picker: books, and not the words about an audiobook."""
from look import *
import subprocess, json, html
ready(); A = 'kuebooks'; PK = P(A); D = f'/data/data/{PK}'; FAIL = []
def check(ok, *what):
    say('ok  ' if ok else 'BAD ', *what)
    if not ok: FAIL.append(' '.join(str(w) for w in what))
def shelf():
    m = re.search(r'<string name="books">(.*?)</string>', sh(f'cat {D}/shared_prefs/shelf.xml'), re.S); return sorted(b['title'] for b in (json.loads(html.unescape(m.group(1))) if m else []))
def until(what, secs=20):
    end = time.time() + secs
    while time.time() < end and not what(): time.sleep(1)
    return what()
run(['adb', 'install', '-r', '-g', f'apk/new/{A}.apk'], 300)
T = '/sdcard/Documents/Trial/My books'; line = 'Three in the morning, and the boats lay down on their sides.\n'
for path, size in {'Persuasion - Jane Austen - 1817/Persuasion - Jane Austen - 1817.txt': 9_000, 'Persuasion - Jane Austen - 1817/01.mp3': 40_000, 'Emma/CD 1/01.m4b': 40_000, 'Emma/Emma.txt': 9_000,
                   'Notes.txt': 900, '2026-07-21 Response to a complaint.pdf': 9_000, 'A manual.pdf': 9_000, '../Letter.pdf': 9_000, '../Dune.epub': 9_000, '../A long letter.txt': 90_000, 'A whole novel.txt': 300_000, 'Stories/A long story.txt': 30_000}.items():
    open('/tmp/f', 'w').write((line * (size // len(line) + 1))[:size]); run(['adb', 'push', '/tmp/f', '/data/local/tmp/f']); sh(f'mkdir -p "{T}/{os.path.dirname(path)}"; cp /data/local/tmp/f "{T}/{path}"')
sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Documents; logcat -c')
start(A); time.sleep(8); press('Add books'); time.sleep(2); shot('1-add'); press('A whole folder'); time.sleep(4); shot('2-picker')
if not find('Trial'):
    if not find('Documents'): press('Show roots'); time.sleep(1.5); shot('2b-roots'); (press('sdk_gphone', False, 4)); time.sleep(2)
    press('Documents'); time.sleep(2)
press('Trial'); time.sleep(2); shot('3-folder'); press('USE THIS FOLDER', False); time.sleep(2); press('ALLOW'); time.sleep(5)
WANT = ['A long story', 'A manual', 'A whole novel', 'Dune']; until(lambda: shelf() == WANT); check(shelf() == WANT, 'only the books', shelf()); shot('4-added')
# An older shelf that has the words on it, looked in a minute ago: they go when the app is next opened
sh(f'am force-stop {PK}'); sh(f"sed -i -E 's#<int name=\"rules\"[^>]*/>##; s#<long name=\"looked\"[^>]*/>#<long name=\"looked\" value=\"{int(time.time() * 1000) - 60_000}\" />#' {D}/shared_prefs/shelf.xml")
x = sh(f'cat {D}/shared_prefs/shelf.xml'); one = json.loads(html.unescape(re.search(r'<string name="books">(.*?)</string>', x, re.S).group(1)))
old = next(b for b in one if b['title'] == 'A whole novel'); one.append(dict(old, id='p:old:old', title='Persuasion - Jane Austen - 1817', uri=old['uri'].replace('A%20whole%20novel.txt', 'gone.txt')))
open('/tmp/s.xml', 'w').write(re.sub(r'(<string name="books">).*?(</string>)', lambda m: m.group(1) + html.escape(json.dumps(one)) + m.group(2), x, flags=re.S)); uid = sh(f'stat -c %u {D}')
run(['adb', 'push', '/tmp/s.xml', '/data/local/tmp/s']); sh(f'cp /data/local/tmp/s {D}/shared_prefs/shelf.xml; chown {uid}:{uid} {D}/shared_prefs/shelf.xml; restorecon -R {D}/shared_prefs')
check(len(shelf()) == 5, 'an older shelf', shelf()); start(A); until(lambda: shelf() == WANT); check(shelf() == WANT, 'put right when it is opened', shelf()); shot('5-shelf')
# The switch
W = int(re.search(r'(\d+)x', sh('wm size')).group(1)); b = find('Books')['b']; sh(f'input tap {W * 902 // 950} {(b[1] + b[3]) // 2}'); time.sleep(2)  # the cog has no words to be found by
check(bool(find('Look and feel')), 'Settings opened')
if not find('Where books come from'): press('KueBooks')
press('Where books come from'); time.sleep(1.5); s = find('Only books on the shelf')
if not s: sh('input swipe 540 1700 540 900 300'); time.sleep(1.5)
shot('6-switch'); press('Only books on the shelf'); until(lambda: len(shelf()) == 10); check(len(shelf()) == 10, 'switch off: everything', shelf()); shot('7-off')
press('Only books on the shelf'); until(lambda: shelf() == WANT); check(shelf() == WANT, 'on again: only the books', shelf())
say('report', sh(f'cat {D}/files/report.txt')[-600:]); c = crashes(A); check(not c, 'nothing fell over', *c); say('=== BAD', len(FAIL)); [say('  -', f) for f in FAIL]
