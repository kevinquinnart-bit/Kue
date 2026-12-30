# v2026.12.30
"""library.py OUT: every kind of book KueBooks opens, made here or free, and what the shelf does: covers in a grid, sorting, collections, reading time and a goal, and free books fetched. Parts: kinds shelf free picture."""
import os, sys, subprocess, zipfile, base64, io
from PIL import Image, ImageDraw
PARTS = (os.environ.get('PARTS') or 'kinds+shelf+free+picture').split('+')
os.makedirs('books', exist_ok=True)
def write(n, b): open('books/' + n, 'wb').write(b if isinstance(b, bytes) else b.encode())
if 'kinds' in PARTS:
    for n in ('g98', 'g11', 'arabic', 'manga'): os.path.exists(f'books/{n}.epub') and os.remove(f'books/{n}.epub')
    for n, u in (('kindle-new.azw3', '1342.kf8.images'), ('kindle-old.mobi', '11.kindle.images')): subprocess.run(['curl', '-sfL', '--retry', '4', '-o', 'books/' + n, 'https://www.gutenberg.org/ebooks/' + u])
    im = Image.new('RGB', (400, 600), 'darkgreen'); ImageDraw.Draw(im).text((60, 200), 'A cover', fill='white', font_size=60); b = io.BytesIO(); im.save(b, 'jpeg'); jpg = b.getvalue()
    para = '<p>The boats lay down on their <emphasis>sides</emphasis> &amp; nobody came.<a l:href="#n1" type="note">1</a></p>' * 12
    write('russian.fb2', f'<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns:l="http://www.w3.org/1999/xlink"><description><title-info><author><first-name>Anton</first-name><last-name>Chekhov</last-name></author><book-title>The Steppe</book-title><coverpage><image l:href="#c.jpg"/></coverpage></title-info></description><body><section><title><p>One</p></title>{para}</section><section><title><p>Two</p></title>{para}</section></body><body name="notes"><section id="n1"><p>A note at the end.</p></section></body><binary id="c.jpg" content-type="image/jpeg">{base64.b64encode(jpg).decode()}</binary></FictionBook>')
    w = 'xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"'
    P = lambda s, st='': f'<w:p><w:pPr>{f"<w:pStyle w:val={chr(34)}{st}{chr(34)}/>" if st else ""}</w:pPr><w:r><w:t>{s}</w:t></w:r></w:p>'
    z = zipfile.ZipFile('books/word.docx', 'w'); z.writestr('word/document.xml', f'<w:document {w}><w:body>' + P('A report', 'T') + P('First part', 'H1') + P('The boats lay down on their sides. ' * 9) * 8 + '<w:p><w:r><w:drawing><a:blip r:embed="r1"/></w:drawing></w:r></w:p>' + P('Second part', 'H1') + P('Nobody came. ' * 9) * 8 + '<w:tbl><w:tr><w:tc>' + P('one') + '</w:tc><w:tc>' + P('two') + '</w:tc></w:tr></w:tbl></w:body></w:document>')
    z.writestr('word/styles.xml', f'<w:styles {w}><w:style w:styleId="H1"><w:name w:val="heading 1"/></w:style><w:style w:styleId="T"><w:name w:val="Title"/></w:style></w:styles>'); z.writestr('word/_rels/document.xml.rels', '<Relationships><Relationship Id="r1" Target="media/i.jpg"/></Relationships>'); z.writestr('word/media/i.jpg', jpg); z.writestr('docProps/core.xml', '<c><dc:title>The report</dc:title><dc:creator>Maeve</dc:creator></c>'); z.close()
    write('page.html', '<html><head><title>A web page</title><script>document.body.innerHTML="script ran"</script></head><body><h1>Saved from the web</h1>' + '<p>The boats lay down on their sides.</p>' * 40 + '</body></html>')
    write('chapters.txt', '\r\n\r\n'.join(f'Chapter {i}\r\n\r\n' + '\r\n\r\n'.join(['The boats lay down on their sides. ' * 8] * 6) for i in range(1, 5)))
    os.makedirs('/tmp/c', exist_ok=True)
    for i in range(1, 6):
        p = Image.new('RGB', (900, 1300), ['navy', 'maroon', 'darkgreen', 'purple', 'black'][i - 1]); ImageDraw.Draw(p).text((300, 500), f'{i}', fill='white', font_size=300); p.save(f'/tmp/c/page {i}.jpg')
    C = os.getcwd() + '/books/'
    print('rar', subprocess.run(['rar', 'a', '-ep', '-idq', '-ma5', C + 'comic-rar5.cbr'] + [f'page {i}.jpg' for i in range(1, 6)], cwd='/tmp/c').returncode, '7z', subprocess.run(['7z', 'a', '-bd', '-t7z', C + 'comic-7z.cb7'] + [f'page {i}.jpg' for i in range(1, 6)], cwd='/tmp/c', stdout=subprocess.DEVNULL).returncode, 'tar', subprocess.run('tar cf "$0" *.jpg', shell=True, cwd='/tmp/c').returncode if 0 else subprocess.run(['tar', 'cf', C + 'comic-tar.cbt'] + [f'page {i}.jpg' for i in range(1, 6)], cwd='/tmp/c').returncode)
