#!/bin/bash
# Roda o cliente com um roteiro de prévia e espera terminar.
cd /home/user/Aetherfall/mods/living-world-engine
L=/tmp/claude-0/s/906593764380/scratchpad/client.log
DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 timeout 900 ./gradlew :lwe-neoforge:runClient -PlwePreview=$1 --console=plain > $L 2>&1
echo "saiu $?"
grep -E 'Prévia: Saved|ERROR|Exception|Crash' $L | grep -vE 'Yggdrasil|SoundSystem|minecraftservices|sessionserver|OpenAL' | tail -n 8 | cut -c1-200
