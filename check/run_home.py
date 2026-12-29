# run_home.py: every way KueTV can lose its place as the TV's home screen, on a real Google TV: what comes up afterwards.
import sys; sys.path.insert(0,'check')
from gtv import *
prov=subprocess.Popen(['python3','check/prov.py'],stdout=open(OUT+'/prov.txt','w'),stderr=subprocess.STDOUT); time.sleep(8)
say('image',sh('getprop ro.build.fingerprint'),'| api',sh('getprop ro.build.version.sdk')); sh('settings put system screen_off_timeout 2147483647; svc power stayon false; logcat -G 8M')
def fresh(known=True):
    sh('settings delete global kuetv_switched_off_homes; settings delete secure enabled_accessibility_services'); sh(f'pm enable {X}'); run(['adb','uninstall',P]); say('install',run(['adb','install','-r','-g','srv/9000/KueTV.apk'],400)[-60:].replace('\n',' '))
    start(); time.sleep(12)
    for k,v in dict(server='http://10.0.2.2:8300',user='u',**{'pass':'p'}).items(): do('pref',file='account',key=k,value=v,type='string')
    do('pref',file='free',key='list',value='http://10.0.2.2:8300/free.m3u',type='string'); time.sleep(2)
    if known: say('a key the TV knows:',key())
    sh('am force-stop '+P); time.sleep(1); start(); time.sleep(25)
def make_home(asked=False):
    do('home on'); t=trust(20) if asked else None; a=said('home on',60); time.sleep(3); say('made the home screen'+(f' (the TV asked after {t} s)' if asked else ''),':',a)
def tidy(): kue(); say('   ',state())
def to_exit():
    """Exit by the remote: Home, Back lands on it, OK, and OK on the card"""
    press('HOME',1,14); press('DPAD_DOWN',1,.5); press('BACK',1,2.5); shot('exit-back',640); press('DPAD_CENTER',1,2.5); shot('exit-card',960); press('DPAD_CENTER',1,9); shot('exit-out',640)
def google(): return front().startswith('launcherx') or 'MinuteMaid' in front()
def the_end():
    say('=== done:',sum(1 for r in RES if r[0]),'of',len(RES),'as they should be'); [say('  not so:',n) for ok,n in RES if not ok]; keep(); prov.kill(); say('stopped by itself:',crashes())
