# run_share.py: Share, in the published build of KueTV with the real recorder, on a pretend phone (DEVICE=phone) or TV (DEVICE=tv).
import sys; sys.path.insert(0,'check')
from lib import *
import urllib.request, xml.etree.ElementTree as ET
PHONE=os.environ.get('DEVICE','phone')=='phone'; KEY='0123456789abcdef0123456789abcdef'; D='/tmp/kuerec'; os.makedirs(D+'/rec',exist_ok=True); BAD=[]; N=[0]
def check(what,ok,more=''):
    N[0]+=1; say('  OK ' if ok else '  BAD',what,'|',str(more)[:300].replace('\n',' / '))
    if not ok: BAD.append(what)
prov=subprocess.Popen(['python3','check/prov.py'],stdout=open(OUT+'/prov.txt','w'),stderr=subprocess.STDOUT)
say(run(f'ffmpeg -y -loglevel error -f lavfi -i testsrc2=s=1280x720:r=25 -f lavfi -i sine=440:r=48000 -t 120 -c:v libx264 -preset ultrafast -g 50 -b:v 2M -pix_fmt yuv420p -c:a aac -f mpegts {D}/rec/71-1.ts',200))
now=int(time.time()*1000)
json.dump([dict(id='71-1',file='71-1.ts',title='A Place in the Sun',channel='Channel 4',about='A couple look for a home by the sea.',start=now-7200000,stop=now-7080000,bytes=os.path.getsize(D+'/rec/71-1.ts'),watched=False,seconds=120,fixing=False,pictures=1,locked=False)],open(D+'/recordings.json','w'))
json.dump({'on':False},open(D+'/words.json','w')); json.dump(dict(key=KEY,port=8090,dir=D,keep_free_gb=1,after=5),open('/tmp/kue.conf','w'))
rec=subprocess.Popen(['python3','cloud-recorder/recorder.py'],env=dict(os.environ,KUETV_CONF='/tmp/kue.conf'),stdout=open(OUT+'/recorder.txt','w'),stderr=subprocess.STDOUT); time.sleep(3)
def ask(path): return json.loads(urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:8090'+path,headers={'X-Key':KEY}),timeout=20).read())
def screen():
    sh('uiautomator dump /sdcard/w.xml',40); x=re.sub('[\u200b-\u200f\u202a-\u202e\u2060-\u206f\ufeff]','',sh('cat /sdcard/w.xml'))
    try: return list(ET.fromstring(x[x.index('<'):]).iter('node'))
    except Exception: return []
def words(): return [t for n in screen() for t in (n.get('text'),n.get('content-desc')) if t]
def find(text,part=False,tries=8,wait=2):
    for _ in range(tries):
        L=[n for n in screen() if any((text in t) if part else (text==t) for t in (n.get('text') or '',n.get('content-desc') or ''))]
        if L: return L[-1]
        time.sleep(wait)
    return None
def tap(text,part=False,tries=8):
    n=find(text,part,tries)
    if n is None: say('   not on the screen:',text,'| there:',words()[:40]); return False
    a=[int(v) for v in re.findall(r'\d+',n.get('bounds'))]; sh(f'input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}'); time.sleep(2); return True
def front(): return sh('dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" | head -1')
run('adb root'); time.sleep(4); run('adb wait-for-device'); sh('settings put system screen_off_timeout 2147483647; svc power stayon true')
say('install',run(['adb','install','-r','-g','srv/9000/KueTV.apk'],600)[-60:]); start(); time.sleep(12)
SET=dict(account=dict(server='http://10.0.2.2:8300',user='u',**{'pass':'p'}),cloud=dict(address='http://10.0.2.2:8090',key=KEY))
if PHONE:
    stop()
    for f,x in SET.items(): pref(f,''.join(f'<string name="{k}">{v}</string>' for k,v in x.items()))
else: # a Google TV that nobody can get into: the trial's own receiver writes them
    for f,x in SET.items():
        for k,v in x.items(): sh(f"am broadcast -n {P}/.CheckReceiver --es do 'pref' --es file '{f}' --es key '{k}' --es value '{v}' --es type 'string'")
    time.sleep(2); stop()
start(); time.sleep(35); shot('1-open')
def recordings():
    for _ in range(12):
        if tap('Recordings',tries=1): return True
        w=[int(v) for v in re.findall(r'\d+',sh('wm size'))][-2:]; row=find('Live TV',tries=1) or find('TV Guide',tries=1); y=300
        if row is not None: a=[int(v) for v in re.findall(r'\d+',row.get('bounds'))]; y=(a[1]+a[3])//2
        sh(f'input swipe {int(w[0]*.85)} {y} {int(w[0]*.2)} {y} 300'); time.sleep(1)
    return False
check('Recordings opens',recordings()); time.sleep(4); shot('2-recordings'); check('the recording is there',find('A Place in the Sun') is not None)
tap('A Place in the Sun'); shot('3-menu'); check('it can be shared',find('Share',tries=3) is not None,words()[:30])
tap('Share'); time.sleep(6); shot('4-shared'); s=ask('/api/recordings')[0]; check('the recorder has made its link',s['shared']>now,s['shared'])
link=json.load(open(D+'/shares.json'))[0]['link']; url='http://10.0.2.2:8090/w/'+link
if PHONE:
    w=words(); f=front(); check("the phone's own share list is up",'hooser' in f or 'resolver' in f.lower() or 'intentresolver' in sh('dumpsys window | grep mCurrentFocus'),f[-120:]); check('with the link in it',any(link in t for t in w) or any('A Place in the Sun' in t for t in w),w[:12]); check('never the key',not any(KEY in t for t in w))
    check('KueTV itself is not in the list',not any('Play on the TV' in t for t in w)); press('BACK',1,1.5)
    check('the list says Shared',find('Shared',True,tries=4) is not None,words()[:30]); shot('5-list')
    # what the person it is sent to sees, in the phone's own Chrome
    sh('echo "_ --disable-fre --no-default-browser-check --no-first-run --autoplay-policy=no-user-gesture-required" > /data/local/tmp/chrome-command-line; chmod 755 /data/local/tmp/chrome-command-line; am set-debug-app --persistent com.android.chrome; am force-stop com.android.chrome')
    sh(f'am start -a android.intent.action.VIEW -d "{url}"'); time.sleep(20); tap('No thanks',tries=2); time.sleep(3); shot('6-chrome'); w=words(); say('   Chrome',sh('dumpsys package com.android.chrome | grep -m1 versionName'),w[:25]); check('the link opens in Chrome',any(link in t for t in w),w[:15])
    W=[int(v) for v in re.findall(r'\d+',sh('wm size'))][-2:]; sh(f'input tap {W[0]//2} {int(W[1]*.287)}'); time.sleep(8); shot('7-playing')
    a=[l for l in open(OUT+'/recorder.txt')][-4:]; say('   recorder:',a); start(); time.sleep(4)
else:
    check('a code to scan is up',find("Point a phone's camera at this",tries=3) is not None,words()[:20])
    run('adb exec-out screencap -p > /tmp/code.png'); import cv2; got=cv2.QRCodeDetector().detectAndDecode(cv2.imread('/tmp/code.png'))[0]; check('a camera reads it as the link',got==url,got)
    press('BACK',1,2); check('Back closes it',find("Point a phone's camera at this",tries=1) is None)
    press('DPAD_DOWN',1); press('DPAD_CENTER',1,2.5); say('   by the remote:',words()[-10:])
    if find('Close',tries=1) is not None: press('BACK',1,1.5)
if not find('A Place in the Sun',tries=2): recordings(); time.sleep(3)
tap('A Place in the Sun'); shot('8-menu'); check('it can be ended',tap('Stop sharing',tries=3)); time.sleep(4)
check('and is',ask('/api/recordings')[0]['shared']==0)
import urllib.error
try: urllib.request.urlopen('http://127.0.0.1:8090/w/'+link,timeout=10); c=200
except urllib.error.HTTPError as e: c=e.code
check('the old link opens nothing',c==410,c)
say((report() if PHONE else run('adb logcat -d -v raw -s KueReport'))[-1500:]); check('KueTV never stopped by itself',crashes()==0,run('adb logcat -d -b crash')[-600:])
say('=== done:',N[0]-len(BAD),'of',N[0],'as they should be'); [say('  not so:',b) for b in BAD]; rec.kill(); prov.kill()
