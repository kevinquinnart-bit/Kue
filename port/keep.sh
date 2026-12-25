#!/bin/bash
# v2026.12.25
# keep.sh: puts what is in report/$APP on the ios-report branch, for the app $APP called $NAME.
[ -n "$(ls "report/$APP" 2>/dev/null)" ] || exit 0
for turn in 1 2 3 4 5; do
  rm -rf page
  git clone -q --depth 1 -b ios-report "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY" page || {
    rm -rf page && git init -q page && cd page && git checkout -q -b ios-report
    git remote add origin "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY" && cd ..; }
  (cd page && git config user.name Kue && git config user.email kue@kue.invalid
   git rev-parse -q --verify HEAD > /dev/null || git commit -q --allow-empty -m "Pictures of the iPhone apps, a fresh start"
   [ -f "../report/$APP/checks.txt" ] && find "$APP" -type f ! -name device.txt -delete 2>/dev/null; mkdir -p "$APP" && cp -R "../report/$APP/." "$APP/" && python3 ../port/pictures.py . && git add -A && git commit -qm "$NAME on a simulated iPhone" && git push -q origin ios-report) && exit 0
  sleep $((turn * 7))
done
