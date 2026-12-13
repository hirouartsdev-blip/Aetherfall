#!/bin/bash
# Cliente real (Xvfb + Mesa) entrando no servidor de teste com um roteiro.
cd /home/user/Aetherfall/mods/living-world-engine
DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 exec ./gradlew :lwe-neoforge:runClient -PlweJoin=localhost:25565 -PlweUser=$1 -PlweClientDir=$2 \
  -PlwePreview=/tmp/claude-0/s/906593764380/scratchpad/mp-$3.txt --console=plain > /tmp/claude-0/s/906593764380/scratchpad/mp-$3.log 2>&1
