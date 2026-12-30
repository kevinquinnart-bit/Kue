# v2026.12.29
"""look.py SHARED: helpers for the pretend phone: taps by what is on the screen, pictures, crashes."""
import subprocess, sys, time, os, re
import xml.etree.ElementTree as ET
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True); LOG = open(OUT + '/log.txt', 'a'); T0 = time.time()
def say(*a):
    s = '%5.0f  ' % (time.time() - T0) + ' '.join(str(x) for x in a); print(s, flush=True); LOG.write(s + '\n'); LOG.flush()
def run(c, t=120, inp=None):
    try:
        r = subprocess.run(c, shell=isinstance(c, str), capture_output=True, timeout=t, input=inp); return (r.stdout + r.stderr).decode('utf8', 'replace').strip()
    except subprocess.TimeoutExpired: return 'TIMED OUT ' + str(c)[:80]
sh = lambda c, t=120: run(['adb', 'shell', c], t)
P = lambda a: 'art.kquinn.' + a
def shot(n, w=360):
    with open(f'{OUT}/{n}.png', 'wb') as f: subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=f, timeout=60)
    run(f'ffmpeg -y -loglevel error -i "{OUT}/{n}.png" -vf scale={w}:-1 -q:v 4 "{OUT}/{n}.jpg" && rm "{OUT}/{n}.png"')
def nodes():
    x = run(['adb', 'exec-out', 'uiautomator dump /dev/tty'], 40); i = x.find('<?xml'); j = x.rfind('</hierarchy>')
    if i < 0 or j < 0: return []
    if "isn't responding" in x or 'isn&#39;t responding' in x or 'keeps stopping' in x:
        m = re.search(r'text="(?:Close app|Wait)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
        say('(a box of the phone\'s own put away:', re.findall(r'text="([^"]*(?:responding|stopping)[^"]*)"', x)[:1], ')')
        if m: b = [int(v) for v in m.groups()]; sh(f'input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}'); time.sleep(1.5)
        return nodes() if m else []
    try: r = ET.fromstring(x[i:j + 12])
    except ET.ParseError: return []
    out = []
    for n in r.iter('node'):
        b = [int(v) for v in re.findall(r'\d+', n.get('bounds', ''))]
        if len(b) == 4: out.append(dict(text=n.get('text') or n.get('content-desc') or '', b=b, click=n.get('clickable') == 'true', pkg=n.get('package')))
    return out
def find(text, whole=True):
    for n in nodes():
        if n['text'] == text or (not whole and text.lower() in n['text'].lower()): return n
def tap(n):
    b = n['b']; sh(f'input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}')
def press(text, whole=True, wait=8):
    end = time.time() + wait
    while time.time() < end:
        n = find(text, whole)
        if n: tap(n); return True
        time.sleep(.6)
    say('NOT ON SCREEN:', text, '|', ' / '.join(x['text'] for x in nodes() if x['text'])[:400]); return False
def start(a): return sh(f'am start -W -n {P(a)}/{P(a)}.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER')
def ready():
    run('adb root'); time.sleep(4); run('adb wait-for-device')
    sh('settings put system screen_off_timeout 2147483647; svc power stayon true; locksettings set-disabled true; settings put global package_verifier_enable 0; settings put global verifier_verify_adb_installs 0; settings put global hide_error_dialogs 1; settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put global animator_duration_scale 1; settings put secure immersive_mode_confirmations confirmed')
    time.sleep(40); nodes(); say('Android', sh('getprop ro.build.version.release'))
def crashes(a):
    l = sh('logcat -d -b crash,main AndroidRuntime:E *:S').splitlines()
    i = next((k for k, x in enumerate(l) if 'FATAL EXCEPTION' in x), None)
    r = [re.sub(r'^.*?AndroidRuntime: ', '', x) for x in l[i:i + 22]] if i is not None else []
    n = sh(f'logcat -d -b all | grep -E "ANR in {P(a)}|Fatal signal|NoSuchMethodError|ClassNotFound|NoClassDef|MissingFieldException" | grep -v "com.google.android" | head -5')
    return r + ([n] if n else [])
def film(name, act, secs=3, fps=15, w=300, cols=8):
    p = subprocess.Popen(['adb', 'shell', f'screenrecord --time-limit {secs + 1} --bit-rate 12000000 /sdcard/f.mp4']); time.sleep(1.2); act(); p.wait(timeout=60); time.sleep(.5)
    run(f'adb pull /sdcard/f.mp4 /tmp/{name}.mp4'); run(f'ffmpeg -y -loglevel error -i /tmp/{name}.mp4 -vf "fps={fps},scale={w}:-1,tile={cols}x{(secs * fps + cols - 1) // cols}" -frames:v 1 -q:v 4 "{OUT}/{name}.jpg"')
