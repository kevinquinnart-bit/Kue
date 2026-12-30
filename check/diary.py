"""The pretend phone: the notice and the status bar's sign, every way of opening the cover, and the name put on it."""
from look import *
A = 'kuediary'; PK = P(A)
ready()
size = [int(v) for v in re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]]; W, H = size; say('screen', W, H, sh('wm density'))
sh('cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural'); time.sleep(3); say('gestures', sh('settings get secure navigation_mode'))
say(run('adb install -r -g apk/new/kuediary.apk', 300))
sh(f'pm grant {PK} android.permission.POST_NOTIFICATIONS')
start(A); time.sleep(6); shot('1-cover', 720); sh('input keyevent HOME'); time.sleep(2)
cx, cy = W // 2, H // 2
# Its name: asked for once the diary has something in it.
sh(f'am start -W -n {PK}/{PK}.MainActivity -a android.intent.action.INSERT -t vnd.android.cursor.dir/event -e title Dentist'); time.sleep(3)
press('Save'); time.sleep(3); shot('3-asked', 720)
def box():
    x = run(['adb', 'exec-out', 'uiautomator dump /dev/tty'], 40)
    for m in re.finditer(r'<node [^>]*class="android.widget.EditText"[^>]*>', x):
        say('text box:', re.findall(r'(?:text|content-desc|hint)="([^"]*)"', m.group(0))); b = [int(v) for v in re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m.group(0)).groups()]
        sh(f'input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}'); return True
if box():
    time.sleep(2.5); shot('3-tapped', 720); sh('input text KQ'); time.sleep(1.5); shot('3-typed', 720)
    say('on screen', [n['text'] for n in nodes() if n['text']][:6]); film('3-closing', lambda: press('Done'), 6, 5, 260, 10); time.sleep(1); shot('4-named', 720); say('shut after Done', find('Your diary, closed') is not None)
sh(f'am force-stop {PK}'); start(A); time.sleep(4); shot('5-opened-again', 720)
film('6-swipe-up', lambda: sh(f'input swipe {cx} {cy + 300} {cx} {cy - 300} 500'), 6, 5, 260, 10); time.sleep(1)
say('asked again?', find('Put your name on the cover.') is not None)
gear = [n for n in nodes() if n['click'] and n['b'][1] < H // 6]
if gear:
    tap(max(gear, key=lambda n: n['b'][2])); time.sleep(2.5); press('Look and feel'); time.sleep(2); shot('7-settings', 720)
    if box():
        time.sleep(2); sh('input keyevent KEYCODE_MOVE_END'); sh('input text s'); time.sleep(1); sh('input keyevent ENTER'); time.sleep(1.5); shot('8-changed', 720)
        sh('input keyevent HOME'); time.sleep(1); start(A); time.sleep(3); shot('9-changed-cover', 720)
say('crashes', crashes(A))
