# 26 — Goblins: alvo, casa do jogador e festa Goblin (item 13.3)

Branch: `claude/lwe-goblins`. Plano do dono: [25](25-plano-goblins-ogros-dialogo.md), seção "Goblins".
A festa é **travessura, não ataque**: nada é quebrado, queimado ou levado da casa.

## O que foi feito

| Parte | Como funciona | Onde |
|---|---|---|
| Jeito de cada Goblin | Debochado, ganancioso, trapaceiro ou atrapalhado, tirado da personalidade que o Goblin já tem (não muda o save). Muda o que ele faz na festa e o que ele fala. | `lwe-sim/.../goblin/GoblinTemper.java` |
| Falas | 11 situações × 4 jeitos, 2 falas cada (88 falas), no "português de Goblin" ("Eu dançar melhor que humano!"). **Nenhuma fala do porteiro ou do convite falso**: essas são do chat do Diálogo. | `GoblinLines.java` |
| Alvo único | No máximo **um** jogador-alvo no servidor. Escolhido pelo admin ou, raramente, pelos próprios Goblins (5% por dia de jogo, só quem tem casa conhecida perto de uma vila Goblin). **Offline: pausa. Nunca troca sozinho**: só o admin tira. | `PrankService`, `PrankBook` |
| Casa do jogador | Só por **pistas**: dormir na cama (forte), abrir baú, usar bancada/fornalha/bigorna, abrir porta, ficar parado no mesmo canto (1 vez por minuto). As pistas chegam pelos **eventos do jogador**; o mundo nunca é varrido e **o conteúdo do baú nunca é lido**. Precisa de pontos e de 2 tipos diferentes de pista; pista velha perde força (metade em 15 dias). | `HomeClues`, `goblin/Goblins.java` |
| Festa Goblin | 1) o **batedor** (o mais curioso) anda até 14 blocos da casa, olha 30 s e volta; 2) o grupo **combina** na vila 20 s e cada um pega **1 comida do estoque** (é tudo o que comem lá; sobra volta ao estoque); 3) o grupo **vai a pé** (3,5 blocos/s em números longe dos jogadores; perto, andando de verdade); 4) um vira **porteiro** (o mais leal/bravo, nunca o batedor se houver outro) e fica em pé do lado de fora da porta; 5) os outros **entram pela porta** de madeira (abrem e fecham como um jogador); 6) dentro: dançam, comem, riem, sentam, andam pela casa e fazem **bagunça que volta ao normal** (abrem/fecham alçapão, portinha e porta de dentro; tocam bloco de nota). 7) Depois de 5 min (config) voltam a pé; tudo o que mexeram volta como estava e a porta fica fechada. | `PrankService`, `PartyBody`, `HouseDoor` |
| Travessura curta | 1–2 Goblins vão até a porta, batem ("toc toc"), às vezes abrem a porta, riem e voltam. | `PartyBody.prank` |
| Reações | Jogador **bateu num Goblin** da festa: a festa acaba e eles **fogem rindo** (ninguém da festa é guerreiro, então ninguém luta). Dono da casa **saiu do servidor**: vão embora. Caminho impossível por 2 dias de jogo: desistem. | `Goblins.onDamaged`, `PrankService.advance` |
| Porteiro (gancho para o Diálogo) | Quando o dono chega a 3 blocos da porta guardada, o mod chama quem se registrou em `Goblins.onPlayerAtDoor`. Sem o Diálogo instalado, o porteiro só **olha bravo e resmunga** (sem fala). | `Goblins` |
| Comandos (só operador) | `/lwe goblins target <jogador>`, `target clear`, `party <jogador>`, `party stop`, `prank <jogador>`, `status`, e `clue <jogador>` (teste: marca a posição do jogador como casa). | `GoblinCommands` |
| Config | `world/serverconfig/livingworld-goblins-server.toml`: liga/desliga, alvo automático e chance, chance de festa, espera entre festas (3 dias), duração (5 min), tamanho do grupo (3 a 5), comida por Goblin, distância máxima (320). `destructivePranks=false`: reservado; **nenhuma travessura destrutiva existe**. | `GoblinConfig` |
| Save | Arquivo próprio `world/data/livingworld_goblins.dat`, com versão de esquema. Se não puder ser lido, fica como estava e as travessuras começam vazias. O save principal (`livingworld.dat`) **não mudou de formato**. | `GoblinSavedData` |

### Regras que o código segue

- **Sem teleporte para chegar**: longe dos jogadores a posição anda em números, no passo de quem anda. Perto, o corpo
  anda pelo caminho. A única exceção é a regra antiga das viagens: caminho travado por 30 s e **ninguém vendo**
  (`Sight.mayHop()`), pula 24 blocos adiante, como os mineiros e a mudança.
- **Não força chunk**: a porta só é procurada quando a casa já está carregada.
- **Combate**: quem está num posto de combate (`CombatBrain.holdsPosition`) ou lutando não é puxado para a festa;
  guerreiros e o chefe da vila nunca vão.
- **Outros serviços** (guerra, mina, caravana) não pegam um Goblin que está na festa (`WorldSim.addAwayCheck`, novo,
  usado por qualquer módulo).

## API para o chat do Diálogo (13.2)

Classe `dev.aetherfall.lwe.goblin.Goblins`, tudo estático:

| Chamada | O que faz |
|---|---|
| `Optional<UUID> doorman(UUID jogador)` | O porteiro da festa na casa desse jogador (só durante a festa). |
| `boolean isDoorman(UUID persona)`, `Optional<BlockPos> door(UUID persona)` | Se é porteiro e qual porta guarda. |
| `boolean doormanLeaves(UUID persona)` | Convite falso deu certo: ele sai da festa e **volta a pé** para a vila; os outros **discutem** ~15 s (falas próprias) e um assume a porta. |
| `boolean letIn(ServerPlayer)` | "AGORA VOCÊ SER CONVIDADO!": o porteiro sai da frente por 30 s. |
| `void onPlayerAtDoor(BiConsumer<ServerPlayer, UUID>)` | Avisado quando o dono chega na porta (no máximo 1 vez a cada 30 s por jogador). |

A memória do item mostrado (convite de batata) fica com o Diálogo.

## Testes

- `GoblinPrankTest` (simulação, 12 testes): casa só com tipos diferentes de pista; pistas esquecem; um alvo só, pausa
  offline e não troca; sem casa, sem festa; batedor vai e volta andando no máximo 3,5 blocos/s; comida tirada do
  estoque e limite de comer; porteiro enganado volta a pé e outro assume; dono sai do servidor e as sobras voltam ao
  estoque; quem está na festa conta como "fora"; save e leitura no meio da festa; todas as falas existem.
- `GoblinGameTests` (dentro do jogo): ver o resultado abaixo.

## Resultado dos testes no jogo

(preenchido abaixo depois de rodar)

## Falta / limitações

- As falas do porteiro, o convite falso e a câmera/tela são do chat do Diálogo; aqui só o gancho.
- Porta de ferro (ou casa sem porta de madeira): os Goblins fazem a festa **na frente** da casa.
- Casa aberta (sem parede de um lado): a festa fica no chão a até 6 blocos da cama.
- Música/dança com instrumentos (Immersive Melodies) é do chat de Ogros e música.