from books import *
def on_screen(): return [n['text'] for n in nodes() if n['text'] and len(n['text']) < 120]
def close(): press('Close', wait=4) or sh('input keyevent KEYCODE_BACK'); time.sleep(.8)
def up(n=1): [(sh(f'input swipe {W // 2} {H * 3 // 4} {W // 2} {H // 4} 300'), time.sleep(1.2)) for _ in range(n)]
def top(): [(sh(f'input swipe {W // 2} {H // 4} {W // 2} {H * 4 // 5} 200'), time.sleep(.8)) for _ in range(4)]
def home(): sh(f'am force-stop {PK}'); start(A); time.sleep(5)
say('parts', PARTS, sorted(os.listdir('books')))
if 'kinds' in PARTS:
    for id, name, words, contents in (('f:kindle-new', 'azw3', None, 'Chapter I.'), ('f:kindle-old', 'mobi', None, 'CHAPTER I'), ('f:russian', 'fb2', 'boats', 'Two'), ('f:word', 'docx', 'boats', 'Second part'), ('f:page', 'html', 'boats', None), ('f:chapters', 'txt', 'boats', 'Chapter 3')):
        if not open_(id, 7): check(False, name, 'on the shelf'); continue
        p = place(id); t = on_screen(); png(f'10-{name}'); check(p.get('parts', 0) > 0 and not find('Go back'), name, 'opened in', p.get('parts'), 'parts', t[:5]); check(not any("isn't a book" in x for x in t), name, 'is read')
        [swipe(1) or time.sleep(1.4) for _ in range(1 if name == 'html' else 3)]; png(f'11-{name}-on'); check(at(id) > (0, 0.0) or name == 'x', name, 'its pages turn', at(id))
        if contents:
            sign('Contents, highlights and bookmarks'); png(f'12-{name}-contents'); before = at(id); n_ = [q for q in nodes() if q['text'].startswith(contents) and q['b'][1] > H * .22]; ok = bool(n_); tap(n_[-1]) if n_ else None; time.sleep(2.5); check(ok and at(id) != before, name, 'its contents lead there', before, at(id)); png(f'13-{name}-there')
        if words: sign('Find in this book'); time.sleep(1); sh(f'input text "{words}"'); time.sleep(4); t = on_screen(); check(any(re.match(r'\d+ (places|so far)|1 place', x) for x in t), name, 'words are found', [x for x in t if 'place' in x or 'far' in x][:2]); png(f'14-{name}-find'); sh('input keyevent KEYCODE_BACK'); time.sleep(1); close()
        b = next((b for b in pref('books') if b['id'] == id), {}); say(name, 'named', b.get('title'), 'by', b.get('author'), 'cover', sh(f'ls -l {D}/files/covers | grep -i {id[2:]}').strip()[-60:])
    for id, name in (('f:comic-rar5', 'cbr'), ('f:comic-7z', 'cb7'), ('f:comic-tar', 'cbt')):
        if not open_(id, 6): check(False, name, 'on the shelf'); continue
        png(f'20-{name}'); check(place(id).get('parts') == 5, name, 'opened, five pages', place(id)); swipe(1); time.sleep(1.4); swipe(1); time.sleep(1.4); check(at(id)[0] == 2, name, 'turns', at(id)); png(f'21-{name}-on')
    home(); png('22-shelf'); up(); png('23-shelf-down')
