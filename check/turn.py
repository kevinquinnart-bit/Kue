# v2026.12.29.2
"""turn.py OUT: KueBooks' covers and page turns on a pretend phone, with real free ebooks (books/), a PDF and a comic made here."""
from look import *
import zipfile, subprocess, json, html
from PIL import Image, ImageDraw, ImageChops, ImageStat
ready(); A = 'kuebooks'; PK = P(A); D = f'/data/data/{PK}'
FAIL = []
def stopped(kind, e, where):
    import traceback; say('STOPPED', ' '.join(traceback.format_exception(kind, e, where))[-600:]); say('crashes', crashes(A)); say(sh('logcat -d -t 60', 60)[-3000:]); say(sh('dumpsys activity processes | grep -i -m5 "not responding"', 60))
sys.excepthook = stopped
def check(ok, *what):
    say('ok  ' if ok else 'BAD ', *what)
    if not ok: FAIL.append(' '.join(str(w) for w in what))
def png(n):
    with open(f'/tmp/{n}.png', 'wb') as f: subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=f, timeout=150)
    im = Image.open(f'/tmp/{n}.png').convert('RGB'); im.resize((im.width * 400 // im.width, im.height * 400 // im.width)).save(f'{OUT}/{n}.jpg', quality=72); return im
def pref(key):
    x = sh(f'cat {D}/shared_prefs/shelf.xml'); m = re.search(r'<string name="%s">(.*?)</string>' % re.escape(key), x, re.S); return json.loads(html.unescape(m.group(1))) if m else None
def place(id): return (pref('places') or {}).get(id, {})
def report(): return sh(f'cat {D}/files/report.txt')
W, H = [int(v) for v in re.search(r'(\d+)x(\d+)', sh('wm size')).groups()]
say('screen', W, H, 'WebView', sh('dumpsys webviewupdate | grep -m1 "Current WebView"'))
def make():
    os.makedirs('books', exist_ok=True); pages = []
    for i in range(1, 9):
        im = Image.new('RGB', (900, 1270), 'white'); d = ImageDraw.Draw(im); d.rectangle((40, 40, 860, 1230), outline='navy', width=6)
        for k in range(24): d.text((90, 100 + k * 44), f'Page {i}, line {k}. The boats lay down on their sides.', fill='black', font_size=28)
        d.text((330, 1140), str(i), fill='red', font_size=80); pages.append(im)
    pages[0].save('books/pdf.pdf', save_all=True, append_images=pages[1:])
    z = zipfile.ZipFile('books/comic.cbz', 'w')
    for i, im in enumerate(pages): im.resize((700, 1100 if i % 2 else 800)).save('/tmp/p.jpg'); z.write('/tmp/p.jpg', f'p{i + 1}.jpg')
    z.close()
    # An audiobook's words, named as those files are: its cover is only to be had by its name
    open('books/words.txt', 'w').write('Dracula - Bram Stoker - 1897\n\nThree in the morning, and the boats lay down on their sides.\n' * 40)
make()
if os.environ.get('HWUI'): sh('setprop debug.hwui.renderer ' + os.environ['HWUI'])
say('draws with', sh('getprop debug.hwui.renderer; getprop ro.hwui.use_vulkan').split())
run(['adb', 'install', '-r', '-g', f'apk/new/{A}.apk'], 300); start(A); time.sleep(6); sh(f'am force-stop {PK}')
# On the shelf without ever being opened
uid = sh(f'stat -c %u {D}'); shelf = []
for f in sorted(os.listdir('books')):
    n, k = f.rsplit('.', 1); sh(f'mkdir -p {D}/files/mine'); run(['adb', 'push', f'books/{f}', '/data/local/tmp/b']); t = f'{D}/files/mine/{f}'
    sh(f'cp /data/local/tmp/b {t}'); shelf.append(dict(id=f'f:{n}', title='Dracula - Bram Stoker - 1897' if n == 'words' else n, author='', kind=k, account='', uri=f'file://{t}', size=os.path.getsize('books/' + f), added=1, named=False))
sh(f'chown -R {uid}:{uid} {D}/files; restorecon -R {D}/files; mkdir -p {D}/shared_prefs')
open('/tmp/shelf.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"books\">" + html.escape(json.dumps(shelf)) + '</string>\n</map>\n')
run(['adb', 'push', '/tmp/shelf.xml', '/data/local/tmp/s']); sh(f'cp /data/local/tmp/s {D}/shared_prefs/shelf.xml; chown -R {uid}:{uid} {D}/shared_prefs; restorecon -R {D}/shared_prefs; chmod 660 {D}/shared_prefs/shelf.xml')
sh('logcat -c'); start(A); time.sleep(14); png('01-shelf')
got = sh(f'ls {D}/files/covers').split(); check(len(got) >= len(shelf) - 1, 'covers without opening', len(got), 'of', len(shelf), got)
sh(f'input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 300'); time.sleep(2); png('02-shelf-down')
ICONS = dict(contents=694, look=798, aloud=900, mark=1008)
def icon(n):
    '''The signs have no words to be found by: they stand on the line of the chapter's name.'''
    b = next((x['b'] for x in nodes() if re.search(r' of \d+$', x['text'])), [0, H * 390 // 2400] * 2); sh(f'input tap {W * ICONS[n] // 1080} {(b[1] + b[3]) // 2}'); time.sleep(1.2)
def inside(): return P(A) in sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"') and not find('Add books')
def title(id): return next((b['title'] for b in pref('books') or [] if b['id'] == id), id)
def open_(id, wait=5):
    sh(f'am force-stop {PK}'); start(A); time.sleep(4); t = title(id)
    for k in range(5):
        n = find(t)
        if n: tap(n); time.sleep(wait); return True
        sh(f'input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 2} 300'); time.sleep(1.2)
    say('NOT ON THE SHELF', id, t); return False
def swipe(way, ms=220, y=.62, far=.6):
    """A finger as the touch screen sends it: `input swipe` waits for the app after each step and leaves the steps out when that is slow."""
    a, b = (W * (.5 + far / 2), W * (.5 - far / 2)); a, b = (a, b) if way > 0 else (b, a); sh(f'input swipe {int(a)} {int(H * y)} {int(b)} {int(H * y)} {ms}')
def at(id): time.sleep(.5); p = place(id); return p.get('part', 0), round(p.get('frac', 0), 4)
def like(a, b, box):
    """The largest difference of any part of two pictures, 0 the same."""
    d = ImageChops.difference(a.crop(box), b.crop(box)).convert('L').resize((40, 40), Image.BOX); return max(d.getdata())
BODY = (0, int(H * .2), W, int(H * .88))
def ebook(id, name):
    if not open_(id): return check(False, 'opened', id)
    s0 = png(f'{name}-a'); p0 = at(id); say(name, 'opens at', p0); swipe(1); time.sleep(1.4); s1 = png(f'{name}-b'); p1 = at(id)
    check(p1 > p0, name, 'a swipe left goes on a page', p0, p1); check(like(s0, s1, BODY) > 6, name, 'the page is another one')
    swipe(-1); time.sleep(1.4); s2 = png(f'{name}-c'); p2 = at(id); check(p2 == p0, name, 'a swipe right goes back', p2); check(like(s0, s2, BODY) < 6, name, 'to the very same page', like(s0, s2, BODY))
    # Held part of the way: what lies flat is where it was
    y = int(H * .7); sh(f'input motionevent DOWN {int(W * .92)} {y}')
    for k in range(1, 13): sh(f'input motionevent MOVE {int(W * (.92 - .035 * k))} {y - 2 * k}')
    time.sleep(.5); h = png(f'{name}-held'); d = like(s2, h, (0, int(H * .2), int(W * .16), int(H * .8))); check(d < 7, name, 'held half way, the flat part is as it was', d); check(like(s2, h, BODY) > 6, name, 'and the page is lifted')
    for k in range(12, -1, -1): sh(f'input motionevent MOVE {int(W * (.92 - .035 * k))} {y}')
    sh(f'input motionevent UP {int(W * .92)} {y}'); time.sleep(1.2); check(at(id) == p0, name, 'let go where it was, it stays', at(id))
    # Quickly, one after another
    seen = [at(id)]
    for k in range(6): swipe(1, 90); time.sleep(.12)
    time.sleep(1.8); p = at(id); png(f'{name}-quick'); say(name, 'six quick swipes', seen[0], p); check(p > seen[0], name, 'quick swipes go on')
    return p
sh(f'am force-stop {PK}'); start(A); time.sleep(5); n = find(title('f:g98')); film('film-open', lambda: tap(n), secs=4, fps=12, w=220, cols=12); film('film-shut', lambda: sh('input keyevent KEYCODE_BACK'), secs=2, fps=12, w=220, cols=12)
r = ebook('f:g98', 'text')
# Page by page through chapters, none missed: the place goes up every time
if open_('f:g11'):
    last = at('f:g11'); seq = [last]; still = 0
    for k in range(34):
        swipe(1, 160); time.sleep(.75); p = at('f:g11'); seq.append(p); still += p <= last; last = p
    say('chapters crossed', seq[-1][0] - seq[0][0], seq); check(still == 0, 'every swipe turned a page', still, 'did not'); png('walk-end')
    back = [last]
    for k in range(10): swipe(-1, 160); time.sleep(.75); back.append(at('f:g11'))
    check(back == seq[::-1][:11], 'and back the same way', back)
    # Look: larger words, paper page, and the panel over the page
    s = at('f:g11'); icon('look'); [press('A+') or 1 for _ in range(3)]; time.sleep(1); press('Paper'); time.sleep(1.5); png('look-panel'); icon('look'); png('look-paper')
    check(at('f:g11')[0] == s[0], 'larger words, the same chapter', s, at('f:g11')); film('film-swipe', lambda: (swipe(1, 200), time.sleep(1.6), swipe(-1, 200)), secs=5, fps=20, w=220, cols=14)
    icon('contents'); png('contents'); icon('contents'); icon('mark'); png('marked'); time.sleep(4); check(like(Image.open('/tmp/look-paper.png').convert('RGB'), png('unmarked'), BODY) < 6, 'a bookmark leaves the page as it was')
    # Read aloud
    icon('aloud'); time.sleep(9); png('aloud'); check(bool(find('reading aloud', False)), 'reading aloud'); s = at('f:g11'); time.sleep(45); png('aloud-later'); say('read on from', s, 'to', at('f:g11')); icon('aloud')
    sh(f'input swipe {W - 3} {int(H * .7)} {W // 3} {int(H * .7)} 250'); time.sleep(1.5); check(inside(), 'a swipe from the very edge stays in the book')
    sh('input swipe %d %d %d %d 900' % (W // 3, H // 2, W // 3, H // 2)); time.sleep(1.5); png('selected')
for id, n in (('f:arabic', 'arabic'), ('f:manga', 'manga')):
    if open_(id):
        s = at(id); png(n + '-a'); swipe(-1); time.sleep(1.6); check(at(id) > s or n == 'arabic', n, 'turns the other way', s, at(id)); png(n + '-b')
        y = int(H * .7); sh(f'input motionevent DOWN {int(W * .1)} {y}'); [sh(f'input motionevent MOVE {int(W * (.1 + .04 * k))} {y}') for k in range(1, 12)]; time.sleep(.4); png(n + '-held'); sh(f'input motionevent UP {int(W * .55)} {y}'); time.sleep(1)
for id, n in (('f:pdf', 'pdf'), ('f:comic', 'comic')):
    if open_(id):
        s0 = png(n + '-a'); [(swipe(1), time.sleep(1)) for _ in range(3)]; check(at(id)[0] == 3, n, 'three swipes, page four', at(id)); swipe(-1); time.sleep(1); check(at(id)[0] == 2, n, 'one back', at(id)); png(n + '-b')
        y = int(H * .7); sh(f'input motionevent DOWN {int(W * .92)} {y}'); [sh(f'input motionevent MOVE {int(W * (.92 - .04 * k))} {y}') for k in range(1, 12)]; time.sleep(.4); png(n + '-held'); sh(f'input motionevent UP {int(W * .4)} {y}'); time.sleep(1.2)
        a = at(id); press('1.5×'); time.sleep(2); png(n + '-large'); check(at(id)[0] == a[0], n, 'larger, the same page', a, at(id)); press('Fit'); time.sleep(1.5); check(at(id)[0] == a[0], n, 'and back', at(id))
        for k in range(4): swipe(1, 150); time.sleep(1)
        check(at(id)[0] == 7, n, 'at the last page', at(id)); time.sleep(.5); swipe(1); time.sleep(2); png(n + '-end'); check(place(id).get('done') is True, n, 'past the last page it is finished', place(id)); check(bool(find('Add books')), n, 'and shut')
# Scrolled, with the switch off
sh(f'am force-stop {PK}'); sh(f"sed -i 's#</map>#<boolean name=\"turns\" value=\"false\" /></map>#' {D}/shared_prefs/shelf.xml")
if open_('f:g11'):
    s = at('f:g11'); a = png('scroll-a'); sh(f'input swipe {W // 2} {int(H * .75)} {W // 2} {int(H * .3)} 400'); time.sleep(2); b = png('scroll-b'); check(at('f:g11') != s and like(a, b, BODY) > 6, 'switch off: scrolled', s, at('f:g11')); swipe(1); time.sleep(1); check(like(b, png('scroll-c'), BODY) < 6, 'and a swipe across does nothing')
if open_('f:pdf', 3): png('scroll-pdf')
sh(f'am force-stop {PK}'); start(A); time.sleep(4); r = sh(f'monkey -p {PK} --pct-syskeys 0 --pct-appswitch 2 --pct-anyevent 0 --pct-motion 40 --throttle 120 -s 11 --ignore-security-exceptions -v 2000 2>/dev/null | tail -3', 600); say('random swipes and taps:', r.replace('\n', ' | ')[-200:]); png('random-end')
say('report', report()[-900:]); c = crashes(A); check(not c, 'nothing fell over', *c); say(sh(f'dumpsys meminfo {PK} | grep -E "TOTAL PSS|Graphics|Native Heap" | head -4'))
say('=== BAD', len(FAIL)); [say('  -', f) for f in FAIL]
