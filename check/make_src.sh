cd "$(dirname "$0")"; mkdir -p src; cd src
V="-f lavfi -i testsrc2=s=1280x720:r=25 -f lavfi -i sine=440:r=48000 -f lavfi -i sine=880:r=48000"
ffmpeg -y -loglevel error $V -t 90 -map 0 -map 1 -c:v libx264 -preset ultrafast -g 50 -b:v 2M -pix_fmt yuv420p -c:a mp2 -metadata:s:a:0 language=eng -f mpegts h264.ts
ffmpeg -y -loglevel error -f lavfi -i testsrc2=s=720x576:r=25 -f lavfi -i sine=440:r=48000 -t 60 -map 0 -map 1 -c:v mpeg2video -flags +ildct+ilme -top 1 -b:v 3M -pix_fmt yuv420p -c:a ac3 -f mpegts mpeg2.ts
ffmpeg -y -loglevel error -f lavfi -i testsrc2=s=1280x720:r=25 -f lavfi -i sine=440:r=48000 -t 40 -c:v libx265 -x265-params log-level=error -preset ultrafast -pix_fmt yuv420p -c:a aac -f mpegts hevc.ts
ffmpeg -y -loglevel error $V -t 60 -map 0 -map 1 -map 2 -c:v libx264 -preset ultrafast -g 100 -b:v 2M -pix_fmt yuv420p -c:a mp2 -metadata:s:a:0 language=fre -metadata:s:a:1 language=eng -f mpegts two.ts
dd if=h264.ts of=mid.ts bs=188 skip=3000 2>/dev/null; ls -l