if 'shelf' in PARTS:
    # Some reading first, for the time and the places
    today = int(time.time() // 86400); sh(f'am force-stop {PK}')
    open('/tmp/pace.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>" + ''.join(f'<long name="day:{today - i}" value="{m * 60000}" />' for i, m in enumerate((12, 25, 8, 31, 0, 14, 5))) + '</map>')
    run(['adb', 'push', '/tmp/pace.xml', '/data/local/tmp/p']); sh(f'cp /data/local/tmp/p {D}/shared_prefs/pace.xml; chown {uid}:{uid} {D}/shared_prefs/pace.xml; restorecon {D}/shared_prefs/pace.xml; chmod 660 {D}/shared_prefs/pace.xml'); start(A); time.sleep(6)
    t = on_screen(); png('30-shelf'); check(any('12 min today · 4 days in a row' == x for x in t), 'the time read and the days in a row', [x for x in t if 'min' in x])
    press('12 min today', False); time.sleep(1); png('31-week'); press('20 min'); time.sleep(1); check(any(x.startswith('12 of 20 min today') for x in on_screen()), 'a goal', [x for x in on_screen() if 'min today' in x]); png('32-goal'); press('12 of 20', False); time.sleep(1)
    press('By last read'); time.sleep(.8); png('33-sorts'); press('Title'); time.sleep(1.2); check(bool(find('By title')), 'sorted by title'); names = [n for n in nodes() if n['text'] in [b['title'] for b in pref('books')]]; say('order', [n['text'] for n in names]); png('34-by-title')
    press('Show covers'); time.sleep(2); png('35-covers'); check(bool(find('Show a list')), 'covers side by side'); up(); png('36-covers-down'); top()
    n = find('g11') or find("Alice's Adventures in Wonderland"); a = n['b']; x, y = (a[0] + a[2]) // 2, a[1] - 120; sh(f'input swipe {x} {y} {x} {y} 1300'); time.sleep(1.5); t = on_screen(); png('37-more'); check('Collections' in t and 'Remove' in t, 'a cover held brings what can be done with it', t[-12:])
    press('Collections'); time.sleep(1); m = next((q for q in nodes() if q['text'] == 'New collection'), None); tap(m) if m else say('NO BOX', on_screen()); time.sleep(1); sh('input text "Holiday"'); time.sleep(1); png('38-naming'); press('Add'); time.sleep(1.2); c = pref('collections'); check(c and list(c) == ['Holiday'] and len(c['Holiday']) == 1, 'a collection is made', c); sh('input keyevent KEYCODE_BACK'); time.sleep(1); png('39-made')
    top(); press('Holiday'); time.sleep(1.2); png('40-collection'); shown = [b['title'] for b in pref('books') if find(b['title'])]; say('in it', shown); press('Remove the collection Holiday'); time.sleep(1); check(pref('collections') == {}, 'and taken away', pref('collections'))
    press('Show a list'); time.sleep(1); home(); check(bool(find('By title')) and bool(find('Show covers')), 'kept for next time')
    n = find('g11') or find("Alice's Adventures in Wonderland"); tap(n) if n else None; time.sleep(5); png('41-opened'); check(inside(), 'a book opens from the sorted shelf'); sh('input keyevent KEYCODE_BACK'); time.sleep(2)
if 'free' in PARTS:
    home(); press('Add books'); time.sleep(2); png('50-add'); (find('Find free books') or up()); press('Find free books'); time.sleep(7); png('51-free'); t = on_screen(); check(t.count('Get') > 3, 'the most read are listed', t[:14])
    first = next((x for x in nodes() if x['text'] == 'Get'), None)
    if first: tap(first); time.sleep(1); png('52-coming'); time.sleep(9); png('53-got'); b = [b for b in pref('books') if b['id'].startswith('f:pg')]; check(len(b) == 1 and b[0]['size'] > 20000, 'fetched and on the shelf', b); press('Read'); time.sleep(7); png('54-reading'); check(inside() and place(b[0]['id']).get('parts', 0) > 1 if b else False, 'and read', place(b[0]['id']) if b else ''); sh('input keyevent KEYCODE_BACK'); time.sleep(2)
    press('Add books'); time.sleep(2); (find('Find free books') or up()); press('Find free books'); time.sleep(5); tap(find('Title or author')) if find('Title or author') else say('NO BOX'); time.sleep(1); sh('input text "treasure%sisland"'); time.sleep(7); t = on_screen(); png('55-search'); check(any('Treasure Island' in x for x in t), 'found by name', t[:10]); sh('input keyevent KEYCODE_BACK'); time.sleep(1); up(6); time.sleep(4); up(3); time.sleep(3); t = on_screen(); png('56-down'); check(t.count('Get') > 3 and not any('reached' in x for x in t), 'the list goes on past its first page', t[-8:]); sh('input keyevent KEYCODE_BACK'); time.sleep(2); press('Add books') if find('Add books') else None; time.sleep(2); press('Find free books'); time.sleep(5)
    sh('cmd connectivity airplane-mode enable'); time.sleep(3); n = find('Title or author'); tap(n) if n else say('NO BOX'); sh('input text "x"'); time.sleep(6); t = on_screen(); png('57-offline'); check('Try again' in t, 'with no internet it says so', t[:8]); sh('cmd connectivity airplane-mode disable'); time.sleep(8); press('Try again'); time.sleep(6); png('58-again')
if 'picture' in PARTS and open_('f:g11', 6):
    sign('Contents, highlights and bookmarks'); n = next((q for q in nodes() if q['b'][1] > H * .22 and q['text'].startswith('Alice')), None); tap(n) if n else say('NOT THERE', on_screen()); time.sleep(2.5); png('60-cover-page'); sh(f'input tap {W // 2} {int(H * .75)}'); time.sleep(1.5); find('How the page looks') and (sh(f'input tap {W // 2} {int(H * .75)}'), time.sleep(1.5)); png('60-cover-bare'); swipe(-1); time.sleep(2); png('60-cover-back'); sh(f'input motionevent DOWN {W // 2} {int(H * .3)}'); time.sleep(1.2); sh(f'input motionevent UP {W // 2} {int(H * .3)}'); time.sleep(2); png('61-picture'); check(bool(find('Picture')), 'a picture held is shown large', on_screen()[:6]); say('before', sh('logcat -d -s KueTry | tail -30'), sh('dumpsys window | grep -i -E "mCurrentFocus|drag|mFocusedApp" | head -8')); sh('logcat -c'); sh('input keyevent KEYCODE_BACK'); time.sleep(1); say('after', sh('logcat -d | grep -E "KueTry|Back|back|Drag|drag" | tail -40')); png('62-put-away'); check(not find('Picture') and inside(), 'and put away', on_screen()[:6])
    swipe(1); time.sleep(2); sh(f'input motionevent DOWN {W // 2} {int(H * .5)}'); time.sleep(1.4); sh(f'input motionevent UP {W // 2} {int(H * .5)}'); time.sleep(1.6); check('Meaning' in on_screen(), 'words can still be picked out after it', on_screen()[:8]); png('63-picked')
home(); r = sh(f'monkey -p {PK} --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --pct-motion 25 --pct-touch 75 --throttle 150 -s 5 --ignore-security-exceptions -v 900 2>/dev/null | tail -2', 600); say('random touches', r.replace('\n', ' | ')[-120:]); png('90-random')
say('report', report()[-1200:]); c = crashes(A); check(not c, 'nothing fell over', *c)
say('=== BAD', len(FAIL)); [say('  -', f) for f in FAIL]
