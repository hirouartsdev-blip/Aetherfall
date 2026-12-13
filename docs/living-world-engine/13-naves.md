# 13 — Naves com tripulação NPC (N1–N3)

Módulo opcional: só liga quando Create, Create Aeronautics, Simulated e Sable estão instalados.
Sem eles o resto do mod funciona igual.

## O que existe

- **Montagem (N1):** `/lwe ship spawn <modelo> [rotação]` coloca um dos modelos aprovados
  (Creat Aeronautics Structures, MIT, Pael1as) e transforma todos os blocos dele numa nave do Sable.
  O assento vermelho do `airship` é retirado na montagem, a pedido do dono do pack (o capitão pilota de pé).
  O arquivo do modelo continua sem alteração.
- **Tripulação (N2):** `/lwe ship <id> crew <espécie> <facção> <n>`. O primeiro vivo da lista é o capitão:
  fica de pé no posto em frente ao timão. Os outros ficam no convés.
  - O capitão gira o timão (`SteeringWheelBlockEntity`), mexe na alavanca de aceleração (altitude, pelo
    queimador) e liga/desliga a hélice pela alavanca do câmbio. Nada de força inventada: a nave anda pela física do Sable.
  - Se o capitão sai do posto, o timão é solto e a nave fica sem comando.
  - Se o capitão morre, o próximo vivo da lista vai até o timão e assume.
  - Toda a tripulação fica "fixada": não some quando não há jogador perto, enquanto a nave estiver em área carregada.
  - O capitão olha o chão embaixo e até 32 blocos à frente (só em chunks já carregados) e mantém o timão
    pelo menos 15 blocos acima do topo do terreno, árvores incluídas. Se a nave fica parada por 10 s com a hélice
    ligada, ele pede mais 8 blocos de altura (até 40).
  - Carvão: `/lwe ship <id> coal <n>` (provisório; depois vem do estoque da facção).
- **Canhões:** o `airship` recebe dois canhões próprios do mod, um em cada lateral (`ship_layouts/airship.json`).
  - Cada canhão tem um artilheiro. Sem inimigo, os artilheiros saem do canhão, andam pelo convés e ajudam no reparo;
    com alarme, voltam ao canhão e atiram (arco baixo com gravidade, mira adiantada pela velocidade do alvo).
  - Recarga 4 s, alcance 64, dano 10. A explosão não quebra blocos do mundo (`cannonBreaksBlocks = false`).
  - Bala que acerta uma nave que não é a de quem atirou quebra **no máximo 1 bloco** dela, sem soltar item
    (`cannonDamagesShips`). Construções e terreno nunca são quebrados por isso.
  - Munição: `/lwe ship <id> ammo <n>` (provisório; depois vem do estoque da facção).
- **Vigia:** um Goblin com luneta na proa varre o horizonte e enxerga até 160 blocos (`lookoutRange`, até 256),
  só onde há linha de visão. Ao avistar um inimigo, toca o sino e dá o alarme (30 s, renovado enquanto ele vê o alvo).
  Só existem inimigos em área carregada, então o alcance real é limitado pela distância de simulação do servidor.
- **Ataque:** com alarme, o capitão leva a nave até o inimigo; a ~40 blocos passa a rodeá-lo com a lateral virada
  para ele, mantendo ~20 blocos acima. Não persegue mais de 192 blocos (`engageLeash`) do ponto onde estava. Quando
  o alarme acaba, volta para o destino anterior ou para onde estava parado (`engage = false` desliga o ataque).
- **Reparo:** a nave guarda o projeto dela na montagem. Um tripulante sem tarefa acha o bloco que falta, sobe até
  ele (inclusive no balão) e leva 5 s (`repairSeconds`) para recolocá-lo, gastando 1 de material
  (`/lwe ship <id> materials <n>`, provisório). Prioridade: controles, motor, queimador, canhões e hélice; depois
  o balão; depois o resto. As velas da hélice ficam fora do projeto (quando giram, o Create as tira do plot).
- **Queda (N3, código pronto, teste pendente):** se ninguém vivo sobra a bordo, timão solto, aceleração 0 e
  hélice desligada. Ao bater no chão, parte dos blocos é destruída (controles, motor, queimador e hélices sempre;
  o resto com chance que cresce com a velocidade do impacto) sem soltar itens. Explosão só visual.

## Medições no servidor com o pack (225 mods)

| Ação | Resultado |
|---|---|
| Aceleração 15 | sobe até ~254 e estabiliza |
| Aceleração 9–10 | paira em ~124–130 |
| Aceleração 0 | cai rápido |
| Hélice ligada | 0,7–1,4 m/s |
| Timão ±45 | ~0,4°/s, raio de curva ~100 blocos |
| Reinício do servidor | nave e tripulação voltam; o capitão retoma o destino |

## Limitações conhecidas

- As naves são lentas e viram devagar (é a física do modelo, não um limite do mod).
- Por enquanto só Goblins e Ogros tripulam (são os únicos corpos de NPC que existem).
- Nave que sai da área carregada fica guardada pelo Sable e volta quando a área carrega. Longe dos jogadores ela não voa.
- Encalhe num penhasco foi visto no teste (nave 2 em `towering_cliffs`); a regra de altura acima foi a correção.
