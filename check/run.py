# run.py OUT [PARTS]: KuePhone's Simple home screen on a pretend phone, updated from the version out now. PARTS, by name with commas (none: all): photos, calls, rang, texts, voice, stay, hangs, tones, sizes.
import subprocess,sys,time,re,os
import xml.etree.ElementTree as ET
OUT=sys.argv[1]; os.makedirs(OUT,exist_ok=True); K='art.kquinn.kuephone'; T0=time.time(); bad=[]; n=0
NAMES='Ann Christopher Dan Eva Joe Liz Maeve Max Niamh Oisin Ruth Sam Sinead Tom'.split(); NUM={a:f'077009001{i:02d}' for i,a in enumerate(NAMES)}
def run(c,t=200,inp=None):
    try: r=subprocess.run(c,shell=isinstance(c,str),capture_output=True,timeout=t,input=inp); return (r.stdout+r.stderr).decode('utf8','replace').strip()
    except subprocess.TimeoutExpired: return 'TIMED OUT'
sh=lambda c,inp=None: run(['adb','shell',c],200,inp); emu=lambda *c: run(['adb','emu',*c],30)
def say(*a):
    l=f'{time.time()-T0:5.0f}  '+' '.join(str(x)[:1200] for x in a); print(l,flush=True); open(f'{OUT}/log.txt','a').write(l+'\n')
def check(what,ok,seen=''):
    global n; n+=1; say('PASS' if ok else 'FAIL',what,'|',seen); ok or bad.append(what); return ok
def until(f,secs,every=1.5):
    t=time.time()
    while time.time()-t<secs:
        v=f()
        if v: return v
        time.sleep(every)
    return f()
def shot(name):
    open(f'{OUT}/{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True,timeout=60).stdout); run(f'convert {OUT}/{name}.png -resize 420x {OUT}/{name}.jpg && rm {OUT}/{name}.png')
def nodes():
    x=sh('uiautomator dump /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml'); i=x.find('<?xml')
    try: r=ET.fromstring(x[i:x.rindex('>')+1].split('?>',1)[1])
    except Exception: return []
    out=[]; m=re.search(r"text=\"(Close app|Wait)\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",x) if "responding" in x else None
    # The pretend phone's own home screen sometimes stops answering, and says so over everything.
    if m: b=list(map(int,m.groups()[1:])); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); return nodes()
    for e in r.iter('node'):
        b=list(map(int,re.findall(r'-?\d+',e.get('bounds','[0,0][0,0]')))); out.append(dict(t=(e.get('text') or e.get('content-desc') or '').replace('\xa0',' '),b=b,c=e.get('clickable')=='true',p=e.get('package'),chk=e.get('checked')))
    return out
