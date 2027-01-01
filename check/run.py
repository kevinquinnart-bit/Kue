import subprocess, sys, time, os, re, base64
OUT=sys.argv[1]; os.makedirs(OUT,exist_ok=True); LOG=open(OUT+'/log.txt','w'); T0=time.time(); K='art.kquinn.kuetv'; results=[]
TV,PH='emulator-5554','emulator-5556'; PASS,USER='s3cretPass9','anna7'
def say(*a):
    s='%5.0f  '%(time.time()-T0)+' '.join(str(x) for x in a); print(s,flush=True); LOG.write(s+'\n'); LOG.flush()
def run(c,t=90,inp=None):
    try:
        r=subprocess.run(c,shell=isinstance(c,str),capture_output=True,timeout=t,input=inp); return (r.stdout+r.stderr).decode('utf8','replace').strip()
    except subprocess.TimeoutExpired: return 'TIMED OUT '+str(c)[:200]
sh=lambda d,c,t=90,inp=None: run(['adb','-s',d,'shell',c],t,inp)
own=lambda d,c,t=90,inp=None: run(['adb','-s',d,'shell',f"run-as {K} sh -c '{c}'"],t,inp)
def check(n,ok,d=''): results.append((bool(ok),n,str(d))); say('PASS ' if ok else 'FAIL ',n,'|',str(d)[:400])
def shot(d,n,w=900):
    with open(f'{OUT}/{n}.png','wb') as f: subprocess.run(['adb','-s',d,'exec-out','screencap','-p'],stdout=f,timeout=60)
    run(f"ffmpeg -y -loglevel error -i {OUT}/{n}.png -vf scale={w}:-2 {OUT}/{n}.jpg; rm {OUT}/{n}.png")
def pref(d,name,body):
    x='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>'+body+'</map>'; f=f'/data/data/{K}/shared_prefs'
    own(d,f'mkdir -p shared_prefs; cat > shared_prefs/{name}.xml',inp=x.encode())
def start(d): return sh(d,f'am start -W -n {K}/{K}.MainActivity')
def until(what,secs,every=1.5):
    t=time.time()
    while time.time()-t<secs:
        v=what()
        if v: return v
        time.sleep(every)
    return what()
def nodes(d):
    for _ in range(2):
        sh(d,'rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml',25); x=run(['adb','-s',d,'exec-out','cat /sdcard/w.xml'])
        if '<node' not in x: say('   no picture of',d,x[:80])
        if '<node' in x: return [dict(re.findall(r'([\w-]+)="([^"]*)"',n)) for n in re.findall(r'<node [^>]*>',x)]
        time.sleep(1)
    return []
def words(d): return [(n.get('text') or n.get('content-desc')).replace('\xa0',' ') for n in nodes(d) if n.get('text') or n.get('content-desc')]
def at(n): a=list(map(int,re.findall(r'\d+',n['bounds']))); return (a[0]+a[2])//2,(a[1]+a[3])//2
def find(d,w,part=False): return next((n for n in nodes(d) if any((w in v if part else w==v) for v in (n.get('text','').replace('\xa0',' '),n.get('content-desc','')) if v)),None)
def tap(d,w,part=False,hold=0,secs=12):
    n=until(lambda: find(d,w,part),secs)
    if not n: say('   nothing called',w,'on',d,words(d)[:40]); return False
    x,y=at(n); sh(d,f'input swipe {x} {y} {x} {y} {hold or 60}'); return True
def leaks(d,w=PASS):
    return [l for l in own(d,f'grep -rl -a "{w}" /data/data/{K} /data/user_de/0/{K} 2>/dev/null').splitlines() if l.startswith('/data')]
report=lambda d: own(d,'cat files/report.txt')
def has(d,*w): return any(x in ' | '.join(words(d)) for x in w)
def crashes(d): return [l for l in run(['adb','-s',d,'logcat','-d','-b','crash']).splitlines() if 'FATAL' in l or 'Process: '+K in l]
def kept(d): return own(d,'ls -la files/library.kept 2>/dev/null')
def status(): return [w for w in words(PH) if w][1:3]
def remote_open():
    if find(PH,'Mute'): return True
    sh(PH,'input keyevent KEYCODE_BACK'); time.sleep(1)
    if find(PH,'Mute'): return True
    start(PH); time.sleep(3); return tap(PH,'TV remote') and until(lambda: find(PH,'Mute'),10)
def look_for(typed):
    """Types into the remote's box; what the page then shows."""
    n=next((n for n in nodes(PH) if n.get('class')=='android.widget.EditText'),None)
    if not n: say('   no box',words(PH)); return []
    x,y=at(n); sh(PH,f'input tap {x} {y}'); time.sleep(1); sh(PH,'input keyevent --longpress $(printf "KEYCODE_DEL %.0s" $(seq 1 30))'); sh(PH,f"input text '{typed}'"); time.sleep(4); return words(PH)
