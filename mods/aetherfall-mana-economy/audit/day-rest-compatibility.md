# Auditoria de descanso e compatibilidade de sono

Esta inspeção usa os JARs locais instalados e não modifica dependências ou o perfil. As verificações executadas ficam em `runtime-day-rest-tests.json`; este documento registra os contratos encontrados no bytecode.

## Comforts 9.0.5

- JAR: `comforts-neoforge-9.0.5+1.21.1.jar`.
- `MixinServerSleepStatus` associa o `SleepStatus` real ao `ServerLevel` no final do construtor. Um `new SleepStatus()` isolado não recebe esse contexto e falha em `MixinSleepStatus.comforts$sleepersNeeded`. A fixture foi corrigida para usar o objeto real de `ServerLevel.sleepStatus`, restaurando a lista de jogadores no `finally`; a produção não foi adaptada à fixture artificial.
- `BaseComfortsBlock.trySleep(ServerPlayer,BlockPos,boolean)` implementa validações próprias e chama `ServerPlayer.startSleeping` diretamente. Portanto, testar somente `player.startSleepInBed` sobre um bloco do Comforts não prova sua interação real. `ComfortsDayRestMixin` envolve a rota própria, normaliza apenas a recusa de horário diurno e marca somente sucesso efetivo, nunca a validação sem entrada.
- A checagem de alcance, obstrução, dimensão, monstros, cama ocupada e o `CanPlayerSleepEvent` final continuam nativos. O evento final de outro mod pode vetar a entrada; não se sobrepõe esse veto depois do evento. Estatísticas e critério de sono são suprimidos durante o descanso diurno e passam a valer somente na conversão noturna aceita.
- Configuração instalada em `config/comforts-server.toml`: `hammockUse="DAY"`, `sleepingBagUse="NIGHT"`, `restrictSleeping=false`, `daySleepingPercentage=-1`, ambos os offsets de despertar `0`. Não foi alterada.
- Na conversão ao anoitecer, a integração consulta `EventHooks.canEntityContinueSleeping(player,null)` antes de promover o descanso. Isso preserva a recusa noturna da rede DAY: ela acorda; o saco e a cama normal passam ao sono noturno e reiniciam o contador dos cem ticks.
- A fixture adicional interage com `BlockState.useWithoutItem` dos blocos reais `comforts:sleeping_bag_red` e `comforts:hammock_red`, verifica tick real do nível sem salto diurno, veto de outro mod e transição noturna de cada um. Nenhuma API de produção é substituída por fake.

## Ordem de SleepFinishedTimeEvent

Foi feita busca no conteúdo de todas as classes dos 243 JARs instalados. Ocorrências diretas do evento:

1. `ComfortsCommonEventsListener.onSleepFinished`: `@SubscribeEvent` sem prioridade explícita, portanto NORMAL. Ajusta o horário por `ComfortsEvents.getWakeTime`; no perfil, os offsets configurados são zero. Executa antes do listener LOWEST da economia.
2. `UnionLib.PlatformHelper`: registra duas pontes por `IEventBus.addListener(Consumer)`, portanto NORMAL: `FINISH_SLEEP` e `LEVEL_WAKE_UP`. Ambas passam o horário e o setter ao respectivo handler e executam antes do listener LOWEST da economia.

Nenhum listener direto LOWEST posterior foi encontrado no pack. Não foi criado outro mixin para um risco de ordem sem evidência concreta. A lista factual está em `sleep-finished-listeners.json`; dumps de bytecode ficam somente na área privada de inspeção e não integram a distribuição.
