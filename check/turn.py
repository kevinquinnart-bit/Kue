# v2026.12.30
"""turn.py OUT: KueBooks' covers and page turns on a pretend phone."""
from books import *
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
    s = at('f:g11'); sign('How the page looks'); press('Paper'); time.sleep(1.5); png('look-panel'); press('Close'); time.sleep(1); png('look-paper')
    check(at('f:g11')[0] == s[0], 'another look, the same chapter', s, at('f:g11')); film('film-swipe', lambda: (swipe(1, 200), time.sleep(1.6), swipe(-1, 200)), secs=5, fps=20, w=220, cols=14)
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
