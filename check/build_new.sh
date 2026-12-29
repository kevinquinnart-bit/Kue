#!/bin/bash
# v2026.12.28
# build.sh APP NAME: the app's own tests and its own build as published, then the versions for the pretend phone: 8999 from the code on
# the download now, 9000 and 9001 from the new code.
set -e
last() { r=$?; echo "=====TOLD====="; grep -E "FAILED|tests run" $R/out/$app/test.txt | head -30; [ $r = 0 ] || { grep -hE "^e: |went wrong|error:" -A4 $R/out/$app/test.txt $R/out/$app/build.txt | cut -c1-400 | head -40; echo ----; true; }; tail -25 $R/out/$app/build.txt | cut -c1-300; }
trap last EXIT
app=$1; N=$2; R=$PWD; out=$R/out/$app; mkdir -p $out $R/apk/new
mkdir -p ~/.gradle/init.d
cat > ~/.gradle/init.d/mirror.gradle <<'X'
def swap = { r -> if (r instanceof MavenArtifactRepository && r.url.toString().contains('repo.maven.apache.org')) r.url = uri('https://maven-central.storage-download.googleapis.com/maven2/') }
beforeSettings { s -> s.pluginManagement.repositories.all(swap); s.dependencyResolutionManagement.repositories.all(swap) }
allprojects { buildscript.repositories.all(swap); repositories.all(swap) }
X
key() { # a key of the trial's own, the same for every version of the app
  python3 - "$1" <<'P'
import re,sys,subprocess,os
d=sys.argv[1]; t=open(d+'/app/build.gradle.kts').read()
g=lambda k: re.search(k+r' = (?:file\()?"([^"]+)"',t).group(1)
f=d+'/app/'+g('storeFile'); k='/tmp/trial.jks'
if not os.path.exists(k): subprocess.run(['keytool','-genkeypair','-keystore',k,'-storepass',g('storePassword'),'-keypass',g('keyPassword'),'-alias',g('keyAlias'),'-keyalg','RSA','-dname','CN=trial','-validity','30'],check=True)
open(f,'wb').write(open(k,'rb').read())
P
}
step() { python3 -c "import yaml,sys; y=yaml.safe_load(open(sys.argv[1])); print([s['run'] for s in y['jobs']['build']['steps'] if s.get('name')==sys.argv[2]][0])" "$1" "$2"; }
wf() { ls $1/.github/workflows/$app.yml 2>/dev/null || ls $1/.github/workflows/build.yml; }
# The new code exactly as it would be published, with its tests
key new/$app; cd new/$app; W=$(wf $R/new/$app); step $W Test > /tmp/test.sh; step $W Build > /tmp/build.sh; chmod +x gradlew
export VERSION_NAME=0.9.9000 VERSION_CODE=9000
bash -e /tmp/test.sh > $out/test.txt 2>&1 && echo "TESTS PASS" >> $out/test.txt || echo "TESTS FAILED" >> $out/test.txt
python3 - >> $out/test.txt <<'P' || true
import glob, xml.etree.ElementTree as ET
n=bad=0
for f in glob.glob('app/build/test-results/*/*.xml'):
    r=ET.parse(f).getroot(); n+=int(r.get('tests')); bad+=int(r.get('failures'))+int(r.get('errors'))
    for c in r.iter('testcase'):
        for x in list(c.findall('failure'))+list(c.findall('error')): print('FAILED',c.get('classname'),c.get('name'),(x.get('message') or '')[:600])
print('tests run',n,'failed',bad)
P
bash -e /tmp/build.sh > $out/build.txt 2>&1 || { echo "BUILD FAILED" >> $out/build.txt; grep -hE "^e: |What went wrong" -A3 build.log 2>/dev/null | head -60 >> $out/build.txt; tail -c 6000 build.log >> $out/build.txt 2>/dev/null || true; exit 1; }
echo "BUILT AS PUBLISHED" >> $out/build.txt; ls -l dist >> $out/build.txt
(grep -E "^w: " build.log $out/build.txt 2>/dev/null | grep -E "KueUpdate|UpdateOffer|Updates.kt|MainActivity|KueUpdateTest" | head -20) >> $out/build.txt || true
# What the phone's version says it may do, and the store's
A=$(ls -d $ANDROID_HOME/build-tools/* | tail -1)/aapt2; $A dump permissions dist/$N.apk | grep -E "INSTALL|UPDATE_PACK" >> $out/build.txt || true
m=$(find app/build/intermediates -path '*play*elease*' -name AndroidManifest.xml | grep -i merged | head -1); echo "store's manifest: $m: $(grep -c 'REQUEST_INSTALL\|UPDATE_PACKAGES' "$m" 2>/dev/null) of those permissions, UpdateReceiver $(grep -c 'UpdateReceiver' "$m" 2>/dev/null)" >> $out/build.txt || true
mkdir -p $R/apk/new; if [ -f dist/$N.apk ]; then cp dist/$N.apk $R/apk/new/$app.apk; else cp dist/*.apk $R/apk/new/$app.apk; fi
[ -f dist/$N.dm ] && cp dist/$N.dm $R/apk/new/$app.dm
ls -l $R/apk/new >> $out/build.txt
mkdir -p $out/map; find app/build/outputs/mapping -name 'usage.txt' -path '*irect*' -o -name 'usage.txt' -path '*elease*' | head -1 | xargs -I{} sh -c 'grep -c . {} > '$out'/map/usage-lines.txt; grep -E "^(art\.kquinn|com\.google\.gson)" {} | head -200 > '$out'/map/usage-kue.txt; awk "/^[^ ]/{k=/^art.kquinn/} k" {} | head -1500 > '$out'/map/usage-own.txt' || true
find app/build -name missing_rules.txt -exec cat {} \; > $out/map/missing.txt 2>/dev/null || true