if __name__=='__main__':
    fresh(); shot('kue-home',960); do('trust'); say('would the TV let KueTV in unasked:',said('trust',15)); make_home(); check('made the home screen',home()=='kuetv'); tidy()
    if home()!='kuetv': say('=== stopped: the trial itself went wrong'); the_end(); sys.exit()
    press('HOME',1,4); check('Home goes to KueTV',is_kue())
    say('=== 1. nothing wrong with it: standby, restart'); g=standby(); check('1 standby and on: KueTV',is_kue(),f'{g} s'); tidy(); g=restart(); check('1 a restart: KueTV',is_kue(),f'{g} s'); shot('1-restart',640); tidy()
    say('=== 2. Google TV\'s home app is updated with the TV on and KueTV in front'); say('update:',update_gtv()); time.sleep(20); check('2 KueTV is still the home screen',home()=='kuetv'); tidy()
    press('HOME',1,6); check('2 Home goes to KueTV',is_kue()); shot('2-home',640); g=standby(); check('2 standby and on: KueTV',is_kue(),f'{g} s'); shot('2-on',640); tidy(); g=restart(); check('2 a restart: KueTV',is_kue(),f'{g} s'); shot('2-restart',640); tidy()
    say('=== 3. Google TV\'s home app is updated in standby'); fresh(); make_home(); check('3 made the home screen',home()=='kuetv'); kue()
    g=standby(25,before=lambda: say('update in standby:',update_gtv())); check('3 standby and on: KueTV',is_kue(),f'{g} s'); shot('3-on',640); tidy(); press('HOME',1,6); check('3 Home goes to KueTV',is_kue()); tidy()
    say('=== 4. updated, then a restart straight away'); fresh(); make_home(); say('update:',update_gtv()); g=restart(); check('4 a restart: KueTV',is_kue(),f'{g} s'); shot('4-restart',640); time.sleep(15); tidy(); press('HOME',1,6); check('4 Home goes to KueTV',is_kue()); g=standby(); check('4 standby and on: KueTV',is_kue(),f'{g} s'); tidy()
    say('=== 5. Exit, to the TV\'s own home screen'); fresh(); make_home(); to_exit(); check('5 Exit leads to Google TV',google()); tidy()
    press('HOME',1,5); check('5 and its Home button is Google TV\'s',google()); time.sleep(20); check('5 it stays Google TV\'s',google() and home()=='launcherx'); g=standby(); check('5 standby and on: KueTV',is_kue(),f'{g} s'); check('5 KueTV is the home screen again',home()=='kuetv'); shot('5-on',640); tidy(); press('HOME',1,6); check('5 Home goes to KueTV',is_kue()); g=restart(); check('5 a restart: KueTV',is_kue(),f'{g} s'); shot('5-restart',640); tidy()
    say('=== 6. Exit, KueTV closed by the TV meanwhile'); to_exit(); check('6 Exit leads to Google TV',google()); press('HOME',1,3); say('KueTV running:',sh('pidof '+P) or 'no'); sh('am kill '+P); time.sleep(3); say('after the TV cleared what it could, KueTV running:',sh('pidof '+P) or 'no'); g=standby(); check('6 standby and on: KueTV',is_kue(),f'{g} s'); tidy()
    say('=== 6b. Exit, a restart'); start(); time.sleep(8); to_exit(); check('6b Exit leads to Google TV',google()); g=restart(60); check('6b a restart: KueTV',is_kue(),f'{g} s'); time.sleep(10); check('6b KueTV is the home screen again',home()=='kuetv'); tidy()
    say('=== 6c. Exit, KueTV opened from Google TV'); start(); time.sleep(8); to_exit(); check('6c Exit leads to Google TV',google()); start(); time.sleep(12); check('6c KueTV opened: in front',is_kue()); check('6c and the home screen again',home()=='kuetv'); tidy(); press('HOME',1,5); check('6c Home goes to KueTV',is_kue())
    say('=== 7. KueTV itself updated'); fresh(); make_home(); say('update:',run(['adb','install','-r','-g','srv/9001/KueTV.apk'],400)[-40:].replace('\n',' ')); time.sleep(12); press('HOME',1,5); check('7 Home goes to KueTV',is_kue()); g=standby(); check('7 standby and on: KueTV',is_kue(),f'{g} s'); tidy()
    say('=== 8. a TV that would ask first'); fresh(False); make_home(True); check('8 made the home screen',home()=='kuetv'); say('update:',update_gtv()); time.sleep(12); shot('8-asks',960); press('HOME',1,6); kue(); say('Home: in front',front()); g=standby(); check('8 standby and on: KueTV',is_kue(),f'{g} s'); time.sleep(5); shot('8-on',960); check('8 the TV\'s own question didn\'t come up unasked','UsbDebugging' not in front()); tidy()
    press('DPAD_CENTER',1,1); t=trust(20); time.sleep(6); shot('8-yes',960); check('8 OK on KueTV\'s question makes it the home screen',home()=='kuetv',f'the TV asked after {t} s'); tidy(); press('HOME',1,5); check('8 Home goes to KueTV',is_kue())
    say('=== 9. given back in Settings: for good'); fresh(); make_home(); do('home off'); say(said('home off',60)); time.sleep(5); check('9 Google TV is the home screen',home()=='launcherx'); press('HOME',1,5); check('9 Home goes to Google TV',google()); standby(); check('9 standby and on: not KueTV',not is_kue()); restart(); check('9 a restart: not KueTV',not is_kue()); tidy()
    the_end()
