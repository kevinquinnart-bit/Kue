# v2026.12.30
"""both.py OUT: KueSounds' audiobooks on KueBooks' shelf, and Listen, with the two apps on one pretend phone (send.py --sounds)."""
from look import *
import subprocess, json, html
from PIL import Image, ImageDraw
ready(); W = int(re.search(r'(\d+)x', sh('wm size')).group(1)); B, S = P('kuebooks'), P('kuesounds'); DB, DS = f'/data/data/{B}', f'/data/data/{S}'; FAIL = []
def check(ok, *what):
    say('ok  ' if ok else 'BAD ', *what)
    if not ok: FAIL.append(' '.join(str(w) for w in what))
def until(what, secs=20):
    end = time.time() + secs
    while time.time() < end and not what(): time.sleep(1)
    return what()
def words(): return [n['text'] for n in nodes() if n['text']]
def top(): return (re.search(r'(art\.kquinn\.\w+|com\.\S+)/', sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"')) or [None, ''])[1]
def books():
    m = re.search(r'<string name="books">(.*?)</string>', sh(f'cat {DB}/shared_prefs/audiobooks.xml'), re.S); return {b['title']: b for b in (json.loads(html.unescape(m.group(1))) if m else [])}
def plays():
    """What KueSounds' player says of itself: playing or not, how far into the chapter (in s), and the chapter."""
    x = sh('dumpsys media_session'); i = x.find(f'package={S}'); x = x[i:i + 3500] if i >= 0 else ''; s = re.search(r'state=PlaybackState \{state=(\w+)\(?(\d*)\)?, position=(\d+).*?updated=(\d+)', x); d = re.search(r'description=([^\n]*)', x)
    if not s: return ('', 0, '')
    on = 'PLAYING' in s.group(1) or s.group(2) == '3' or s.group(1) == '3'; up = float(sh('cat /proc/uptime').split()[0]) * 1000; return (on, int(s.group(3)) / 1000 + ((up - int(s.group(4))) / 1000 if on else 0), d.group(1) if d else '')
def dots(title):
    '''The three dots have no words to be found by: they stand at the end of the row.'''
    b = [x for x in nodes() if x['text'] == title][-1]['b']; sh(f'input tap {W * 1010 // 1080} {b[1] + W * 50 // 1080}'); time.sleep(1.5)
def add_page():
    start('kuebooks'); time.sleep(5); press('Add books'); time.sleep(2); w = words(); return next((x for x in w if 'KueSounds' in x), str(w)[-300:])
run(['adb', 'install', '-r', '-g', 'apk/new/kuebooks.apk'], 300)
w = add_page(); check(w.startswith('With KueSounds on this phone'), 'no KueSounds:', w); sh(f'am force-stop {B}')
r = run('curl -sfL --retry 3 -o /tmp/ks.apk https://github.com/kevinquinnart-bit/Kue/releases/download/kuesounds/KueSounds.apk && adb install -g /tmp/ks.apk', 300); say('the KueSounds on the download now', r[-60:])
w = add_page(); say('with that KueSounds:', w); shot('1-add', 500); sh(f'am force-stop {B}'); run(['adb', 'uninstall', S])
# KueSounds as it is after an update, with three audiobooks, never yet opened
run(['adb', 'install', '-r', '-g', 'apk/new/kuesounds.apk'], 300)
im = Image.new('RGB', (900, 900), '#b01c1c'); d = ImageDraw.Draw(im); d.text((120, 380), 'PERSUASION', fill='white', font_size=110); im.save('/tmp/c.jpg')
run('ffmpeg -y -loglevel error -f lavfi -i sine=frequency=330:duration=600 -b:a 48k /tmp/a.mp3')
sh(f'mkdir -p {DS}/files/art {DS}/files/books {DS}/shared_prefs')
for a, b in (('/tmp/c.jpg', 'files/art/c.jpg'), ('/tmp/a.mp3', 'files/books/a1.mp3'), ('/tmp/a.mp3', 'files/books/a2.mp3')): run(['adb', 'push', a, '/data/local/tmp/x']); sh(f'cp /data/local/tmp/x {DS}/{b}')
OLD = [('d:o1', 'eBooks', 'Somebody', 2), ('d:o2', 'Audiobook', 'Somebody', 2), ('d:o3', 'Horses', 'Maeve Example', 1), ('d:o4', 'Gone from its Drive', 'Somebody', 1)]
part = lambda n: dict(title=f'Chapter {n}', src=f'file://{DS}/files/books/a{n}.mp3', ms=600000, startMs=-1); now = int(time.time() * 1000)
all_ = dict(books=[dict(id='d:one/1', title='Persuasion', author='Jane Austen', kind='audio', parts=[part(1), part(2)], cover=f'{DS}/files/art/c.jpg', looked=True, chapterLook=2, **{'from': 'Drive'}),
    dict(id='l:two', title='The Time Machine', author='H. G. Wells', kind='audio', parts=[part(1)], cover='https://covers.openlibrary.org/b/id/9009316-L.jpg', looked=True, chapterLook=2),
    dict(id='d:three', title='Emma', author='Jane Austen', kind='audio', parts=[part(2)], looked=True, chapterLook=2), dict(id='e:x', title='Only to be read', kind='epub', src='drive:x'), dict(id='e:h', title='Horses', author='Maeve Example', kind='pdf', src='drive:h', **{'from': 'Drive'}),
    # Kept from before each file was looked at: folders of papers, and one from an account that is no longer there
    *[dict(id=i, title=t, author=a, kind='audio', parts=[dict(src='drive:' + i + str(k)) for k in range(n)], looked=True, **{'from': 'Drive'}) for i, t, a, n in OLD]], marks={})
def put(text, to, own):
    open('/tmp/p', 'w').write(text); run(['adb', 'push', '/tmp/p', '/data/local/tmp/p']); uid = sh(f'stat -c %u {own}'); sh(f'cp /data/local/tmp/p {own}/{to}; chown -R {uid}:{uid} {own}/files {own}/shared_prefs; restorecon -R {own}; chmod 660 {own}/{to}')
put(json.dumps(all_), 'files/books.json', DS)
put(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"d:one/1\">1|60000|0.0|{now - 60000}|0|1.0</string>\n<string name=\"d:three\">0|0|0.0|{now - 900000}|1|1.0</string>\n</map>\n", 'shared_prefs/book-places.xml', DS)
put(json.dumps({'d:o40': 'gone@example.com|books'}), 'files/owners.json', DS)
sh('logcat -c'); start('kuebooks'); T = {'Persuasion', 'The Time Machine', 'Emma'}
SEEN = set(); until(lambda: SEEN.update(books()) or (books() and not set(books()) - T), 60); check('Gone from its Drive' in SEEN or set(books()) == T, 'told of it once'); say('seen on the way', sorted(SEEN))
check(not SEEN & {'eBooks', 'Audiobook', 'Horses'}, 'folders of papers are never on the shelf', sorted(SEEN)); say('KueSounds looked by itself:', sh(f"grep -i 'books:' {DS}/files/notes.txt | tail -3"))
check(sh(f"pidof {S}").strip() and not any(t in sh(f'cat {DS}/files/books.json') for t in ('eBooks', 'Somebody')), 'gone from KueSounds as well, never opened')
check(until(lambda: set(books()) == T), 'the audiobooks are on the shelf', list(books())); until(lambda: all(books()[t]['uri'] for t in ('Persuasion', 'The Time Machine')), 30)
b = books(); check(b['Persuasion']['uri'].startswith('here c.jpg'), 'cover from KueSounds'); c = sh(f'ls {DB}/files/covers').split(); check(len(c) == 2, 'kept here', c); say('cover from the web:', b['The Time Machine']['uri'] or 'NOT FETCHED'); check(not b['Emma']['uri'], 'none has none')
time.sleep(3); shot('2-shelf', 500); n = [x for x in nodes() if x['text'] == 'Persuasion'][-1]['b']; k = Image.open(f'{OUT}/2-shelf.jpg').convert('RGB'); z = k.width / W; c = k.getpixel((int((n[0] - W * 90 // 1080) * z), int((n[1] + W * 30 // 1080) * z))); check(c[0] > 120 and c[1] < 90, 'the red cover is the one shown', c); w = words(); check('Carry on listening' in w and '55%' in w, 'carry on, and how far', w); check(any('3 audiobooks' in x for x in w), 'counted'); check('Audiobook · Finished · KueSounds' in w, 'one finished')
press('Audiobooks'); time.sleep(1); check('Persuasion' in words(), 'shown by themselves'); press('PDFs'); time.sleep(1); check('None here.' in words(), 'and not among the PDFs'); press('All')
for who, how in (('the shell', 'su 2000 '), ('root', '')):
    r = sh(f'{how}content query --uri content://{S}.books/audiobooks'); check('Kue apps only' in r and 'Persuasion' not in r, 'refused:', who, r[:120].replace('\n', ' '))
r = sh(f'su 2000 content read --uri content://{S}.books/cover/d%3Aone%2F1 | head -c 200'); check('Kue apps only' in r, 'its covers too', r[:100])
# Listen, with a KueSounds that was never opened: its first page, then the book
start('kuebooks'); time.sleep(2); press('Carry on listening'); time.sleep(6); check(top() == S, 'KueSounds opened', top()); shot('3-first', 500)
if find('Start listening', False): press('Start listening', False)
ok = until(lambda: plays()[0] is True, 25); p = plays(); check(ok and 60 <= p[1] < 110 and 'Chapter 2' in p[2], 'plays from where it was left', p); time.sleep(2); shot('4-playing', 500)
time.sleep(12); q = plays()[1]; sh('input keyevent KEYCODE_BACK'); time.sleep(1.5); sh('input keyevent KEYCODE_BACK'); time.sleep(2.5); say('two steps back:', top()); start('kuebooks'); time.sleep(3)
press('Carry on listening'); time.sleep(4); p = plays(); check(p[0] is True and p[1] > q + 5, 'pressed again while it plays: it plays on', round(q), p)
# Closed altogether, then Listen on another one
sh(f'am force-stop {S}'); start('kuebooks'); time.sleep(4); n = [x for x in nodes() if x['text'] == 'The Time Machine']; tap(n[-1]); ok = until(lambda: plays()[0] is True, 25); p = plays(); check(ok and p[1] < 40, 'another, from its beginning, from cold', p); shot('5-another', 500)
# From the list of recent apps after it was closed: opens, and does not play
sh(f'am force-stop {S}'); sh(f'am start -n {S}/{S}.MainActivity -a {S}.LISTEN --es book d:one/1 -f 0x10100000'); time.sleep(10); check(plays()[0] is not True and top() == S, 'from the recent apps it does not start by itself', plays(), top())
# A book that has gone
sh(f'am start -n {S}/{S}.MainActivity -a {S}.LISTEN --es book d:gone -f 0x10000000'); time.sleep(5); shot('6-gone', 500); check(top() == S, 'one that has gone', words()[:12])
# Taken off, and the switch
start('kuebooks'); time.sleep(4); check('Carry on listening' in words(), 'back on the shelf'); shot('7-back', 500); dots('Emma'); shot('8-more', 500); r = find('Remove'); check(r and r['b'][3] - r['b'][1] < 120, 'its words on one line', r); press('Remove'); time.sleep(2); check(set(books()) == T - {'Emma'}, 'taken off', list(books()))
sh(f'am force-stop {B}'); start('kuebooks'); time.sleep(5); check(set(books()) == T - {'Emma'}, 'and stays off', list(books()))
n = find('Books')['b']; sh(f'input tap {W * 902 // 950} {(n[1] + n[3]) // 2}'); time.sleep(2)
if not find('Where books come from'): press('KueBooks')
press('Where books come from'); time.sleep(1.5); shot('9-settings', 500); press('Audiobooks from KueSounds'); time.sleep(2); check(not books(), 'switch off: none', list(books())); press('Audiobooks from KueSounds'); check(until(lambda: set(books()) == T), 'on again: all of them', list(books()))
say('KueBooks report', sh(f'cat {DB}/files/report.txt')[-700:]); say('KueSounds notes', sh(f'cat {DS}/files/notes.txt | grep -i -E "book|fail" | tail -8'))
for a in ('kuebooks', 'kuesounds'): c = crashes(a); check(not c, a, 'did not fall over', *c)
say('=== BAD', len(FAIL)); [say('  -', f) for f in FAIL]
