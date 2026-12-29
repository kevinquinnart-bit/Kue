# run_keys.py: whether a test TV can be made to remember "Always allow", and be reached as root
import sys; sys.path.insert(0,'check')
from lib import *
say('image',sh('getprop ro.build.fingerprint'),'| type',sh('getprop ro.build.type'),'| abis',sh('getprop ro.product.cpu.abilist'),'| secure',sh('getprop ro.adb.secure'))
say('as shell:',sh('id'),'|',sh('ls -laZ /data/misc/adb/ 2>&1').replace('\n',' ; '))
say('write:',sh('echo "# x" >> /data/misc/adb/adb_keys; echo $?; chmod 0666 /data/misc/adb/adb_keys; echo $?; ls -laZ /data/misc/adb/adb_keys').replace('\n',' ; '))
say('allowed time:',sh('settings get global adb_allowed_connection_time'))
say('root:',run('adb root')); time.sleep(6); run('adb wait-for-device'); say('as',sh('id')[:60],'|',sh('ls -laZ /data/misc/adb/ 2>&1').replace('\n',' ; '))
say('homes:',sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME').replace('\n',' ; ')); shot('home',640)
say(sh('getprop | grep -iE "adb|qemu" ').replace('\n',' ')[:900])
