#!/bin/bash
# Servidor dedicado de desenvolvimento, console lido de mp.fifo
cd /home/user/Aetherfall/mods/living-world-engine
exec ./gradlew :lwe-neoforge:runServer --console=plain < <(tail -f /tmp/claude-0/s/906593764380/scratchpad/mp.fifo) > /tmp/claude-0/s/906593764380/scratchpad/mp-server.log 2>&1
