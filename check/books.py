# v2026.12.30
"""books.py: what KueBooks' trials on a pretend phone begin with: real free ebooks (books/), PDFs and a comic made here, on the shelf; and ways to open them, turn their pages and see where they are."""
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
    # A PDF with its words in it, as a printed book has them: some broken at the end of a row
    lines = [('The exam-' if k % 5 == 0 else 'ple of page %d, line %d, was plain to see.' % (i, k)) if k % 5 < 2 else 'The boats of page %d lay down on their sides in line %d.' % (i, k) for i in range(1, 7) for k in range(24)]
    objs = ['<< /Type /Catalog /Pages 2 0 R >>', '<< /Type /Pages /Count 6 /Kids [' + ' '.join(f'{4 + 2 * i} 0 R' for i in range(6)) + '] >>', '<< /Type /Font /Subtype /Type1 /BaseFont /Times-Roman >>']
    for i in range(6):
        t = 'BT /F1 17 Tf 60 740 Td 27 TL ' + ' '.join(f'({x}) Tj T*' for x in lines[i * 24:i * 24 + 24]) + ' ET'
        objs += [f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents {5 + 2 * i} 0 R >>', f'<< /Length {len(t)} >>\nstream\n{t}\nendstream']
    out = b'%PDF-1.4\n'; at_ = []
    for n, o in enumerate(objs, 1): at_.append(len(out)); out += f'{n} 0 obj\n{o}\nendobj\n'.encode()
    x = len(out); out += f'xref\n0 {len(objs) + 1}\n0000000000 65535 f \n'.encode() + b''.join(b'%010d 00000 n \n' % a for a in at_) + f'trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{x}\n%%EOF\n'.encode()
    open('books/words-pdf.pdf', 'wb').write(out)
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
    sh(f'cp /data/local/tmp/b {t}'); shelf.append(dict(id=f'f:{n}', title='Dracula - Bram Stoker - 1897' if n == 'words' else n, author='', kind=dict(azw3='mobi', cb7='cbr', cbt='cbr').get(k, k), account='', uri=f'file://{t}', size=os.path.getsize('books/' + f), added=1, named=False))
sh(f'chown -R {uid}:{uid} {D}/files; restorecon -R {D}/files; mkdir -p {D}/shared_prefs')
open('/tmp/shelf.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"books\">" + html.escape(json.dumps(shelf)) + '</string>\n<string name="marks:f:g11">' + html.escape(json.dumps([dict(part=5, frac=.5, name='An old bookmark', at=1)])) + '</string>\n</map>\n')
run(['adb', 'push', '/tmp/shelf.xml', '/data/local/tmp/s']); sh(f'cp /data/local/tmp/s {D}/shared_prefs/shelf.xml; chown -R {uid}:{uid} {D}/shared_prefs; restorecon -R {D}/shared_prefs; chmod 660 {D}/shared_prefs/shelf.xml')
sh('logcat -c'); start(A); time.sleep(14); png('01-shelf')
got = sh(f'ls {D}/files/covers').split(); check(len(got) >= len([b for b in shelf if b['kind'] in ('epub', 'pdf', 'cbz')]), 'covers without opening', len(got), 'of', len(shelf), got)
sh(f'input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 300'); time.sleep(2); png('02-shelf-down')
def sign(label):
    """A sign in the bars, which a touch in the middle of the page brings."""
    for k in range(3):
        n = find(label)
        if n: tap(n); time.sleep(1.2); return True
        sh(f'input tap {W // 2} {int(H * .14)}'); time.sleep(1.1)
    return press(label)
def inside(): return P(A) in sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"') and not find('Add books')
def title(id): return next((b['title'] for b in pref('books') or [] if b['id'] == id), id)
def open_(id, wait=5):
    sh(f'am force-stop {PK}'); start(A); time.sleep(4); t = title(id)
    for k in range(12):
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