def playing(name,secs=25): return until(lambda: any(name in w for w in words(PH)[:6]),secs)

say('TV',sh(TV,'getprop ro.build.version.release'),sh(TV,'getprop ro.product.model'),'phone',sh(PH,'getprop ro.build.version.release'),sh(PH,'getprop ro.product.model'))
for d in (TV,PH): sh(d,'settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put secure immersive_mode_confirmations confirmed; svc power stayon true; settings put global hide_error_dialogs 1; locksettings set-disabled true'); run(['adb','-s',d,'logcat','-G','8M'])
def ways():
    """The TV's doors on this machine, which the phone knows as 10.0.2.2."""
    for w in ('18768 8768','18769 8769'): a,b=w.split(); say('way in',run(['adb','-s',TV,'forward','tcp:'+a,'tcp:'+b]))
ways()
subprocess.Popen(['python3','check/tap.py','8768','18768','/tmp/tap-sync']); subprocess.Popen(['python3','check/tap.py','8769','18769','/tmp/tap-remote'])

say('---- KueTV as it is now, signed in, on both')
acc=f'<string name="server">http://10.0.2.2:8300</string><string name="user">{USER}</string><string name="pass">{PASS}</string><string name="playlist"></string>'
for d in (TV,PH):
    say(d,run(['adb','-s',d,'install','-r','-g','apks/old.apk'],300)[-60:])
    pref(d,'account',acc); pref(d,'sync','<string name="key">0123456789abcdef0123456789abcdef</string>'); pref(d,'choices','<boolean name="townAsked" value="true" />')
pref(TV,'favourites','<set name="keys"><string>live:1</string><string>live:6</string><string>live:11</string></set>')
for d in (TV,PH): start(d)
for d in (TV,PH): until(lambda: kept(d),120); say(d,kept(d))
time.sleep(35)
for d in (TV,PH): say(d,'the password can be read in:',[l.replace(f'/data/data/{K}/','') for l in leaks(d)])
before=open('/tmp/tap-sync','rb').read() if os.path.exists('/tmp/tap-sync') else b''
say('heard on the Wi-Fi as it is now: password',PASS.encode() in before,'bytes',len(before)); shot(TV,'01-tv-before'); shot(PH,'02-phone-before',480)

say('---- the update put on both')
for d in (TV,PH): run(['adb','-s',d,'logcat','-c'])
open('/tmp/tap-sync','wb').close()
for d in (TV,PH): say(d,run(['adb','-s',d,'install','-r','-g','apks/new.apk'],300)[-60:])
for d in (TV,PH): say(d,re.sub(r'\s+',' ',start(d)))
time.sleep(12)
for d in (TV,PH):
    w=words(d); check(f'still signed in after the update ({d})',not any('Password' in x or 'playlist link' in x for x in w),w[:12])
shot(TV,'03-tv-after'); shot(PH,'04-phone-after',480)
for d in (TV,PH): check(f'nothing on the device has the password ({d})',until(lambda: not leaks(d),60,5),leaks(d)); check(f'nor the address with the username ({d})',not leaks(d,'/'+USER+'/'),leaks(d,'/'+USER+'/'))
say('safe:',own(PH,'cat shared_prefs/safe.xml')[-220:]); say([l for l in report(PH).splitlines()+report(TV).splitlines() if 'Safe' in l][-6:])

say('---- the two in step again')
check('the phone has the TV\'s favourites',until(lambda: '/what' in open('/tmp/tap-sync','rb').read().decode('latin1') and has(PH,'BBC One','BBC Two','ITV1'),200,8),[l for l in report(PH).splitlines() if 'Sync' in l][-3:]); time.sleep(60)
heard=open('/tmp/tap-sync','rb').read(); say([l for l in report(TV).splitlines() if 'Sync' in l][-4:]); say('heard',len(heard),'bytes:',sorted(set(re.findall(rb'GET (/\w+)',heard))))
for w in (PASS,USER,'favourites','8300','0123456789abcdef0123456789abcdef'): check(f'"{w}" is not among what was heard',w.encode() not in heard)
check('the old way of asking gets nothing',run('curl -s "http://127.0.0.1:18768/sync?key=0123456789abcdef0123456789abcdef"')=='no')

