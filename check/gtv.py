# gtv.py: helpers for a real Google TV (no root): KueTV driven by its remote and by the trial's own receiver.
import xml.etree.ElementTree as ET
from lib import *
X='com.google.android.apps.tv.launcherx'
HOME='-a android.intent.action.MAIN -c android.intent.category.HOME'
def home(): return sh(f'cmd package resolve-activity --brief {HOME} | tail -1').split('/')[0].split('.')[-1]
def front():
    f=sh('dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" | head -1'); m=re.search(r'u0 ([\w.]+)/([\w.$]+)',f)
    return (m.group(1).split('.')[-1]+'/'+m.group(2).split('.')[-1]) if m else f[-80:]
def is_kue(): return front().startswith('kuetv/')
def log(tag='KueReport'): return [l for l in run(f'adb logcat -d -v time -s {tag}').splitlines() if 'beginning of' not in l]
def kue(pat='Home|TV home|TV start|Updates|App: opened|second screen|Crash|TV remote: listening'):
    L=log('KueReport KueCheck'); new=L[kue.n:] if len(L)>=kue.n else L; kue.n=len(L)
    for l in new:
        if re.search(pat,l) or 'KueCheck' in l: say('    |',re.sub(r'^\S+ (\S+) I/(\w+)\s*\(\s*\d+\): (\d+ \w+ [\d:]+  )?',r'\1 ',l)[:250])
kue.n=0
def do(what,**extra):
    e=' '.join(f'--es {k} "{v}"' for k,v in extra.items()); return sh(f"am broadcast -n {P}/.CheckReceiver --es do '{what}' {e}")
def said(what,t=60):
    """the answer to a command given with do()"""
    for _ in range(t):
        L=[l for l in log('KueCheck') if f': {what}: ' in l]
        if len(L)>said.n.get(what,0): said.n[what]=len(L); return L[-1].split(f': {what}: ',1)[1]
        time.sleep(1)
    return 'no answer'
said.n={}
def state(): do('state'); return said('state',15)
def screen():
    sh('uiautomator dump /sdcard/w.xml',30); x=sh('cat /sdcard/w.xml')
    x=re.sub('[\u200b-\u200f\u202a-\u202e\u2060-\u206f\ufeff]','',x) # this TV hides marks in its words
    try: return list(ET.fromstring(x[x.index('<'):]).iter('node'))
    except Exception: return []
def tap(n):
    a=[int(v) for v in re.findall(r'\d+',n.get('bounds'))]; sh(f'input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}'); time.sleep(.6)
def trust(t=25,answer=True):
    """the TV's question whether to allow debugging: ticked and allowed, by where they are on the screen. How long it took to come up, or None"""
    t1=time.time()
    while time.time()-t1<t:
        if 'UsbDebugging' in sh('dumpsys window | grep mCurrentFocus'):
            up=round(time.time()-t1,1); time.sleep(1)
            if not answer: shot('trust-%d'%int(time.time()-T0),640); return up
            press('DPAD_CENTER',1,.5); press('DPAD_DOWN',1,.5); press('DPAD_LEFT',1,.5); shot('trust-%d'%int(time.time()-T0),640); press('DPAD_CENTER',1,1.5)
            if 'UsbDebugging' in sh('dumpsys window | grep mCurrentFocus'): say('   its question is still up'); shot('trust-up-%d'%int(time.time()-T0),640)
            return up
        time.sleep(1)
    return None
def keep():
    """the TV's own log so far, before a restart loses it"""
    with open(OUT+'/home-log.txt','a') as f: f.write(run('adb logcat -d | grep -aE "KueReport|KueHome|KueCheck|ActivityTaskManager: START|Background activity|ctivityManager: (Start proc|Killing|Process|freez)|am_kill|lowmemorykiller|AdbDebuggingManager: E" | grep -av "Logging key\\|public key" | cut -c1-420 | tail -2500')+'\n######## restart\n')
def key():
    """KueTV given a key this TV knows already, as after Always allow (this TV can't write a new one down)"""
    import base64
    private=os.path.expanduser('~/.android/adbkey'); b=lambda x: base64.b64encode(x).decode()
    public=subprocess.run(['adb','pubkey',private],capture_output=True,timeout=30).stdout # newer adb keeps only the private one
    if len(public)<500: return 'no public key: '+repr(public)
    do('key',adbkey=b(open(private,'rb').read()),**{'adbkey.pub':b(public)}); return said('key',10)
def remote_home():
    """Home pressed on the remote itself, not put in by a command: the way KueTV's watcher hears it"""
    for v in (1,0): run(['adb','emu','event','send',f'EV_KEY:KEY_HOMEPAGE:{v}']); run(['adb','emu','event','send','EV_SYN:0:0'])
def wait_boot():
    time.sleep(15); run('adb wait-for-device',240)
    for _ in range(90):
        if sh('getprop sys.boot_completed')=='1': break
        time.sleep(1)
    kue.n=0; said.n={}
def restart(secs=45):
    """a restart: how long after Android is up KueTV is in front, and what is there at the end"""
    keep(); run('adb reboot'); wait_boot(); t=time.time(); got=None
    while time.time()-t<secs:
        if is_kue(): got=round(time.time()-t,1); break
        time.sleep(1)
    time.sleep(6); return got
def standby(secs=8,look=20,before=None,after=None):
    """standby and on again: how long after it is on KueTV is in front"""
    sh('input keyevent KEYCODE_SLEEP'); time.sleep(1); 
    if before: before()
    time.sleep(secs); awake=sh('dumpsys power | grep -m1 mWakefulness='); sh('input keyevent KEYCODE_WAKEUP'); t=time.time(); got=None
    if after: after()
    while time.time()-t<look:
        if is_kue(): got=round(time.time()-t,1); break
        time.sleep(.4)
    time.sleep(5); return got if 'Awake' not in awake else f'{got} (never went to standby: {awake})'
def update_gtv():
    """Google TV's own home app updated, as the Play Store does it"""
    p='/tmp/gtv.apk'
    if not os.path.exists(p): run(['adb','pull',sh(f'pm path {X}').splitlines()[0][8:],p],300)
    r=run(['adb','install','-r','-d',p],400); return 'done' if 'Success' in r else r[-200:]
def enabled(): return {'0':'on','1':'on','2':'off','3':'off'}.get((re.search(r'enabled=(\d)',sh(f'dumpsys package {X} | grep -m1 "enabled="')) or [0,'?'])[1],'?')
RES=[]
def check(name,ok,detail=''): RES.append((bool(ok),name)); say('  OK  ' if ok else '  BAD ',name,'|',detail,'| home:',home(),'| in front:',front(),'| Google TV\'s home app:',enabled())
