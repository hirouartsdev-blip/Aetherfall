#!/bin/bash
# Grava a tela do cliente de teste (Xvfb :99) entre os prints rec-start e o fim do cliente.
S=/tmp/claude-0/s/906593764380/scratchpad
LOG=$S/preview-video.log
cd /home/user/Aetherfall/mods/living-world-engine
rm -f lwe-neoforge/run-client/screenshots/rec-*.png $S/batalha-raw.mp4
DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 timeout 3300 ./gradlew :lwe-neoforge:runClient -PlwePreview=$S/preview-video.txt --console=plain > $LOG 2>&1 &
GP=$!
until grep -q 'rec-start' $LOG 2>/dev/null || ! kill -0 $GP 2>/dev/null; do sleep 2; done
ffmpeg -loglevel error -y -f x11grab -video_size 1280x720 -framerate 12 -i :99 -c:v libx264 -preset veryfast -crf 24 -pix_fmt yuv420p $S/batalha-raw.mp4 &
FP=$!
until grep -q 'rec-end' $LOG 2>/dev/null || ! kill -0 $GP 2>/dev/null; do sleep 2; done
kill -INT $FP; wait $FP
wait $GP
ls -la $S/batalha-raw.mp4
grep -E 'Nave 1[67] \[|assume o timão|died|explodiu|virou destroço|perdeu toda' $LOG | sed -E 's/.*\[CHAT\] //; s/timão no mundo em [^·]*· //; s/combustível [^·]*· //' | cut -c1-260
