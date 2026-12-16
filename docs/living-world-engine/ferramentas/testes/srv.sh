#!/bin/bash
# Controle do servidor de teste (mundo lwe-teste). Uso: srv.sh start|stop|cmd "<comando>" [padrão-de-espera]
D=/tmp/claude-0/s/906593764380/scratchpad/server/run
cd "$D" || exit 1
case "$1" in
  start)
    [ -f java.pid ] && kill -0 "$(cat java.pid)" 2>/dev/null && { echo "já rodando"; exit 0; }
    [ -p console.in ] || mkfifo console.in
    [ -f keeper.pid ] && kill -0 "$(cat keeper.pid)" 2>/dev/null || { sleep infinity > console.in & echo $! > keeper.pid; }
    rm -f server-dt.log
    java @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.268/unix_args.txt nogui < console.in > server-dt.log 2>&1 &
    echo $! > java.pid
    until grep -qaE 'Done \(|seconds to load|Crash|Failed to start' server-dt.log 2>/dev/null; do
      kill -0 "$(cat java.pid)" 2>/dev/null || { echo "morreu"; tail -20 server-dt.log; exit 1; }
      sleep 3
    done
    sed 's/\x1b\[[0-9;]*m//g' server-dt.log | grep -aE 'Done \(|Living World' | cut -c1-200 ;;
  stop)
    [ -f java.pid ] || exit 0
    kill -0 "$(cat java.pid)" 2>/dev/null || { rm -f java.pid; echo "já parado"; exit 0; }
    timeout 10 bash -c 'echo stop > console.in'
    while kill -0 "$(cat java.pid)" 2>/dev/null; do sleep 2; done
    rm -f java.pid; echo parado ;;
  cmd)
    L=$(wc -l < server-dt.log)
    echo "$2" > console.in
    pat="${3:-.}"
    for i in $(seq 1 120); do tail -n +$((L+1)) server-dt.log | grep -aqE "$pat" && break; sleep 1; done
    sleep 1
    tail -n +$((L+1)) server-dt.log | sed 's/\x1b\[[0-9;]*m//g' | grep -aE 'MinecraftServer|LivingWorld|ERROR' | cut -c1-1200 ;;
esac
