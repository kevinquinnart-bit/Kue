#!/bin/bash
# A phone beside the TV that is already on.
S=$ANDROID_HOME/cmdline-tools/latest/bin; API=${API:-34}; I="system-images;android-$API;google_apis;x86_64"
yes | $S/sdkmanager "$I" > /dev/null 2>&1
echo no | $S/avdmanager create avd -f -n phone -k "$I" -d pixel_4 > /dev/null 2>&1
nohup $ANDROID_HOME/emulator/emulator -avd phone -port 5556 -memory 2560 -no-snapshot-save -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim > /tmp/phone.txt 2>&1 &
adb -s emulator-5556 wait-for-device; for i in $(seq 1 100); do [ "$(adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done; sleep 15
python3 check/run.py out || true
