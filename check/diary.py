"""The pretend phone: the notice and the status bar's sign, every way of opening the cover, and the name put on it."""
from look import *
A = 'kuediary'; PK = P(A)
ready()
size = [int(v) for v in re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]]; W, H = size; say('screen', W, H, sh('wm density'))
sh('cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural'); time.sleep(3); say('gestures', sh('settings get secure navigation_mode'))
say(run('adb install -r -g apk/new/kuediary.apk', 300))
sh(f'pm grant {PK} android.permission.POST_NOTIFICATIONS')
start(A); time.sleep(6); shot('1-cover', 720); sh('input keyevent HOME'); time.sleep(2)
# Put on again over itself: KueDiary says it is on, with a notice.
say(run('adb install -r -g apk/new/kuediary.apk', 300)); time.sleep(12)
for night in ('yes', 'no'):
    sh(f'cmd uimode night {night}'); time.sleep(4)
    shot(f'2-bar-{night}', 1080)
    sh('cmd statusbar expand-notifications'); time.sleep(3); shot(f'2-notice-{night}', 1080)
    sh('cmd statusbar collapse'); time.sleep(2)
sh('cmd uimode night yes')
say('small icon', [l.strip() for l in sh(f'dumpsys notification --noredact | grep -A3 "pkg={PK}" | grep -i icon').splitlines()][:3])
here = lambda: PK in sh('dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -1')
shut = lambda: find('Your diary, closed') is not None
def way(name, x0, y0, x1, y1, ms=220, want=True):
    start(A); time.sleep(2.5)
    if not shut(): say('  (the cover was not showing)', [n['text'] for n in nodes()][:8]); return
    sh(f'input swipe {x0} {y0} {x1} {y1} {ms}' if ms else f'input tap {x0} {y0}'); time.sleep(3)
    ok = here() and not shut(); say(('OPENS   ' if ok else 'NO      ') + name, '' if ok == want else '  <<<<<<', '' if here() else '(left the app)')
cx, cy = W // 2, H // 2; d = W // 3; lace = int(H * .66)
for n, dx, dy in (('up', 0, -d), ('down', 0, d), ('left', -d, 0), ('right', d, 0), ('up left', -d, -d), ('up right', d, -d), ('down left', -d, d), ('down right', d, d)): way('swipe ' + n, cx, cy, cx + dx, cy + dy)
way('short flick up', cx, cy, cx, cy - 50, 80); way('short flick right', cx, cy, cx + 50, cy, 80)
way('slow swipe up', cx, cy + 300, cx, cy - 300, 900)
way('tap the middle', cx, cy, 0, 0, 0); way('tap a corner', 90, 260, 0, 0, 0); way('tap low down', W - 120, H - 260, 0, 0, 0)
way('from the right edge, by the lace', W - 2, lace, W // 2, lace, 250); way('from the left edge, by the lace', 2, lace, W // 2, lace, 250)
way('from the right edge, high up (Android\'s Back)', W - 2, H // 4, W // 2, H // 4, 250, want=False)
# Its name: asked for once the diary has something in it.
sh(f'am start -W -n {PK}/{PK}.MainActivity -a android.intent.action.INSERT -t vnd.android.cursor.dir/event -e title Dentist'); time.sleep(3)
press('Save'); time.sleep(3); shot('3-asked', 720)
if press('Name or initials'):
    time.sleep(2); sh('input text KQ'); time.sleep(1.5); shot('3-typed', 720)
    film('3-closing', lambda: press('Done'), 4, 5, 260, 10); time.sleep(1); shot('4-named', 720)
sh(f'am force-stop {PK}'); start(A); time.sleep(4); shot('5-opened-again', 720)
film('6-swipe-up', lambda: sh(f'input swipe {cx} {cy + 300} {cx} {cy - 300} 500'), 4, 5, 260, 10); time.sleep(1)
say('asked again?', find('Put your name on the cover.') is not None)
gear = [n for n in nodes() if n['click'] and n['b'][1] < H // 6]
if gear:
    tap(max(gear, key=lambda n: n['b'][2])); time.sleep(2.5); press('Look and feel'); time.sleep(2); shot('7-settings', 720)
say('crashes', crashes(A))
