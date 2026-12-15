# Bugs da vila apontados pelo dono (2026-12-13) — para quem cuida da vila

Vistos nas gravações da simulação (mundo `lwe-simulado`, Vila do Vale). Quem cuida das naves só diagnosticou; o
código da vila não foi mexido, exceto onde está marcado como **já feito**.

## O que o dono viu

1. **Villagers parados quase o dia todo**, principalmente no começo do desenvolvimento da vila.
2. **Um villager entrou na água e ficou parado lá dentro, boiando.**
3. **Villagers atravessando o chão para ir coletar recursos** em vez de andar até lá.
4. Villagers agrupados no mesmo lugar.

## Diagnóstico (olhando o código)

- **Trabalho genérico = ficar parado.** O fallback de `WORK` em
  `lwe-neoforge/.../entity/ai/RoutineStep.java` só manda o villager ficar num lugar fixo quando não há tarefa.
- **Lenhador:** `lwe-neoforge/.../gather/WoodCutter.java` permite só uma designação por vila e exige `fellDebt` não
  vazio. Ele também pausa enquanto as mudas são ≥ 30% das árvores maduras. No começo da vila quase ninguém corta.
- **Coletores vindos de construtor** ficam sem árvore designada (ninguém os coloca na fila do corte).
- **Construtor:** em `lwe-neoforge/.../build/BuildPlacer.java` o `crewSpot` fica vazio quando falta material ou o lote é
  ruim. A equipe inteira fica parada esperando.
- **Pastor e pescador:** `gather/Herder.java` e `gather/Fisher.java` muitas vezes devolvem falso (sem animal, sem água
  boa), e aí cai no "parado" acima.
- **Na água, parado:**
  - provável pescador ou alguém cujo destino ficou dentro d'água;
  - não há saída da água quando o destino é inalcançável.
  - Sugestão: destino nunca em bloco com fluido e, se estiver na água por mais de alguns segundos, ir para a margem
    mais próxima.
- **Atravessar o chão:** vinha do "squeeze" do `CivilianBody`. Quando o corpo travava indo para um posto
  (`dutyStuck > 40`), ele ligava `noPhysics` e atravessava blocos.
  - **Já feito:** o squeeze foi desligado no branch `claude/great-ramanujan-j45teh`.
  - Quem tem `setDuty` longe agora pode usar `setDutyWalk(pos, look)`, que anda com pathfinding de verdade.
  - Vale trocar os `setDuty` de longe da vila por `setDutyWalk`.
- O horário (EAT/LEISURE/SLEEP) também deixa muita gente parada. Talvez o lazer deva ser passear, conversar ou
  sentar, não ficar em pé num ponto.

## O que o dono quer

Villagers sempre fazendo alguma coisa visível, como um villager normal:
- andando, trabalhando, conversando;
- nunca parados horas no mesmo lugar;
- nunca dentro d'água;
- nunca atravessando blocos.

## Situação em 2026-12-15 (sessão das vilas)

Corrigido, ver [20](20-vida-da-vila.md):
1. Parados: a folga virou banco, roda de conversa, fogueira e passeio; o trabalho sem tarefa anda por chão andável; quem
   fica 30 s parado sem motivo escolhe outro lugar. Fiscal: `/lwe diag idle`.
2. Boiando: destino nunca na água; se o caminho todo é água, vai para a margem do outro lado; quem está na água procura
   margem até 24 blocos. Caso real achado no pack: o grupo de mineração boiava parado num lago no caminho da mina.
3. Atravessar o chão: o vigia agora anda pelo caminho até a torre (`setDutyWalk`); não havia outros `setDuty` de longe.
4. Agrupados: cada um tem seu lugar na roda em volta da fogueira e nos bancos.
