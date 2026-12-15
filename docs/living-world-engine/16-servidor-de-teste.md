# 16 — Como testar o Living World num servidor separado

Este guia é para o **primeiro teste com jogadores de verdade**. Use sempre um mundo novo e
separado: nunca o mundo principal do Aetherfall (regra 22 do projeto).

## 1. O que instalar

Num servidor com o Aetherfall (NeoForge 21.1.x, Minecraft 1.21.1), coloque na pasta `mods/`:

| Arquivo | Para quê |
|---|---|
| `livingworld-1.21.1-0.1.0.jar` | o mod |
| GeckoLib 4.9.3 ou mais novo | modelos e animações (o Aetherfall já tem) |
| SmartBrainLib 1.16.11 ou mais novo | IA dos NPCs (o Aetherfall já tem) |

Create Aeronautics, Dynamic Trees e os outros mods do pack são **opcionais**: o mod usa se estiverem
instalados e funciona sem eles. Os jogadores também precisam do jar do mod no cliente (os NPCs têm
modelo próprio).

O jar sai de `mods/living-world-engine/` com `./gradlew :lwe-neoforge:build`, em
`lwe-neoforge/build/libs/`.

## 2. Mundo separado

1. Pare o servidor.
2. Copie a pasta do servidor inteira para outra pasta (ou outra máquina). Trabalhe só na cópia.
3. Na cópia, em `server.properties`, troque `level-name` por um nome novo (ex.: `teste-living-world`).
   O servidor cria um mundo novo e o mundo principal nem é aberto.
4. Ligue o servidor da cópia.

Tudo que o mod guarda fica dentro do mundo:

| Onde | O que é |
|---|---|
| `<mundo>/data/livingworld.dat` | NPCs, memórias, boatos, vilas, obras, estoques, guerras |
| `config/livingworld-server.toml` (pasta do servidor) | configuração |

Para voltar o teste do zero, apague o mundo de teste. Para guardar um momento, copie a pasta do mundo
com o servidor desligado.

## 3. Configuração para 10 jogadores

O arquivo `config/livingworld-server.toml` (na pasta do servidor, não na do mundo) aparece na primeira vez que o servidor liga.
Os valores padrão já foram pensados para até 10 jogadores. Os mais importantes:

| Seção · opção | Padrão | O que faz |
|---|---|---|
| `simulation.tickBudgetMicros` | 2000 | tempo máximo por tick para a simulação (2 ms de 50 ms) |
| `simulation.maxPersonas` | 2000 | NPCs no servidor inteiro (com 2.000 o servidor ficou em 20 TPS) |
| `embodiment.maxBodies` | 200 | NPCs com corpo ao mesmo tempo |
| `embodiment.maxBodiesPerPlayer` | 20 | NPCs com corpo em volta de cada jogador |
| `founding.enabled` | true | vilas surgem sozinhas perto dos jogadores |
| `founding.intervalMinutes` | 15 | minutos reais entre tentativas de criar vila |
| `founding.maxSettlements` | 24 | máximo de vilas no mundo |
| `founding.playerMinDistance` | 96 | a vila surge longe o bastante para ninguém ver aparecer |
| `building.blocksPerSecond` | 48 | blocos postos por segundo, somando todas as obras |
| `war.enabled` | true | vilas de facções inimigas atacam umas às outras |
| `ships.cannonBreaksBlocks` | false | bala de canhão **não** quebra construções |

Para o primeiro teste, sugiro diminuir `founding.intervalMinutes` para **5**, assim a primeira vila
aparece logo.

O mod nunca força chunk a carregar. Vila longe de todos os jogadores continua só "no papel".

## 4. Comandos úteis (operador)

| Comando | O que mostra ou faz |
|---|---|
| `/lwe settlement info` | a vila mais perto: nível, moradores, camas, obras, estoque, o que falta |
| `/lwe mine list` | grupos de mineração e onde estão |
| `/lwe diag` | tempo de tick de cada sistema do mod (`/lwe diag reset` zera) |
| `/lwe found here` | tenta criar uma vila onde você está (se o lugar servir) |
| `/lwe found now` | faz agora uma tentativa de vila surgir sozinha perto de um jogador |

## 5. O que observar no teste

1. **Desempenho:** TPS e `/lwe diag` com todos os jogadores espalhados.
2. **Vila surgindo sozinha:** com `intervalMinutes = 5`, uma vila deve aparecer de 96 a 160 blocos de
   algum jogador em até alguns minutos (se o lugar for plano e natural).
3. **Vila crescendo:** casas subindo, grupos indo minerar, moradores novos chegando.
4. **Nada de jogador quebrado:** obra, corte de árvore e mineração nunca mexem em bloco posto por jogador.
5. **Reiniciar o servidor:** vilas, NPCs e obras voltam iguais.
6. Anote qualquer NPC preso, entrando em parede ou morrendo sem motivo, com as coordenadas.

## 6. Limitações conhecidas

- Os NPCs com corpo só aparecem perto de jogadores; longe, a vila avança em números.
- Ninguém fabrica flechas ainda: a reserva de flechas da vila só enche por comando ou saque.
- As naves ainda não saem sozinhas das facções (parte da outra sessão).
- **Tirar o mod de um mundo que já o usou:** as construções ficam (são blocos normais), mas os NPCs
  somem e o `livingworld.dat` deixa de ser lido. Por isso o teste é num mundo separado.