say('---- the phone as the TV\'s remote')
start(PH); time.sleep(3); tap(PH,'TV remote'); check('the page opens, and sees the TV',until(lambda: has(PH,'KueTV is on the TV'),40),words(PH)[:8]); shot(PH,'05-remote',480)
def tv_on(): return next(((n.get('text') or n.get('content-desc') or n['bounds']) for n in nodes(TV) if n.get('focused')=='true' and n.get('class')!='android.widget.FrameLayout'),'?'), next((n['bounds'] for n in nodes(TV) if n.get('focused')=='true'),'?')
a=tv_on(); tap(PH,'Right'); time.sleep(1.5); b=tv_on(); tap(PH,'Left'); time.sleep(1.5); c=tv_on(); check('an arrow moves the TV, and back',a!=b and a==c,(a,b,c))
tap(PH,'Right',hold=1500); time.sleep(1.5); e=tv_on(); check('an arrow held goes on',e!=b and e!=a,e); tap(PH,'Left',hold=2500); time.sleep(1)
v=lambda: re.search(r'STREAM_MUSIC:.*?(?:streamVolume|Current: [^\n]*?\(default\): |index):? ?(\d+)',sh(TV,'dumpsys audio'),re.S)
va=v(); [tap(PH,'Quieter') for _ in range(3)]; time.sleep(1); vb=v(); check('the volume goes down',va and vb and int(vb[1])<int(va[1]),(va and va[1],vb and vb[1]))

w=look_for('spiderman'); shot(PH,'06-found',480); check('"spiderman" finds Spider-Man, the one called just that first',[x for x in w if 'Spider-Man' in x][:1]==['Spider-Man (2002)'],[x for x in w if 'Spider' in x])
tap(PH,'Spider-Man (2002)'); check('it plays on the TV',playing('Spider-Man (2002)'),status()); time.sleep(4); shot(TV,'07-tv-film'); say([l for l in open('/tmp/asked.txt').read().splitlines() if '/movie/' in l][-2:])
remote_open(); tap(PH,'Pause'); check('Pause pauses it, and it says so',until(lambda: has(PH,'Paused') and find(PH,'Play'),12),status()); tap(PH,'Play'); check('and Play goes on',until(lambda: not has(PH,'Paused'),12),status())
w=look_for('bbc1'); shot(PH,'08-bbc1',480); n=next((x for x in w if x=='UK: BBC One'),None); check('"bbc1" finds BBC One',n,w[3:9]); tap(PH,'UK: BBC One'); check('it plays on the TV',until(lambda: 'BBC One' in ' '.join(status()),25),status()); time.sleep(5); shot(TV,'09-tv-live')
remote_open(); tap(PH,'Next channel'); check('the next channel',until(lambda: 'BBC One' not in ' '.join(status()),15),status()); s1=status(); tap(PH,'Channel before'); check('and back',until(lambda: 'BBC One' in ' '.join(status()),15),(s1,status()))
w=look_for('peakey blinders'); shot(PH,'10-slip',480); check('a slip is forgiven, and said',until(lambda: has(PH,'These are close') and has(PH,'Peaky Blinders'),12),words(PH)[2:8])
tap(PH,'Peaky Blinders'); check('its episodes',until(lambda: has(PH,'E2 · Part 2'),20),words(PH)[:14]); shot(PH,'11-episodes',480); tap(PH,'E2 · Part 2'); check('an episode plays on the TV',playing('Peaky Blinders · S1 E2'),status()); time.sleep(3); shot(TV,'12-tv-episode')
sh(PH,'input keyevent KEYCODE_BACK'); time.sleep(1); remote_open(); tap(PH,'Back'); check('Back leaves the player',until(lambda: has(PH,'KueTV is on the TV'),12),status()); tap(PH,'Home'); time.sleep(3); shot(TV,'13-tv-home'); check('Home goes to KueTV\'s Home',has(TV,'Live TV') and has(TV,'TV Guide'),words(TV)[:10])
sh(TV,'am start -a android.settings.SETTINGS'); check('another app is named',until(lambda: has(PH,'Another app is on the TV'),15),status()); tap(PH,'Home'); check('Home brings KueTV back',until(lambda: has(PH,'KueTV is on the TV'),15),status())
heard=open('/tmp/tap-remote','rb').read(); asks=re.findall(rb'GET (/remote\?m=\S+)',heard); say('heard',len(asks),'asks'); check('none of it can be read',not any(x in heard for x in (PASS.encode(),b'Spider',b'press',b'BBC')))
check('one heard and sent again is not listened to',asks and run(f'curl -s "http://127.0.0.1:18769{asks[-1].decode()}"')=='no')

