import subprocess, sys, time, os, re, json
OUT=sys.argv[1]; os.makedirs(OUT,exist_ok=True); LOG=open(OUT+'/log.txt','w'); T0=time.time(); P='art.kquinn.kuetv'
def say(*a):
    s='%5.0f  '%(time.time()-T0)+' '.join(str(x) for x in a); print(s,flush=True); LOG.write(s+'\n'); LOG.flush()
def run(c,t=90,inp=None):
    try:
        r=subprocess.run(c,shell=isinstance(c,str),capture_output=True,timeout=t,input=inp); return (r.stdout+r.stderr).decode('utf8','replace').strip()
    except subprocess.TimeoutExpired: return 'TIMED OUT '+str(c)
sh=lambda c,t=90,inp=None: run(['adb','shell',c],t,inp)
def shot(n,w=960):
    with open(f'{OUT}/{n}.png','wb') as f: subprocess.run(['adb','exec-out','screencap','-p'],stdout=f,timeout=60)
    run(f'ffmpeg -y -loglevel error -i {OUT}/{n}.png -vf scale={w}:-1 {OUT}/{n}.jpg; rm {OUT}/{n}.png')
def pref(name,body):
    x='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>'+body+'</map>'; d=f'/data/data/{P}/shared_prefs'
    sh(f'mkdir -p {d}; cat > {d}/{name}.xml; chown -R $(stat -c %u:%g /data/data/{P}) {d}; restorecon -R {d}',inp=x.encode())
def esc(t): return t.replace('&','&amp;').replace('<','&lt;')
def press(k,n=1,w=.5):
    for _ in range(n): sh(f'input keyevent KEYCODE_{k}'); time.sleep(w)
def tell(what): return sh(f'am broadcast -n {P}/.CheckReceiver --es do "{what}"')
def heap(mb):
    sh(f'setprop dalvik.vm.heapgrowthlimit {mb}m; setprop dalvik.vm.heapsize {mb}m'); sh('stop'); time.sleep(3); sh('start'); time.sleep(15)
    for _ in range(60):
        if 'package:' in sh('pm list packages art.kquinn.kuetv; pm path android') and 'mResumedActivity' in sh('dumpsys activity activities | grep -m1 mResumedActivity; echo'): break
        time.sleep(2)
    time.sleep(12); say('heap',sh('getprop dalvik.vm.heapgrowthlimit'))
def tv(): sh(f'mkdir -p /data/data/{P}/files; touch /data/data/{P}/files/tv; chown -R $(stat -c %u:%g /data/data/{P}) /data/data/{P}/files; restorecon -R /data/data/{P}/files')
def start(): sh(f'am start -n {P}/{P}.MainActivity -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER')
def stop(): sh('am force-stop '+P); time.sleep(2)
def pull(name):
    for _ in range(40):
        if f'dumped {name}' in run('adb logcat -d -s KueCheck'): break
        time.sleep(1)
    with open(f'{OUT}/{name}','wb') as f: subprocess.run(['adb','exec-out',f'cat /data/data/{P}/files/{name}'],stdout=f,timeout=120)
    say('kept',name,os.path.getsize(f'{OUT}/{name}')//1024,'KB'); run(f'xz -9 -f {OUT}/{name}')
report=lambda: sh(f'cat /data/data/{P}/files/report.txt')
def dexopt(): return re.sub(r'\s+',' ',sh(f'dumpsys package {P} | grep -A6 "Dexopt state" | grep status'))[-80:]

def focus():
    L=[l for l in run('adb logcat -d -v raw -s KueFocus').splitlines() if l and not l.startswith('---')]
    return L[-1] if L else ''
def tile(name,row=('Search','Live TV','TV Guide','Catch-up','Movies','Series','Recordings','TV apps','Settings')):
    """walks Home's tiles to the one of this name, from wherever the remote is on Home"""
    for _ in range(30):
        f=focus()
        if f==name: return True
        if f not in row:
            # above them (the banner) or below them (the rows): up to the banner, then down one
            press('DPAD_UP',9,.12); time.sleep(.5); press('DPAD_DOWN',1,.6)
            if focus() not in row: press('DPAD_DOWN',1,.6)
            continue
        press('DPAD_RIGHT' if row.index(f)<row.index(name) else 'DPAD_LEFT',1,.45)
    say('   could not reach',name,'from',focus()); return False
def crashes(): return run('adb logcat -d -b crash').count('FATAL EXCEPTION')