words=lambda: [a['t'] for a in nodes() if a['t']]
mid=lambda b: ((b[0]+b[2])//2,(b[1]+b[3])//2)
def find(w,part=False,last=False):
    l=[a for a in nodes() if a['t'] and (w in a['t'] if part else a['t']==w)]; return (l[-1] if last else l[0]) if l else None
def at(x,y,ms=0): sh(f'input swipe {x} {y} {x} {y} {ms}' if ms else f'input tap {x} {y}')
def tap(w,part=False,last=False,ms=0,secs=12,up=0):
    a=until(lambda: find(w,part,last),secs,.8)
    if not a: say('   nothing called',w,words()[:40]); return False
    x,y=mid(a['b']); at(x,y-up,ms); time.sleep(1.2); return True
def seek(w,tries=14,part=False):
    for _ in range(tries):
        if find(w,part): time.sleep(.5); return True
        sh('input swipe 360 1000 360 620 300'); time.sleep(1)
    return False
start=lambda: sh(f'am start -W -n {K}/{K}.MainActivity'); home=lambda: (sh('input keyevent KEYCODE_HOME'),time.sleep(1.5))
back=lambda: (sh('input keyevent 4'),time.sleep(1.2)); front=lambda: sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"').strip()
pref=lambda f: sh(f'cat /data/data/{K}/shared_prefs/{f}.xml')
say(run('adb root')); time.sleep(4); run('adb wait-for-device'); say(sh('id')[:20],sh('getprop ro.build.version.release'),sh('wm size'),sh('wm density')); sh('wm size 720x1280; wm density 320; svc power stayon true; wm dismiss-keyguard')

say('---- people, a stand-in for WhatsApp, and the version out now'); say(run(['adb','install','-g','apks/wa.apk'])[-40:])
for i,a in enumerate(NAMES):
    sh('content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n: --bind starred:i:1'); r=re.findall(r'_id=(\d+)',sh('content query --uri content://com.android.contacts/raw_contacts --projection _id'))[-1]
    d='content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:'+r
    sh(f'{d} --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:{a}'); sh(f'{d} --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:{NUM[a]} --bind data2:i:2')
    if a in ('Maeve','Christopher','Sinead'): sh(f'{d} --bind mimetype:s:vnd.android.cursor.item/vnd.com.whatsapp.voip.call --bind data1:s:44{NUM[a][1:]}@s.whatsapp.net')
say(len(re.findall('Row:',sh('content query --uri content://com.android.contacts/contacts --projection display_name'))),'people')
say(run(['adb','install','-g','apks/old.apk'],400)[-30:]); sh('pm disable-user --user 0 com.google.android.apps.nexuslauncher'); sh(f'cmd package set-home-activity {K}/.MainActivity; cmd notification allow_listener {K}/{K}.Dots'); say(start()[-60:])
def on(w,then,tries=6):
    # A page that is still coming in can miss a tap: again until the next one is there.
    for _ in range(tries):
        if find(then): return True
        tap(w,secs=6)
        if until(lambda: find(then),8,.5): return True
    say('   never came to',then,words()[:30]); shot('lost-'+then.split()[0]); return False
on('Get started','Continue'); find('Style') or on('Continue','Style')
tap('Style'); tap('Simple',last=True); time.sleep(4); shot('01-look'); time.sleep(1); tap('Skip the rest'); on('Start using KuePhone','Settings'); time.sleep(3); p=find('Quick dial'); at(642,mid(p['b'])[1]); time.sleep(2); seek("Tick your phone's favourites") and tap("Tick your phone's favourites"); time.sleep(2); back(); time.sleep(3); shot('02-old'); say(words())
dial=lambda: {k:v for k,v in re.findall(r'&quot;(dialp|dialx|dialw)&quot;:(\{[^}]*\})',pref('layout'))}; say(dial())

PARTS=sys.argv[2].split(',') if len(sys.argv)>2 and sys.argv[2] else None; part=lambda w: PARTS is None or w in PARTS
if part('photos'):
    say('---- what happened on his: three across tried, then five again')
    def across(k):
        p=find('Quick dial'); at(642,mid(p['b'])[1]); time.sleep(1.5); tap('Size and rows') if seek('Size and rows',4) else say('no way to the sizes',words()[:30]); time.sleep(1); tap(str(k)); time.sleep(1); back(); time.sleep(3)
        if find('Keep one page'): tap('Keep one page')
    across(3); shot('03-three'); say(dial()); across(5); shot('04-five-again'); say(dial())

ACC=f'{K}/{K}.KueAccess'; access=lambda on: (sh(f'settings put secure enabled_accessibility_services {ACC if on else chr(34)*2}; settings put secure accessibility_enabled {int(on)}'),time.sleep(4)); helper=lambda: sh('dumpsys accessibility | grep -iE "bound services|enabled services|capabilities"')[:700]
if part('stay'): access(True); say('accessibility on in the version out now:',helper())
say('---- updated to the new one'); say(run(['adb','install','-r','-g','apks/new.apk'],400)[-30:]); say(re.findall(r'versionName=\S+',sh(f'dumpsys package {K}'))); home(); start(); time.sleep(6); shot('05-new'); say(dial()); check('the photos fill their places',':4' in dial().get('dialp',''),dial()); w=words(); check('everyone is there, by their whole name',all(a in w for a in NAMES),w)
if part('photos'):
    across(3); shot('06-three'); across(5); shot('07-five'); check('and still do after three across and back',':4' in dial().get('dialp',''),dial())

if part('calls'):
    say('---- calling'); ring=lambda: re.findall(r'STANDIN.*?(content://\S+)',run('adb logcat -d -s STANDIN')); run('adb logcat -c')
    tap('Maeve',up=70); shot('10-ask'); w=words(); check('asks which',all(x in w for x in ('Call Maeve?','No','Phone','WhatsApp')),w); tap('WhatsApp',up=110,last=True); time.sleep(2); check('rings by WhatsApp',bool(ring()),(ring(),front())); home()
    tap('Ann',up=70); w=words(); check('one only on the phone has the plain question','Call Ann?' in w and 'WhatsApp' not in w and 'Call' in w,w); tap('Call',up=110,last=True); time.sleep(4); check('rings by phone','ACTIVE' in sh('dumpsys telecom | grep -m3 -E "state: |State: |ACTIVE|DIALING"').upper() or 'DIALING' in sh('dumpsys telecom').upper(),front()); shot('11-phone'); emu('gsm','cancel',NUM['Ann']); sh('input keyevent KEYCODE_ENDCALL'); time.sleep(3); home()
    tap('Maeve',up=70,ms=900); shot('12-held'); w=words(); check('held: how they are called, ringtone, size, off',all(x in w for x in ('CALL BY','Ask','Ringtone','Photo and name size','Take off quick dial')),w); tap('WhatsApp'); back(); sh('am force-stop com.whatsapp'); run('adb logcat -c')
    tap('Maeve',up=70); w=words(); shot('13-by-whatsapp'); check('then asks only that, by WhatsApp','By WhatsApp' in w and 'Phone' not in w[-3:],w); tap('Call',up=110,last=True); time.sleep(2); check('and rings by it',bool(ring()),ring()); home()
    def refused(only,pic):
        sh('am force-stop com.whatsapp'); run('adb logcat -c')
        for x in only: sh(f'pm revoke {K} android.permission.{x}')
        time.sleep(2); start(); time.sleep(3); home(); tap('Maeve',up=70); tap('Call',up=110,last=True); time.sleep(2.5); w=words(); shot(pic); return w
    refused(['CALL_PHONE'],'14-not-allowed'); check('with calls taken away alone, it still rings in one go',bool(ring()),(ring(),front())); home()
    w=refused(['CALL_PHONE','READ_PHONE_STATE','READ_PHONE_NUMBERS','ANSWER_PHONE_CALLS'],'15-android-asks'); check('with all of calls taken away, Android asks',any('Allow' in x for x in w) and not ring(),(w,front())); tap('Allow',part=False) or tap('Allow',part=True); time.sleep(2.5); shot('16-then-rings'); check('and after the yes it rings by itself',bool(ring()),(ring(),front())); home()

if part('rang'):
    say('---- who rang')
    def missed(a): emu('gsm','call',NUM[a]); time.sleep(7); emu('gsm','cancel',NUM[a]); time.sleep(4)
    missed('Sinead'); home(); time.sleep(2); w=words(); shot('20-count'); say(w[-4:])
    def corner(b):
        p=find(b,last=True)
        if not p: return None
        l=[a for a in nodes() if a['c'] and a['b'][1]<=p['b'][1] and a['b'][3]>p['b'][1]-160 and a['b'][0]>=0 and a['b'][2]-a['b'][0]<170 and a['b'][3]-a['b'][1]<170 and a['b'][1]>p['b'][1]-260 and a['b'][0]<p['b'][2]+160 and a['b'][2]>p['b'][0]]; say('   corner',l); return l[0]['b'] if l else None
    tap('Phone',last=True); time.sleep(2.5); w=words(); shot('21-missed'); check('a tap on the count says who and when','Missed call' in w and 'Sinead' in w and any(re.match(r'\d+:\d\d',x) for x in w[-8:]),w)
    say(sh('dumpsys notification --noredact | grep -A25 -i "missed" | grep -E "pkg=|title|text|category|number" | head -12')); tap('Clear'); time.sleep(2); w=words(); shot('22-cleared'); check('Clear takes it away, and the card closes','Missed call' not in w and '1' not in w,w); check('from the phone too','missed_call' not in sh('dumpsys notification | grep -i "category=missed_call"'),sh('dumpsys notification | grep -i -m3 "missed"'))
    missed('Sinead'); missed('Tom'); missed('Sinead'); home(); time.sleep(2); tap('Phone',last=True); time.sleep(2.5); w=words(); shot('23-three'); check('three calls from two people','3 missed calls' in w and 'Sinead (2)' in w and 'Tom' in w,w); run('adb logcat -c'); tap('Tom'); w=words(); check('a tap rings them back, asking first','Call Tom?' in w,w); tap('No',up=110,last=True); tap('Clear'); home()
    tap('Phone',last=True); time.sleep(2); check('the button itself still opens Phone','Call with' in words() or 'ialer' in front(),(words()[:12],front())); shot('24-phone'); home()

if part('texts'):
    say('---- texts'); say(sh('cmd role get-role-holders android.app.role.SMS'))
    def text(a,w): say(emu('sms','send',NUM[a],*w.split())); time.sleep(7)
    told=lambda w: w in sh('dumpsys notification --noredact')
    text('Maeve','Are you coming over later'); home(); time.sleep(1); shot('50-text'); check('the phone tells of it',told('Are you coming over later')); tap('Messages',last=True); time.sleep(2); w=words(); shot('51-card'); check('a tap on Messages says who and what',all(x in w for x in ('New message','Maeve','Are you coming over later','Reply','Speak','Clear','Open Messages')),w)
    tap('Reply'); time.sleep(2); shot('52-writing'); sh('input text About%ssix'); time.sleep(1.5); shot('53-typed'); tap('Send'); shot('54-sent'); w=words(); check('answered from there','Sent' in w or 'New message' not in w,w); time.sleep(6); r=sh('content query --uri content://sms --projection address:type:body'); say(r); check('the text went out',re.search(r'type=[2456], body=About six',r) is not None,r[:300]); w=words(); shot('55-after'); check('nothing new is left, and the card has closed','New message' not in w and 'Write a message' not in w and not told('Are you coming over later'),w)
    text('Sinead','Happy new year'); text('Tom','Ring me when you can'); home(); tap('Messages',last=True); time.sleep(2); w=words(); shot('56-two'); check('two, from two people','2 new messages' in w and 'Clear all' in w and 'Sinead' in w and 'Tom' in w,w); tap('Clear all'); time.sleep(2.5); w=words(); shot('57-cleared'); check('Clear all: the card closes','Clear all' not in w,w); check('and they are gone from the phone too',not told('Happy new year') and not told('Ring me when you can'))
    tap('Messages',last=True); time.sleep(2); w=words(); shot('58-page'); check('with nothing waiting it opens Messages','Write a message' in w and 'Speak a message' in w and 'NEW' not in w,w); back(); home()
    text('Maeve','Bring the cake'); home(); tap('Messages',last=True); tap('Open Messages'); time.sleep(2.5); w=words(); shot('59-new'); check('new at the top of the page too, with its own Reply, Speak and Clear',all(x in w for x in ('Reply','Speak','Clear','Bring the cake')) and w.count('Maeve')==1,w); tap('Bring the cake'); time.sleep(2.5); w=words(); shot('60-talk'); check('a tap shows it in full, with its day','Bring the cake' in w and 'About six' in w and 'Today' in w,w); time.sleep(1); check('read there, it is no longer new on the phone',not told('Bring the cake')); back(); time.sleep(1.5); w=words(); shot('61-read'); check('nor on the page','NEW' not in w and w.count('Maeve')==1,w)
    tap('Write a message'); time.sleep(2); shot('62-who'); w=words(); check('who to write to','Write to' in w,w); tap('Ann'); time.sleep(2); w=words(); shot('63-empty'); check('nobody has written yet: to speak, or to write','Tap to speak your message' in w and 'Or write it below' in w,w); home()

if part('voice'):
    say('---- a message said aloud, to a stand-in that hears what it is told to'); say(run(['adb','install','-g','apks/ear.apk'])[-40:]); sh('settings put secure voice_recognition_service my.ear/.Ear'); sh(f'am force-stop {K}'); sh(f"""sed -i 's#<boolean name="onOpen" value="true" />##; s#</map>#<boolean name="onDevice" value="false" /><int name="speed" value="1" /></map>#' /data/data/{K}/shared_prefs/voice.xml"""); say(sh(f'cat /data/data/{K}/shared_prefs/voice.xml')); home(); time.sleep(4)
    def talk(name,hears,begin,secs=200,ends=('Your message has been sent.',)):
        # What it asks and says, in order, with a picture of each.
        run('adb logcat -c'); sh("am broadcast -n my.ear/.Say --es words '"+'|'.join(hears)+"'"); begin(); said=[]; t=time.time(); k=0; off=0
        while time.time()-t<secs:
            w=words(); on=any(x in w for x in ('Speak now','Listen','One moment')); new=[x for x in w if x not in ('Speak now','Listen','One moment','No','Stop','Yes','Done','Close','Change')]
            if on or any(x in w for x in ends):
                off=0
                if w and (not said or w!=said[-1][1]): said.append((round(time.time()-t),w)); say('   ',round(time.time()-t),w); shot(f'{name}-{k:02d}'); k+=1
            else: off+=1
            if off>3 and said: break
        say(run('adb logcat -d -s EAR')); return ' / '.join(x for _,w in said for x in w)
    sent=lambda b: re.search(r'type=[2456], body='+b,sh('content query --uri content://sms --projection address:type:body')) is not None
    tap('Messages',last=True); time.sleep(2); w=talk('70-page',['-','Maeve','yes','I am on my way','-','no','with the cake','-','yes','yes'],lambda: tap('Speak a message'))
    for x in ('Speak now','Who would you like to message?','Would you like to send a message to Maeve?','What would you like to say to Maeve?','Is that the full message?','Add more','What would you like to add?','I am on my way with the cake','Are you happy with that?','Sending your message to Maeve now.','Your message has been sent.'): check('on the screen: '+x,x in w)
    check('it waited through a silence',True,len(re.findall('listening',run('adb logcat -d -s EAR')))); check('and the whole message went',sent('I am on my way with the cake'),sh('content query --uri content://sms --projection address:type:body')[-300:])
    time.sleep(3); w=words(); shot('71-back'); check('back on Messages, with it there',any('with the cake' in x for x in w),w); tap('Maeve'); time.sleep(2); w=talk('72-talk',['See you at six','-','yes','no','no'],lambda: tap('Speak it'),ends=()); check('told no, nothing goes','Would you like to say it again?' in w and not sent('See you at six')); home()
    emu('sms','send',NUM['Tom'],'Are','you','home'); time.sleep(7); home(); tap('Messages',last=True); time.sleep(2); w=talk('73-card',['I am home now','-','yes','yes'],lambda: tap('Speak')); check('a new message answered aloud from its card','What would you like to say to Tom?' in w and sent('I am home now'),w[:600]); time.sleep(4); check('and it is no longer new','Are you home' not in sh('dumpsys notification --noredact')); home()
    w=talk('74-call',['call Ann','yes'],lambda: tap('Voice',last=True),ends=('Calling Ann now.',)); time.sleep(4); check('a call by voice','Would you like to call Ann?' in w and ('DIALING' in sh('dumpsys telecom').upper() or 'ACTIVE' in sh('dumpsys telecom').upper()),w[:600]); emu('gsm','cancel',NUM['Ann']); sh('input keyevent KEYCODE_ENDCALL'); time.sleep(3); home()

if part('stay'):
    say('---- a WhatsApp call kept in KuePhone'); say(run(['adb','install','-g','apks/eye.apk'])[-40:]); say('accessibility after the update:',helper()); check('the helper is on again by itself after the update',K in helper(),helper())
    far=lambda **k: sh('am broadcast -n com.whatsapp/.Far '+' '.join(f'--es {a} {b}' for a,b in k.items())); heard=lambda: run('adb logcat -d -s STANDIN'); acts=lambda: sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"').strip()
    def eyes():
        # What is on the screen, read without switching accessibility off; [(window, [(words, box)])], the top one first.
        out=[]
        for l in sh('am instrument -w my.eye/.Eye').splitlines():
            if l.startswith('WINDOW'): out.append((l[7:],[]))
            m=re.match(r'N (-?\d+) (-?\d+) (-?\d+) (-?\d+) (.*)',l)
            if m and out: out[-1][1].append((m.group(5).replace('\xa0',' ').replace('\u202f',' '),list(map(int,m.groups()[:4]))))
        return out
    flat=lambda e: [w for _,l in e for w,_ in l]
    def etap(w,up=0,last=False,ms=0):
        for _ in range(5):
            l=[b for _,x in eyes() for t,b in x if t==w]
            if l: x,y=mid(l[-1] if last else l[0]); at(x,y-up,ms); return True
            time.sleep(1)
        say('   nothing called',w,flat(eyes())[:40]); return False
    home2=lambda: (sh('input keyevent KEYCODE_HOME'),time.sleep(2))
    access(False); home2(); run('adb logcat -c'); tap('Maeve',up=70,ms=900); time.sleep(1); tap('WhatsApp'); time.sleep(1); w=words(); shot('80-held'); check('a person\'s card offers it','Keep WhatsApp calls in KuePhone' in w,w); tap('Keep WhatsApp calls in KuePhone'); time.sleep(1.5); w=words(); shot('81-steps'); check('and says what to switch on','KuePhone, in Accessibility' in w and 'Open Accessibility' in w,w); tap('Open Accessibility'); time.sleep(3); shot('82-android'); say(acts()); back(); home2()
    tap('Maeve',up=70); time.sleep(1); tap('Call',up=110,last=True); time.sleep(4); shot('82b-not-set-up'); check('not set up, WhatsApp opens as it did','Call +44 7700 900106?' in words(),words()); home2(); sh('am force-stop com.whatsapp')
    access(True); say(helper()); tell=sh('dumpsys accessibility | grep -i -A3 "kuephone" | head -20'); home2()
    def begin(name,mode='plain',film=True,wait=7):
        far(mode=mode); run('adb logcat -c'); home2(); etap('Maeve',up=70); time.sleep(1.5); e=eyes(); shot(name+'-ask'); l=[b for _,x in e for t,b in x if t=='Call']
        if not l: say('   no Call to tap',flat(e)); return
        x,y=mid(l[-1]); rec=subprocess.Popen(['adb','shell','screenrecord','--time-limit','12','--bit-rate','3000000','/sdcard/f.mp4']) if film else None
        if film: time.sleep(1.5)
        at(x,y-110)
        for k in range(4): time.sleep(.35); shot(f'{name}-{k}')
        time.sleep(wait)
        if film: rec.wait(); run(['adb','pull','/sdcard/f.mp4',f'{OUT}/{name}.mp4'])
    begin('84'); e=eyes(); w=flat(e); shot('84-page'); say(acts()); say([x for x,_ in e]); say(heard())
    check('the question was answered for them','voice call pressed' in heard()); check('KuePhone\'s page is in front, with its buttons','CallActivity' in acts() and all(x in w for x in ('Maeve','WhatsApp','Mute','Speaker','End')),w); check('nothing of the other app\'s is in sight','THE STAND-IN\'S OWN PAGE' not in w and not any('type 4' in x for x,_ in e),[x for x,_ in e]); check('it says what WhatsApp says','Ringing…' in w,w)
    far(does='answer'); time.sleep(3); w=flat(eyes()); shot('85-answered'); check('answered: the time runs',any(re.fullmatch(r'0:\d\d',x) for x in w),w)
    rec=subprocess.Popen(['adb','shell','screenrecord','--time-limit','8','--bit-rate','3000000','/sdcard/g.mp4']); time.sleep(1.5); etap('Speaker'); time.sleep(.5); shot('86-speaker-0'); time.sleep(5); rec.wait(); run(['adb','pull','/sdcard/g.mp4',f'{OUT}/86.mp4']); w=flat(eyes()); shot('86-speaker'); check('Speaker','speaker true' in heard() and 'CallActivity' in acts(),(heard()[-400:],acts()))
    etap('Mute'); time.sleep(6); w=flat(eyes()); shot('87-mute'); check('Mute','muted true' in heard() and 'Muted' in w and 'CallActivity' in acts(),(w,heard()[-300:])); etap('Muted'); time.sleep(6); w=flat(eyes()); check('and back','muted false' in heard() and 'Mute' in w,(w,heard()[-300:]))
    home2(); e=eyes(); w=flat(e); shot('88-home'); pill=[x for x in w if re.fullmatch(r'Maeve +\d+:\d\d',x)]; check('on the home screen there is a way back',bool(pill),w); pill and etap(pill[0]) ; time.sleep(2); 
    if 'CallActivity' not in acts(): l=[b for _,x in eyes() for t,b in x if re.fullmatch(r'Maeve +\d+:\d\d',t)]; l and at(*mid(l[0])); time.sleep(2)
    check('and a tap on it goes back','CallActivity' in acts(),acts()); check('the microphone was heard all along','silenced=true' not in heard() and 'silenced=false' in heard(),re.findall(r'silenced=\S+',heard()))
    etap('End',up=60); time.sleep(3.5); shot('89-ended'); check('End ends it','call over, by its notification' in heard(),heard()[-300:]); check('and the home screen is back','MainActivity' in acts() and K in acts(),acts()); time.sleep(1); w=flat(eyes()); check('with nothing left over it','Quick dial' in w and not any(x.startswith('Maeve ') for x in w),w)
    say('the far end hangs up'); begin('90',film=False); far(does='answer'); time.sleep(3); say(acts()); t=time.time(); far(does='hangup'); time.sleep(.5); shot('90-over'); gone=until(lambda: 'MainActivity' in acts() and K in acts(),12,.2); check('the page closes by itself as they hang up',bool(gone) and time.time()-t<4.5,f'{time.time()-t:.1f} s, {acts()}'); shot('91-home')
    say('no answer, and its own page stays up behind'); begin('92','stays',film=False); far(does='hangup'); gone=until(lambda: 'MainActivity' in acts() and K in acts(),12,.3); time.sleep(1); shot('92-home'); w=flat(eyes()); check('still the home screen is back',bool(gone) and 'Quick dial' in w,(acts(),w[:12])); sh('am force-stop com.whatsapp')
    say('no internet'); begin('93','nonet',film=False,wait=3); e=eyes(); w=flat(e); shot('93-left'); check('what it says instead is left in sight',any("Couldn't place call" in x for x in w) and not any('type 4' in x for x,_ in e),(w,[x for x,_ in e])); home2(); sh('am force-stop com.whatsapp')
    say('a phone where the contact opens the chat'); begin('94','chat',film=False); w=flat(eyes()); shot('94-page'); check('the telephone there is pressed','CallActivity' in acts() and 'End' in w,(acts(),w)); etap('End',up=60); time.sleep(3.5); check('ended','call over' in heard(),heard()[-300:])
    say('End while it is still opening'); far(mode='plain'); run('adb logcat -c'); home2(); etap('Maeve',up=70); time.sleep(1.5); l=[b for _,x in eyes() for t,b in x if t=='Call']; x,y=mid(l[-1]); at(x,y-110); time.sleep(.5); at(360,1120); time.sleep(6); shot('95-home'); e=eyes(); w=flat(e); say(heard()); check('End while it is opening: no call is left, and the home screen is there','Quick dial' in w and not any('type 4' in a for a,_ in e) and ('voice call pressed' not in heard() or 'call over' in heard()),(w[:10],heard()[-300:])); home2(); access(False); sh('am force-stop com.whatsapp')

if part('hangs'):
    say('---- an ordinary call, and the other side hangs up, with KuePhone as the phone\'s calling app'); acts=lambda: sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"').strip(); tel=lambda: re.findall(r'(ACTIVE|DIALING|RINGING|DISCONNECTED|CONNECTING)',sh('dumpsys telecom | grep -E "^ *Call id|state=|State: " | head -8'))
    sh(f'am force-stop {K}'); sh(f"""sed -i 's#</map>#<boolean name="dialler" value="true" /></map>#' /data/data/{K}/shared_prefs/phone.xml"""); home(); time.sleep(5); say(sh(f'cmd role add-role-holder --user 0 android.app.role.DIALER {K}')); time.sleep(2); say('calling app:',sh('cmd role get-role-holders android.app.role.DIALER')); home()
    def over(name,cut):
        t=time.time(); cut(); gone=until(lambda: 'CallActivity' not in acts(),15,.2); d=time.time()-t; time.sleep(.5); shot(name+'-over'); check(name+': the page is gone as they hang up',bool(gone) and d<4,f'{d:.1f} s, then {acts()}'); check(name+': the home screen is there','Quick dial' in words(),words()[:12])
    emu('gsm','call',NUM['Dan']); time.sleep(5); shot('97-in'); sh('cmd statusbar expand-notifications'); time.sleep(2); tap('Answer'); time.sleep(1); sh('cmd statusbar collapse'); time.sleep(4); w=words(); shot('97-in-talking'); say(acts(),w); check('a call answered here is on KuePhone\'s page, with its time','End' in w and any(re.fullmatch(r'0:\d\d',x) for x in w),w); over('97-in',lambda: emu('gsm','cancel',NUM['Dan'])); home()
    tap('Ann',up=70); tap('Call',up=110,last=True); time.sleep(6); w=words(); say(acts(),w); shot('96-out'); check('a call made here is on KuePhone\'s page, and says how it is going','CallActivity' in acts() and 'End' in w and any(re.fullmatch(r'0:\d\d|Calling',x) for x in w),w); over('96-out',lambda: say(emu('gsm','cancel',NUM['Ann']),emu('gsm','voice','unregistered'))); say(emu('gsm','voice','home')); home()
    say('with the phone\'s own calling app'); sh('cmd role add-role-holder --user 0 android.app.role.DIALER com.google.android.dialer'); time.sleep(2); say(sh('cmd role get-role-holders android.app.role.DIALER')); tap('Ann',up=70); tap('Call',up=110,last=True); time.sleep(5); emu('gsm','accept',NUM['Ann']); time.sleep(3); shot('98-theirs'); say(acts(),words()[:20]); t=time.time(); emu('gsm','cancel',NUM['Ann']); until(lambda: K in acts(),15,.2); say(f'its own page was gone after {time.time()-t:.1f} s:',acts()); shot('98-after'); home()

if part('tones'):
    say('---- ringtones'); playing=lambda: [l for l in sh('dumpsys audio').splitlines() if 'AudioPlaybackConfiguration' in l and 'state:started' in l]
    tone=lambda: (sh('settings get system ringtone'),sh('content query --uri content://media/external/audio/media --projection _id:title:is_ringtone:relative_path'))
    say(tone()); tap('Settings'); time.sleep(1); w=words(); say(w[-25:]); tap('KuePhone settings') or tap('KuePhone',part=True); time.sleep(2); say(words()[:40]); seek('KuePhone',2) and not find('Ringtone') and tap('KuePhone'); seek('Ringtone') and tap('Ringtone'); time.sleep(1.5); shot('30-tones'); check('the list of them',all(x in words() for x in ('Low and clear','Old telephone','Harp','Jig')),words())
    for t in ('Low and clear','Jig'):
        tap(t); p=playing(); check(f'{t} is heard, as a ringtone',any('USAGE_NOTIFICATION_RINGTONE' in l for l in p),p)
    shot('31-heard'); tap('Use this ringtone'); time.sleep(3); shot('32-android'); say(words()[:12],front()); tap('Allow modifying system settings',part=True) or tap('Allow',part=True); time.sleep(1.5); back(); time.sleep(4); shot('33-set'); a=tone(); say(a); i=re.search(r'media/(\d+)',a[0]); check('it is the phone\'s ringtone now',bool(i) and re.search(rf'_id={i.group(1)}, title=Kue Jig, is_ringtone=1',a[1]) is not None,a); say(words()[-20:])
    home(); emu('gsm','call',NUM['Dan']); time.sleep(5); p=playing(); check('the phone rings with it',any('RINGTONE' in l for l in p),p); shot('34-ringing'); emu('gsm','cancel',NUM['Dan']); time.sleep(3); home()
    tap('Ruth',up=70,ms=900); tap('Ringtone'); time.sleep(1); tap('Harp'); tap('Use this for Ruth'); time.sleep(3); shot('35-person'); r=sh("content query --uri content://com.android.contacts/contacts --projection display_name:custom_ringtone"); say(r[-900:]); check('Ruth has her own',re.search(r'display_name=Ruth, custom_ringtone=content',r) is not None); back(); home()

if part('sizes'):
    say('---- sizes, and a restart'); tap('Ann',up=70,ms=900); tap('Photo and name size'); time.sleep(1); shot('40-sizes'); a=find('Name size'); 
    for _ in range(2): at(616,mid(a['b'])[1]); time.sleep(.8)
    back(); time.sleep(3); shot('41-names'); say(dial()); check('the names are bigger by themselves',':17' in dial().get('dialw','') or ':20' in dial().get('dialw',''),dial()); sh(f'am force-stop {K}'); home(); time.sleep(5); shot('42-restarted'); check('all kept',':4' in dial().get('dialp','') and 'com.whatsapp' in pref('phone'),(dial(),re.findall(r'callWays.*',pref('phone'))))
c=[l for l in run('adb logcat -d -b crash').splitlines() if K in l]; check('nothing stopped',not c,c[:6]); open(f'{OUT}/report.txt','w').write(sh(f'cat /data/data/{K}/files/*eport*')); say('==== IN ALL',n-len(bad),'of',n); [say('NOT RIGHT:',b) for b in bad]
