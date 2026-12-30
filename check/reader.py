# v2026.12.30
"""reader.py OUT: all that KueBooks' reader does with words, used as a finger would: picking out, highlights, notes, bookmarks, finding, the page's look, reading aloud with voices and speeds, the same in a PDF with words and in a scan, and random touches at the end."""
from books import *
from PIL import ImageChops
MID = (W // 2, H // 2); PARTS = os.environ.get('PARTS', '').split('+') if os.environ.get('PARTS') else ['words', 'look', 'aloud', 'pdf', 'scan', 'rest']
say('parts', PARTS)
def lights(id):
    x = sh(f'cat {D}/shared_prefs/lights.xml'); m = re.search(r'<string name="%s">(.*?)</string>' % re.escape(id), x, re.S); return json.loads(html.unescape(m.group(1))) if m else []
def marks(id): return pref('marks:' + id) or []
def touch(x, y, wait=1.2): sh(f'input tap {int(x)} {int(y)}'); time.sleep(wait)
def hold(x, y, wait=1.6): sh(f'input motionevent DOWN {int(x)} {int(y)}'); time.sleep(1.4); sh(f'input motionevent UP {int(x)} {int(y)}'); time.sleep(wait)
def twice(x, y):
    """Two quick taps: two commands one after the other are too slow to be taken for them."""
    sh(f"printf 'type= raw events\\ncount= 3\\nspeed= 1.0\\nstart data >>\\nTap({x},{y},30)\\nUserWait(90)\\nTap({x},{y},30)\\n' > /data/local/tmp/twice.txt; monkey -p {PK} -f /data/local/tmp/twice.txt 1")
def bars(): return bool(find('How the page looks'))
def guard(what, act):
    """One step of the trial; when it can't be done the rest still is."""
    try: act()
    except Exception as e: check(False, what, 'could not be tried:', repr(e)[:300])
def shut():
    """Bars away, for a page with nothing over it."""
    if bars(): touch(*MID)
def on_screen(): return [n['text'] for n in nodes() if n['text'] and len(n['text']) < 90]
def slide(label, part):
    n = next((x for x in nodes() if x['text'].startswith(label + ',')), None)
    if not n: say('NO SLIDE', label, on_screen()); return
    a, _, b, _ = n['b']; sh(f'input tap {int(a + 27 + (b - a - 54) * part)} {(n["b"][1] + n["b"][3]) // 2}'); time.sleep(1)
def where_differs(a, b, box=None):
    d = ImageChops.difference(a, b).convert('L').point(lambda v: 255 if v > 24 else 0); d = d.crop(box) if box else d; return d.getbbox()
def many(im, test, box): return sum(1 for p in im.crop(box).resize((270, 500), Image.NEAREST).getdata() if test(p))
def close():
    """Whatever is open over the page."""
    press('Close', wait=4) or sh('input keyevent KEYCODE_BACK'); time.sleep(.8)
def notice(): return sh(f'dumpsys notification --noredact | grep -A60 "pkg={PK}" | grep -E "android.title=|android.text=|actions=|category=" | head -8')
def session(): return sh('dumpsys media_session | grep -A14 "%s" | grep -E "state=|metadata" | head -4' % PK)
PAGE = (0, int(H * .1), W, int(H * .86))

# The words of an ebook
A11 = 'f:g11'
if 'words' in PARTS and open_(A11, 7):
    # Old bookmark, contents
    sign('Contents, highlights and bookmarks'); png('10-contents'); t = on_screen(); say('contents', t[:14]); press('Bookmarks 1', wait=4); time.sleep(.6); png('11-bookmarks'); press('An old bookmark'); time.sleep(2.5); check(at(A11)[0] == 5, 'an old bookmark still leads to its page', at(A11)); png('12-old-mark')
    check(bool(find('Back to where I was')) or (touch(*MID) or bool(find('Back to where I was'))), 'a way back is there'); press('Back to where I was'); time.sleep(2); say('back at', at(A11)); shut(); time.sleep(.6)
    sign('Contents, highlights and bookmarks'); press('CHAPTER II.', False, 4) or press('Chapter II', False, 3); time.sleep(2.5); shut(); a = png('13-page'); p0 = at(A11)
    # Edges and middle
    touch(W * .93, H * .55, 1.6); p1 = at(A11); check(p1 > p0, 'a tap at the right edge goes on', p0, p1); touch(W * .07, H * .55, 1.6); check(at(A11) == p0, 'and at the left edge goes back', at(A11)); touch(*MID); check(bars(), 'a tap in the middle brings the bars'); png('14-bars'); touch(*MID); check(not bars(), 'and puts them away')
    # Picking out and highlighting
    hold(W * .4, H * .5); png('15-picked'); t = on_screen(); check('Read from here' in t and 'Meaning' in t, 'holding a word brings what can be done with it', t[:16])
    press('Highlight, Green'); time.sleep(1.2); L = lights(A11); check(len(L) == 1 and L[0]['colour'] == 'green' and len(L[0]['text']) > 1, 'highlighted in green', L); b = png('16-green'); box = where_differs(a, b, PAGE); say('lit at', box)
    if box:
        x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2 + PAGE[1]; touch(x, y); t = on_screen(); check('Remove' in t, 'a tap on it opens it again', t[:14]); press('Note'); time.sleep(1.5); [sh(f'input text "{x}"') for x in ('Look%s', 'at%s', 'this%s', 'again')]; time.sleep(1.5); png('17-note'); press('Save note'); time.sleep(1.2); L = lights(A11); check(len(L) == 1 and L[0].get('note') == 'Look at this again', 'its note is kept', L); shut(); png('18-noted')
        touch(x, y); png('19-touched'); check('Look at this again' in on_screen(), 'and shown when it is touched'); press('Highlight, Pink'); time.sleep(1); check([l['colour'] for l in lights(A11)] == ['pink'], 'another colour')
    # Two ends dragged
    hold(W * .3, H * .62); n = png('20-hold'); t0 = next((x for x in on_screen()), ''); sh('dumpsys SurfaceFlinger --list | grep -i -E "popup|handle" | head -4')
    press('Highlight, Underline', wait=3) or say(on_screen()); time.sleep(1); check(any(l['colour'] == 'line' or l['colour'] == 'under' for l in lights(A11)) or len(lights(A11)) == 2, 'underlined', [l['colour'] for l in lights(A11)]); png('21-under')
    hold(W * .5, H * .4); press('Meaning'); time.sleep(6); png('22-meaning'); say('meaning', on_screen()[:8]); sh('input keyevent KEYCODE_BACK'); time.sleep(1); t = on_screen(); png('22-back'); check(inside() and 'Verb' not in t, 'back closes a panel, not the book', t[:6]); say('the word still picked out', 'Highlight, Green' in t); ('Highlight, Green' in t) and (sh('input keyevent KEYCODE_BACK'), time.sleep(1)); check(inside(), 'and then lets go of the word')
    # A bookmark on and off
    sign('Bookmark this page'); time.sleep(.6); shut(); time.sleep(.6); png('23-marked'); check(len(marks(A11)) == 2, 'bookmarked', marks(A11)[-1:]); sign('Remove the bookmark'); check(len(marks(A11)) == 1, 'and not'); sign('Bookmark this page'); shut()
    sign('Contents, highlights and bookmarks'); press('Highlights', False, 4); time.sleep(.6); png('24-highlights'); press('Bookmarks 2'); time.sleep(.6); png('25-bookmarks'); close(); time.sleep(1); shut()
    # Finding
    sign('Find in this book'); time.sleep(1); sh('input text "white%srabbit"'); time.sleep(5); t = on_screen(); png('26-find'); check(any(re.match(r'\d+ places', x) for x in t), 'found', [x for x in t if 'place' in x or 'book' in x]); hits = [n for n in nodes() if 'Rabbit' in n['text'] or 'RABBIT' in n['text']]
    if len(hits) > 3: tap(hits[3]); time.sleep(3); im = png('27-found'); check(many(im, lambda p: p[0] > 110 and p[0] - p[2] > 60, PAGE) > 5, 'and lit on its page', at(A11))
    c = crashes(A); check(not c, 'nothing fell over', *c)
# Its look, all of it, and the place holds
if 'look' in PARTS and open_(A11, 7):
    sign('Contents, highlights and bookmarks'); press('CHAPTER II.', False, 4); time.sleep(2.5); shut(); touch(W * .93, H * .55, 1.6); touch(W * .93, H * .55, 1.6); png('27-look-before'); p = at(A11); sign('How the page looks'); png('28-look'); slide('Size', .8); time.sleep(1); png('29-large'); press('Sepia'); press('Dyslexia'); time.sleep(1.5); png('30-dyslexia'); press('Literata'); time.sleep(1); press('Wide', wait=3); n = find('Straight edges'); sh(f'input swipe {W // 2} {int(H * .85)} {W // 2} {int(H * .55)} 300'); time.sleep(1); [press(x) for x in ('Straight edges', 'Bold starts', 'Reading ruler')]; time.sleep(1.5); png('31-more'); close(); time.sleep(1.2); png('32-sepia'); check(at(A11)[0] == p[0], 'the chapter holds', p, at(A11)); say('looks', html.unescape(sh(f'cat {D}/shared_prefs/reader.xml'))[:500])
    sign('How the page looks'); slide('Size', .15); press('Night'); press('Book'); sh(f'input swipe {W // 2} {int(H * .85)} {W // 2} {int(H * .55)} 300'); time.sleep(1); [press(x) for x in ('Straight edges', 'Bold starts', 'Reading ruler')]; close(); time.sleep(1); shut(); png('33-night')
    # A line along the whole book, and back
    p = at(A11); touch(*MID); slide('Place in the book', .8); time.sleep(3); png('34-far'); check(at(A11)[0] > p[0], 'along the book by the line', p, at(A11)); press('Back to where I was'); time.sleep(3); check(at(A11)[0] == p[0], 'and back', at(A11)); shut()

# Reading aloud
if 'aloud' in PARTS and open_(A11, 7):
    sign('Contents, highlights and bookmarks'); press('CHAPTER III.', False, 4); time.sleep(2.5); shut(); quiet = png('40-quiet'); p = at(A11)
    sign('Read aloud'); time.sleep(6); shots = []
    for k in range(4): shots.append(png(f'41-aloud-{k}')); time.sleep(.3)
    t = on_screen(); check('Pause' in t, 'reading aloud', t[:14]); boxes = [where_differs(a, b, PAGE) for a, b in zip(shots, shots[1:])]; check(any(boxes), 'the lit word moves', boxes); amber = [many(s, lambda p: p[0] > 90 and p[0] - p[2] > 50, PAGE) for s in shots]; check(max(amber) > 3, 'a word is lit', amber)
    say('notice', notice()); say('session', session()); check('Pause' in t and 'state=' in session(), 'the lock screen has it')
    sh('cmd media_session dispatch pause'); time.sleep(1.5); check('Read on' in on_screen(), 'the headphones button pauses it'); sh('cmd media_session dispatch play'); time.sleep(1.5); check('Pause' in on_screen(), 'and goes on')
    press('Choose a voice'); time.sleep(2.5); png('42-voices'); t = on_screen(); vs = [x for x in t if re.match(r'(British|American|Australian|Indian|English|Irish|South|Nigerian)', x)]; check(len(vs) > 1, 'voices to choose from', vs)
    if vs: press(vs[-1]); time.sleep(3); say('voice', re.findall(r'voiceName">([^<]*)', sh(f'cat {D}/shared_prefs/reader.xml')))
    slide('Speed', 1); time.sleep(1); check('name="voice" value="3.5"' in sh(f'cat {D}/shared_prefs/reader.xml'), 'speed at its most', re.findall(r'name="voice" value="([^"]*)', sh(f'cat {D}/shared_prefs/reader.xml'))); png('43-fast'); close(); s = at(A11); time.sleep(20); e = at(A11); check(e > s, 'the pages turn as it reads', s, e); png('44-later')
    # On with the screen off, into the next chapter
    sh('input keyevent KEYCODE_SLEEP'); time.sleep(90); sh('input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard'); time.sleep(3); f = at(A11); png('45-woken'); check(f > e, 'it read on with the screen off', e, f); sh('input keyevent KEYCODE_HOME'); time.sleep(40); g = at(A11); png('46-home'); start(A); time.sleep(3); check(g >= f, 'and in another app', f, g); png('47-back'); check('Pause' in on_screen(), 'still reading')
    k = 0
    while at(A11)[0] <= 3 + (p[0] - 3) and k < 20 and at(A11)[0] == p[0]: time.sleep(10); k += 1
    check(at(A11)[0] > p[0], 'on into the next chapter', p, at(A11)); time.sleep(3); png('48-next-chapter')
    press('Choose a voice'); time.sleep(1.5); slide('Speed', .17); press('This chapter'); time.sleep(.5); png('49-sleep'); close(); press('Stop reading aloud'); time.sleep(1.5); check('Pause' not in on_screen(), 'stopped'); check(not re.search('state=PLAYING|state=3', session()), 'and nothing left on the lock screen', session()); check('isForeground=true' not in sh(f'dumpsys activity services {PK}'), 'no service left running')
    hold(W * .4, H * .5); press('Hear it'); time.sleep(2); press('Read from here'); time.sleep(4); png('50-from-here'); check('Pause' in on_screen(), 'read from a word'); press('Stop reading aloud')

# The words of a PDF, and of a scan
for id, n, word in (('f:words-pdf', 'pdf', 'boats'), ('f:pdf', 'scan', 'boats')):
    if n not in PARTS or not open_(id, 5): continue
    for k in range(3 if n == 'scan' else 1):
        shut(); a = png(f'60-{n}'); hold(W * .5, H * .5, 4 if n == 'pdf' else 12); t = on_screen()
        if 'Meaning' in t: break
        say(n, 'nothing picked out', t[:8]); time.sleep(25)
    png(f'61-{n}-picked'); check('Meaning' in t, n, 'holding a word picks it out', t[:12])
    if 'Meaning' not in t: say(report()[-600:]); continue
    h = find('End of the words')
    if h:
        x, y = (h['b'][0] + h['b'][2]) // 2, (h['b'][1] + h['b'][3]) // 2; sh(f'input swipe {x} {y} {int(W * .8)} {y + 130} 900'); time.sleep(1); png(f'62-{n}-dragged')
    press('Highlight, Yellow'); time.sleep(1.5); L = lights(id); check(len(L) == 1 and len(L[0]['text']) > 1 and L[0]['boxes'], n, 'highlighted', L); png(f'63-{n}-lit')
    if L:
        r = L[0]['boxes'][0]; b = where_differs(a, Image.open(f'/tmp/63-{n}-lit.png').convert('RGB'), PAGE)
        if b: touch(b[0] + 40, b[3] + PAGE[1] - 14); check('Remove' in on_screen(), n, 'a tap opens the highlight', on_screen()[:8]); press('Remove'); time.sleep(1); check(not lights(id), n, 'and it is taken off')
    sign('Find in this book'); time.sleep(1); sh(f'input text "{word}"'); time.sleep(8 if n == 'pdf' else 25); png(f'64-{n}-find'); t = on_screen(); check(any(re.match(r'\d+ (places|so far)', x) for x in t), n, 'words are found', [x for x in t if 'place' in x or 'book' in x or 'far' in x]); hits = [x for x in nodes() if word in x['text'] and x['b'][1] > H * .3]
    tap(hits[-1]); time.sleep(3); png(f'65-{n}-found'); check(not find('Find in this book') or bars(), n, 'a place found is gone to', at(id))
    if n == 'pdf': sign('Find in this book'); time.sleep(1); sh('input text "example"'); time.sleep(6); t = on_screen(); check('30 places' in t, n, 'a word broken at the end of a row is one word', t[:6]); png('65-pdf-broken'); sh('input keyevent KEYCODE_BACK'); time.sleep(1); close()
    shut(); sign('Read aloud'); time.sleep(7); png(f'66-{n}-aloud'); check('Pause' in on_screen(), n, 'read aloud', on_screen()[:8]); s = at(id); press('Choose a voice'); time.sleep(1.5); slide('Speed', 1); close(); time.sleep(45); check(at(id) > s, n, 'the page turns as it is read', s, at(id)); png(f'67-{n}-later'); press('Choose a voice'); time.sleep(1); slide('Speed', .17); close(); press('Stop reading aloud'); time.sleep(1)
    sign('How the page looks'); press('Sepia'); time.sleep(2); png(f'68-{n}-sepia'); press('White'); close(); time.sleep(1); shut()
    s = at(id); twice(W // 2, H // 2); time.sleep(2); png(f'69-{n}-near'); swipe(1); time.sleep(1); png(f'70-{n}-moved'); check(at(id) == s, n, 'brought near, a swipe moves the page about and turns nothing', s, at(id)); sh('input keyevent KEYCODE_BACK'); time.sleep(1); check(inside(), n, 'back makes it whole again'); swipe(1); time.sleep(1.2); check(at(id) != s or s[0] == 5, n, 'and swipes turn it', at(id))
    if n == 'pdf':
        sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(4); png('71-side'); hold(H * .45, W * .5, 3); png('72-side-picked'); check('Meaning' in on_screen(), 'on its side words are picked out too', on_screen()[:8]); close(); sh('settings put system user_rotation 0'); time.sleep(3)
if 'rest' in PARTS and open_('f:arabic', 6): shut(); [(touch(W * .07, H * .55, 1.6), png(f'79-arabic-{k}')) for k in range(3)]; time.sleep(6); png('80-arabic'); say('web view', sh('dumpsys webviewupdate | grep -m1 -i "current webview package"'), at('f:arabic')); hold(W * .5, H * .4); png('81-arabic-picked'); check('Meaning' in on_screen(), 'arabic words are picked out'); press('Highlight, Blue'); time.sleep(1); png('82-arabic-lit'); check(len(lights('f:arabic')) == 1, 'and highlighted', lights('f:arabic')); sign('Read aloud'); time.sleep(5); png('83-arabic-aloud'); press('Stop reading aloud')
if 'rest' in PARTS and open_('f:manga', 6): shut(); png('84-manga'); touch(W * .07, H * .5, 2); check(at('f:manga') > (0, 0), 'manga: a tap on the left goes on', at('f:manga')); sign('How the page looks'); png('85-manga-look'); close()
# Shut in the middle of reading, then opened
if 'rest' in PARTS and open_(A11, 5): sign('Read aloud'); time.sleep(4); sh('input keyevent KEYCODE_BACK'); time.sleep(2); check(bool(find('Add books')), 'back leaves the book'); check('isForeground=true' not in sh(f'dumpsys activity services {PK}'), 'and the voice stops')
sh(f'am force-stop {PK}'); start(A); time.sleep(4)
for seed in (3, 8) if 'rest' in PARTS else ():
    open_(A11 if seed == 3 else 'f:words-pdf', 4); r = sh(f'monkey -p {PK} --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --pct-motion 25 --pct-touch 75 --throttle 150 -s {seed} --ignore-security-exceptions -v 1500 2>/dev/null | tail -2', 600); say('random touches', seed, r.replace('\n', ' | ')[-160:]); png(f'90-random-{seed}'); sh('input keyevent KEYCODE_HOME'); time.sleep(1)
say('report', report()[-1200:]); c = crashes(A); check(not c, 'nothing fell over', *c); say(sh(f'dumpsys meminfo {PK} | grep -E "TOTAL PSS|Graphics|Native Heap" | head -4')); say('page errors', sh('logcat -d | grep -i -E "chromium.*(Uncaught|Error)" | tail -8')); say('words by sight', sh('logcat -d | grep -i -E "mlkit|OptionalModule|TextRecogn" | tail -6'))
say('=== BAD', len(FAIL)); [say('  -', f) for f in FAIL]
