# run_out.py OUT: the published KueTV on a pretend phone that has the plain settings an older KueTV leaves: still signed in, and nothing readable left.
import subprocess,sys,time,re,os
OUT=sys.argv[1]; os.makedirs(OUT,exist_ok=True); K='art.kquinn.kuetv'; USER,PASS='anna7','s3cretPass9'; T0=time.time(); bad=[]; n=0
def run(c,t=200,inp=None):
    try: r=subprocess.run(c,shell=isinstance(c,str),capture_output=True,timeout=t,input=inp); return (r.stdout+r.stderr).decode('utf8','replace').strip()
    except subprocess.TimeoutExpired: return 'TIMED OUT'
sh=lambda c,inp=None: run(['adb','shell',c],200,inp)
def say(*a):
    l=f'{time.time()-T0:5.0f}  '+' '.join(str(x)[:900] for x in a); print(l,flush=True); open(f'{OUT}/log.txt','a').write(l+'\n')
def check(what,ok,seen=''):
    global n; n+=1; say('PASS' if ok else 'FAIL',what,'|',seen); ok or bad.append(what)
def until(f,secs):
    t=time.time()
    while time.time()-t<secs:
        v=f()
        if v: return v
        time.sleep(3)
    return f()
def words(): return re.findall(r'(?:text|content-desc)="([^"]+)"',sh('uiautomator dump /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml'))
def shot(name): open(f'{OUT}/{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True,timeout=60).stdout)
leaks=lambda w=PASS: [l for l in sh(f'grep -rl -a "{w}" /data/data/{K} /data/user_de/0/{K} 2>/dev/null').splitlines() if l.startswith('/data')]
report=lambda: sh(f'cat /data/data/{K}/files/report.txt')
start=lambda: sh(f'am start -W -n {K}/{K}.MainActivity')
say(run('adb root')); time.sleep(4); run('adb wait-for-device'); say(sh('id'),sh('getprop ro.build.version.release'))
say(run(['adb','install','-g','apks/KueTV.apk'],400)[-80:]); say(re.findall(r'versionName=\S+',sh(f'dumpsys package {K}'))); u=sh(f'stat -c %u /data/data/{K}')
acc=f'<string name="server">http://10.0.2.2:8300</string><string name="user">{USER}</string><string name="pass">{PASS}</string><string name="playlist"></string>'
def pref(name,body):
    d=f'/data/data/{K}/shared_prefs'; sh(f'mkdir -p {d}; cat > {d}/{name}.xml; chown -R {u}:{u} {d}; chmod 771 {d}; chmod 660 {d}/*; restorecon -R /data/data/{K}',('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>'+body+'</map>').encode())
pref('account',acc); pref('sync','<string name="key">0123456789abcdef0123456789abcdef</string>'); pref('choices','<boolean name="townAsked" value="true" />'); pref('favourites','<set name="keys"><string>live:1</string><string>live:6</string><string>live:11</string></set>')
check('readable before',len(leaks())==1,leaks()); say(start()); check('still signed in',until(lambda: any('BBC' in w for w in words()),150),words()[:14]); shot('1-home')
check('no password anywhere on the phone',until(lambda: not leaks(),60),leaks()); check('nor an address with the username',until(lambda: not leaks('/'+USER+'/'),60),leaks('/'+USER+'/')); say([l for l in report().splitlines() if 'Safe' in l])
sh(f'am force-stop {K}'); time.sleep(2); say(start()); check('opened again, still signed in',until(lambda: any('BBC' in w for w in words()),60),words()[:14])
say('remote'); w=next((w for w in words() if w=='TV remote'),None); check('the remote is on Home',w)
time.sleep(25); say(sh(f'ls -la /data/data/{K}/files | grep backup')); say(sh('bmgr enable true; bmgr transport com.android.localtransport/.LocalTransport; settings put secure backup_local_transport_parameters is_encrypted=true')); b=sh(f'bmgr backupnow {K}'); check('Android copies it',f'{K} with result: Success' in b,b[-200:]); check('nothing readable after that',not leaks(),leaks())
run(['adb','uninstall',K]); run(['adb','install','-g','apks/KueTV.apk'],400); time.sleep(3); say(start()); check('put on again, signed in from the backup',until(lambda: any('BBC' in w for w in words()),150),words()[:14]); shot('2-restored'); check('and locked again',until(lambda: not leaks(),90),leaks())
c=[l for l in run('adb logcat -d -b crash').splitlines() if K in l]; check('nothing stopped',not c,c[:5]); say('==== IN ALL',n-len(bad),'of',n,bad)