say('---- a pop-up on the TV')
w=look_for('bbc2'); tap(PH,'UK: BBC Two'); time.sleep(6); remote_open(); tap(PH,'Left'); time.sleep(3); shot(TV,'14-tv-list'); tap(PH,'OK',hold=900); time.sleep(2); up=words(TV); shot(TV,'15-tv-held'); check('OK held opens the channel\'s menu',any('avourites' in x and ('Add' in x or 'Remove' in x) for x in up),up[:12]); tap(PH,'Down'); time.sleep(1); tap(PH,'Back'); time.sleep(2); down=words(TV); check('Back closes only the menu',not any(('Add to' in x or 'Remove from' in x) for x in down) and has(TV,'Live TV'),down[:10])

say('---- a favourite changed on the TV, over the new way')
took=lambda: report(PH).split('opened, version 0.1.9001')[-1].count('took from the other device: favourites'); was=took()
tap(PH,'OK',hold=900); time.sleep(2); up=words(TV); say(up[:12]); name=next((x for x in up if 'avourites' in x and ('Add' in x or 'Remove' in x)),None); say('pressed on the TV:',name,tap(TV,name) if name else None); time.sleep(2); shot(TV,'15b-tv-after')
check('it comes to the phone',until(lambda: took()>was,150,8),[l for l in report(PH).splitlines() if 'Sync' in l][-3:]); shot(PH,'15c-phone-after',480)

say('---- Search on the TV')
def notown():
    if has(TV,'Where is this TV?'): sh(TV,'input keyevent 4'); time.sleep(2)
    return False
for q,want in (('shawshenk','Shawshank Redemption'),('amelie','Amélie'),('4seven','4seven')):
    sh(TV,f'am start -n {K}/{K}.MainActivity -a android.intent.action.SEARCH --es query "{q}"'); ok=until(lambda: notown() or has(TV,want),25); check(f'"{q}" on the TV',ok,[x for x in words(TV) if len(x)>2][-14:])
    if q=='shawshenk': shot(TV,'16-tv-search'); check('and says it is a guess',until(lambda: notown() or has(TV,'These are close'),15),words(TV))

say('---- Android\'s own backup, and KueTV put on again')
time.sleep(25); sh(PH,'input keyevent KEYCODE_HOME'); say(own(PH,'ls -la files | grep backup'))
say(sh(PH,'bmgr enable true; bmgr transport com.android.localtransport/.LocalTransport; settings put secure backup_local_transport_parameters is_encrypted=true; bmgr list transports')); say(sh(PH,f'bmgr backupnow {K}',200)[-300:])
ls=own(PH,'ls -la files | grep backup'); check('nothing readable is left after it','phone-backup.json' not in ls and 'phone-backup.locked' in ls,ls)
run(['adb','-s',PH,'uninstall',K]); say(run(['adb','-s',PH,'install','-g','apks/new.apk'],300)[-60:]); say(own(PH,'ls -la files')); sets=sh(PH,'bmgr list sets'); say(sets); tok=(re.findall(r'^\s*(\w+) :',sets,re.M) or ['1'])[0]
if 'phone-backup.json' not in own(PH,'ls files'): say(sh(PH,f'bmgr restore {tok} {K}',120)[-300:])
say(own(PH,'ls -la files | grep backup')); start(PH); time.sleep(20); w=words(PH); shot(PH,'17-phone-restored',480); check('the sign-in came back with it',not any('Password' in x or 'playlist link' in x for x in w) and 'set-up brought back' in report(PH),w[:10])
check('and is locked again',until(lambda: not leaks(PH),90,6),leaks(PH))

say('---- closed and opened, and the devices restarted')
ms=[]
for n in range(8):
    sh(TV,'am force-stop '+K); time.sleep(1); ms.append(int((re.findall(r'TotalTime: (\d+)',start(TV)) or [0])[0])); time.sleep(4)
say('opening, ms:',ms); check('still signed in',not has(TV,'Password'))
run(['adb','-s',TV,'reboot']); run(['adb','-s',TV,'wait-for-device'],200); until(lambda: sh(TV,'getprop sys.boot_completed')=='1',240,4); time.sleep(20); ways(); start(TV); time.sleep(25); w=words(TV); shot(TV,'18-tv-restarted'); check('still signed in after a restart of the TV',not any('Password' in x or 'playlist link' in x for x in w),w[:10])
say([l for l in report(TV).splitlines() if 'Safe' in l][-4:])
for d in (TV,PH): check(f'nothing stopped ({d})',not crashes(d),run(['adb','-s',d,'logcat','-d','-b','crash'])[:1500])
for d,n in ((TV,'tv'),(PH,'phone')): open(f'{OUT}/report-{n}.txt','w').write(report(d)); open(f'{OUT}/logcat-{n}.txt','w').write(run(['adb','-s',d,'logcat','-d','-v','time'])[-900000:])
say('==== IN ALL',sum(ok for ok,_,_ in results),'of',len(results))
for ok,n,d in results:
    if not ok: say('NOT RIGHT:',n,'|',d[:600])
