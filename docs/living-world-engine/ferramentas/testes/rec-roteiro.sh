#!/bin/bash
# Grava o Xvfb :99 entre os prints rec-start e rec-end do log do cliente. Uso: rec.sh <log> <saida.mp4>
LOG=$1; OUT=$2
until grep -aq 'rec-start' $LOG 2>/dev/null; do sleep 1; done
ffmpeg -loglevel error -y -f x11grab -video_size 1280x720 -framerate 12 -i :99 -c:v libx264 -preset veryfast -crf 24 -pix_fmt yuv420p $OUT &
FP=$!
until grep -aq 'rec-end' $LOG 2>/dev/null; do sleep 1; done
kill -INT $FP; wait $FP; ls -la $OUT
