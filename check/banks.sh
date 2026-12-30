#!/bin/bash
# v2026.12.30
# banks.sh OUT: the made-up bank apps, each under the name Android knows the real one by, built with the SDK's own tools
set -e
out=$PWD/$1; here="$(cd "$(dirname "$0")" && pwd)"; mkdir -p "$out"; w=$(mktemp -d); cd "$w"
B=$(ls -d $ANDROID_HOME/build-tools/* | tail -1); J=$(ls -d $ANDROID_HOME/platforms/android-3[5-9]* | tail -1)/android.jar
mkdir c; javac -nowarn --release 11 -cp "$J" -d c "$here/Bank.java"; $B/d8 --min-api 26 --lib "$J" --output . $(find c -name '*.class')
keytool -genkeypair -keystore k.jks -storepass password -keypass password -alias k -keyalg RSA -dname CN=trial -validity 30 2>/dev/null
while IFS='|' read -r app name colour; do
  mkdir -p res/drawable; python3 - "$name" "$colour" <<'P'
import sys
from PIL import Image, ImageDraw
im = Image.new('RGBA', (192, 192)); d = ImageDraw.Draw(im); d.rounded_rectangle((0, 0, 191, 191), 48, fill=sys.argv[2])
d.text((96, 96), sys.argv[1][0], fill='white', font_size=110, anchor='mm'); im.save('res/drawable/icon.png')
P
  mail=; case $app in *.mail) mail='<intent-filter><action android:name="android.intent.action.SENDTO"/><category android:name="android.intent.category.DEFAULT"/><data android:scheme="mailto"/></intent-filter>';; esac
  cat > AndroidManifest.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$app" android:versionCode="1" android:versionName="1">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34"/><uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
<queries><package android:name="art.kquinn.kuemoney"/></queries>
<application android:label="$name" android:icon="@drawable/icon">
<activity android:name="bank.Bank" android:exported="true" android:theme="@android:style/Theme.Translucent.NoTitleBar"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>$mail</activity>
<receiver android:name="bank.Bank\$Say" android:exported="true"/>
<provider android:name="bank.Bank\$Files" android:authorities="$app.files" android:exported="false" android:grantUriPermissions="true"/>
</application></manifest>
X
  $B/aapt2 compile --dir res -o r.zip; $B/aapt2 link -I "$J" --manifest AndroidManifest.xml -o a.apk r.zip; zip -qj a.apk classes.dex
  $B/zipalign -f 4 a.apk b.apk; $B/apksigner sign --ks k.jks --ks-pass pass:password --out "$out/$app.apk" b.apk; rm -f "$out"/*.idsig
done < "$here/banks.txt"
ls -l "$out"
