# Living World Engine — estado atual e objetivos (para continuar em outra conta ou sessão)

Atualizado em 2026-12-13 (fim do dia). Leia este arquivo primeiro. Depois, [README.md](README.md) (decisões) e [aprovacoes.md](aprovacoes.md) (tudo o que o dono do pack aprovou ou rejeitou).

**Leia antes de tudo: [ALINHAMENTO-NPCS-COMO-JOGADOR](ALINHAMENTO-NPCS-COMO-JOGADOR.md)** (NPCs agindo como um jogador; vale para todas as IAs).

## Onde está

- **Repositório:** `hirouartsdev-blip/Aetherfall` (GitHub).
- **Código do mod:** `mods/living-world-engine/` (decisão D12).
  - `lwe-sim`: simulação em Java puro, testável sem Minecraft.
  - `lwe-neoforge`: mod NeoForge (modId `livingworld`, pacote `dev.aetherfall.lwe`).
- **Documentação:** `docs/living-world-engine/`.
- **Branches de trabalho (duas IAs em paralelo):**
  - `claude/living-world-engine-phase-1-kpfpn4`: núcleo, economia, construções, facções e guerra em terra. Também contém tudo do outro branch (juntado em 2026-12-13).
  - `claude/great-ramanujan-j45teh`: naves (IA tática de combate, corda da tripulação, animações).
  - `claude/lwe-guardas-bombados`: guardas Villager, Campeão (bombado), armaduras nos modelos, Better Combat opcional, pose de luneta do vigia, arco/besta nas costas do vigia, pescador ([17](17-guardas-e-campeao.md)).
- **Divisão do trabalho combinada com o dono (três IAs):**
  - naves: só a IA das naves mexe em `ship/aero/`;
  - guardas, bombados e animações: a IA do branch `claude/lwe-guardas-bombados`;
  - vilas, construção, economia, facções e guerra em terra: esta IA (`claude/living-world-engine-phase-1-kpfpn4`).
- **Combinado entre as IAs:** o vigia da torre é reconhecido pela luneta na mão principal; a troca de armas da IA dos guardas não pode tirar a luneta dele.
- **Antes de começar:** faça `git fetch` e junte o outro branch (`git merge`) para não perder o trabalho de ninguém.

### Atenção: classes de construção

Até 2026-12-12, o `.gitignore` escondia as pastas de código chamadas `build`. Por isso `lwe-neoforge/.../lwe/build/` e `lwe-sim/.../sim/build/` **nunca tinham subido**. O branch das naves recriou essas classes de memória, com outro formato. No branch `claude/living-world-engine-phase-1-kpfpn4` estão as **originais** (testadas: 16 testes no jogo e todos os testes da simulação passaram em 2026-12-13), mais `BuildGameTests.java`. Quem trabalha nas naves deve juntar esse branch e ficar com as originais.

## Ambiente

- Minecraft 1.21.1. NeoForge 21.1.268 (o servidor do pack usa essa; aceitamos `[21.1.259,)`).
- Dependências obrigatórias: GeckoLib 4.9.3 e SmartBrainLib.
- Opcionais (o núcleo funciona sem elas): Create Aeronautics/Sable (naves), Dynamic Trees (árvores), Iron's Spells (magos, ainda não feito).
- No máximo **10 jogadores**: 20 NPCs com corpo por jogador, 200 no servidor (configurável).
- Testes: tudo é testado neste ambiente na nuvem, porque o dono não pode emprestar o computador. Veja "Como testar".

## Objetivo do projeto

Um mundo vivo no Aetherfall. Civilizações existem sem o jogador: crescem, constroem, comerciam, guerreiam e voam em naves físicas do Create Aeronautics. Cada NPC tem memória individual. A especificação completa está na primeira mensagem do projeto e resumida em [02-arquitetura.md](02-arquitetura.md).

**Regras que não podem ser esquecidas** (resumo):
- Espécie e facção são coisas separadas. Cada NPC tem memória própria; não existe reputação universal instantânea.
- O servidor é autoritativo. Não forçar carregamento de chunks. Longe dos jogadores, simulação abstrata.
- Nenhum asset externo sem aprovação do dono. Não inventar APIs de outros mods. Verificar licenças.
- Não comprometer saves existentes. Não esconder limitações. Nada é "pronto" sem teste.
- Falar com o dono **em português simples**.
- O dono quer o mod **jogável logo**: prioridade para naves, facções e guerra.

## O que já funciona

| Parte | Estado | Documento |
|---|---|---|
| Espécies, facções, civilizações, diplomacia (dados JSON) | Pronto e testado | [09](09-fase2-resultados.md) |
| Personas com memória, boatos, reputação em camadas | Pronto e testado (2.000 NPCs a 20 TPS) | [09](09-fase2-resultados.md) |
| Goblin, Ogro, Villager, Pillager com GeckoLib | Pronto; texturas aprovadas | [13](13-naves.md) |
| Economia de comida: lavoura, rebanho, cozinha, fome lenta | Pronto na simulação | [10](10-economia-alimentar.md) |
| Levantamento da região, Dynamic Trees, madeira até 128 blocos | Pronto e testado no pack | [10](10-economia-alimentar.md) |
| Construções: catálogo, obra, blocos aparecendo no mundo | Pronto e testado no pack | [11](11-construcoes.md) |
| Corte de árvores com replantio da mesma espécie | Pronto e testado no pack | [12](12-corte-de-arvores.md) |
| Naves: montagem, capitão no timão, vigia, canhões, conserto, queda, explosão, destroços | Funciona no cliente de teste | [13](13-naves.md) |
| Naves: IA tática, corda da tripulação | Feito no branch das naves | [13](13-naves.md) |
| Guerra em terra: decisão, marcha, batalha (com corpos ou em números), saque, memória | Pronto; testado na simulação e dentro do jogo | [14](14-guerra.md) |
| Preparo do terreno (aplainar, fundação, nada flutuando) | Pronto; testado dentro do jogo | [11](11-construcoes.md#preparo-do-terreno-2026-12-13) |
| Mineração em grupo (2-3 + escolta, de noite também, monstros, blocos reais perto de jogador) | Pronto; testado na simulação e dentro do jogo | [15](15-mineracao-e-vila.md) |
| Evolução da vila, guardas por nível, moradores novos, reserva de suprimentos | Pronto na simulação | [15](15-mineracao-e-vila.md) |
| Criador leva animal selvagem na guia até o estábulo; estábulo segue o rebanho | Pronto; testado dentro do jogo | [15](15-mineracao-e-vila.md) |
| Madeira da região nas construções (abeto numa floresta de abeto) | Pronto; testado na simulação e dentro do jogo | [11](11-construcoes.md) |
| Construtores no canteiro: com jogador perto, cada bloco é colocado por um construtor ao alcance | Pronto; testado dentro do jogo | [11](11-construcoes.md) |
| Aldeia pequena (menos de 12 moradores) foca no crescimento: cozinheiro, criador etc. ajudam na obra e na coleta metade do tempo | Pronto na simulação | [11](11-construcoes.md) |
| Casa do pescador com cama (bloco extra acrescentado pelo mod) | Pronto | [11](11-construcoes.md) |
| Construções aprovadas do Moog's usadas do mod instalado (sem copiar arquivos); poço com 6 moradores, mercado com 12; variedade de casas | Feito; falta teste no pack (Arise retirado: não é medieval) | [11](11-construcoes.md) |
| Estruturas dos mods do pack (CTOV, Towns and Towers, Iron's Spells, Ice and Fire, Kings and Monsters, Dungeons Arise, Terralith e outros), usadas do mod instalado; nunca a mansão Pillager | Ligado; parte ainda não construível (pedras e enfeites de outros mods) | [11](11-construcoes.md), [aprovacoes](aprovacoes.md) |
| Casa conta como moradia quando paredes, piso, telhado, porta e cama estão prontos (enfeites depois) | Pronto e testado | [11](11-construcoes.md) |
| Vila pequena manda qualquer morador minerar (não só coletores) | Pronto; teste na simulação | [15](15-mineracao-e-vila.md) |
| De noite cada morador vai para uma cama das casas da vila | Pronto; testado dentro do jogo | [15](15-mineracao-e-vila.md) |
| Fazenda planta o que as obras pedem (trigo para o feno); moradores chegam mais rápido com várias camas vazias | Pronto; teste na simulação | [15](15-mineracao-e-vila.md) |
| Guia para o teste num servidor separado (instalação, mundo novo, configuração, comandos) | Pronto | [16](16-servidor-de-teste.md) |
| Todos fogem de creeper a 12 blocos (o guarda não luta com ele); Enderman só é ameaça quando está bravo | Pronto | [15](15-mineracao-e-vila.md) |
| Estradas: construtores abrem caminho de terra da porta de cada casa até a vila, aplainam e põem escada de pedra (paga do estoque) onde a subida é alta; desviam de construções de jogador | Pronto; testado dentro do jogo | [15](15-mineracao-e-vila.md#estradas-e-ruínas-2026-12-13) |
| Vila sem ninguém vira ruína (3 dias); um grupo novo ocupa a ruína antes de alguém fundar outra vila; ruínas contam no limite do servidor | Pronto; testado na simulação e dentro do jogo | [15](15-mineracao-e-vila.md#estradas-e-ruínas-2026-12-13) |
| Vigia da torre: guarda sobe a torre pronta, fica lá em cima com a luneta, vê inimigos até 150 blocos (inclusive voando), toca o sino; guardas lutam e os outros correm para casa | Pronto; testado dentro do jogo | [15](15-mineracao-e-vila.md#vigia-da-torre-2026-12-13) |
| Construções próprias de Goblins e Ogros (cabana, oficina, depósito, torre de vigia, casa comprida), geradas por `art/goblin_structs.py` | Feito; falta foto no jogo para o dono aprovar | [15](15-mineracao-e-vila.md#construções-dos-goblins-e-ogros-2026-12-13) |
| Fila de obras não trava mais quando a aldeia pede algo que só outra espécie sabe construir (poço, mercado); depósito e torre de vigia para qualquer espécie com 6 moradores; Pillagers fazem lavoura | Pronto; teste na simulação | [15](15-mineracao-e-vila.md#construções-dos-goblins-e-ogros-2026-12-13) |
| Povoados surgem sozinhos (Villager, Goblin/Ogro, Pillager) pelo bioma, perto de jogadores mas fora da vista, só em área carregada, natural e plana | Pronto; testado na simulação e o terreno dentro do jogo; falta teste no pack | [15](15-mineracao-e-vila.md#povoados-que-surgem-sozinhos) |
| Mundo vivo: crônica com notícias que viajam, conversa com NPC (cumprimento pela memória, notícias, pedidos com recompensa), livro da Crônica, líderes com rumo, exploradores, "o que o NPC pensa de mim" | Pronto; testado na simulação e dentro do jogo (jogador falso); falta teste no pack | [20](20-mundo-vivo.md) |

## Metas

1. **Meta 1 — vilas jogáveis (agora):** vilas de Villagers, Goblins/Ogros e Pillagers surgem sozinhas, crescem, constroem, mineram, se defendem e viram ruína quando morrem. Testado no pack: acampamentos Goblin viram Aldeia, Pillagers fundam e constroem (veja [15](15-mineracao-e-vila.md), rodadas 2 a 4).
2. **Meta 2 — naves com objetivos (IA das naves):** patrulha, caça, batalha tática, recuo, queda e destroços, gastando o estoque da facção.
3. **Meta 3 — guerra completa:** cercos, destruição de construções, paz, trégua, patrulhas, emboscadas e caravanas atacadas.
4. **Meta 4 — unidades novas (Fase 5):** Campeão (com a IA dos guardas), Pillager bombado, mecânico, estudioso, mago (Iron's Spells) e Golem.
5. **Meta 5 — servidor:** teste com jogadores reais no pack completo, medida de desempenho, guia de instalação.

## O que falta (em ordem)

**Lista completa e detalhada para a próxima IA: [19-o-que-falta](19-o-que-falta.md)** (fechar a v1, mundo vivo, economia, diplomacia, Ice and Fire, Iron's Spells).

Esta IA (vilas, construção, economia, guerra em terra):
1. **Crescimento longo no pack:** rodar uma semana de jogo seguida (as rodadas foram de 2 a 3 dias) para ver vila chegar a Vila e a troca de madeira numa obra parada.
2. **Fotos das construções Goblin/Ogro** dentro do jogo, para o dono aprovar ou pedir mudanças.
3. **Pescador na economia** (pedido da IA dos guardas): pesca render peixe longe dos jogadores, vila escolher pescadores sozinha, pescador ajudar na obra em aldeia pequena.
4. **E6d — depósito:** bloco com o estoque da sociedade; roubar ou doar gera memória nos NPCs.
5. **Guerra:** destruir construções, cercos, paz e trégua, patrulhas, emboscadas.
6. **Caravanas** entre vilas da mesma facção e com aliados.
7. Fabricar flechas; terra cavada passando pelo estoque; roubo de animal gerar memória.
8. Estruturas dos mods que ainda não dá para construir (tendas Illager do Dungeons Arise, torres de mago do Terralith, postos do Kings and Monsters): ver se dá para trocar só os blocos que faltam.
9. Teste multiplayer com cliente real e medição de desempenho.

IA das naves: veja [14-pendencias-e-planos](14-pendencias-e-planos.md) (batalha tática gravada, controles por alavanca da `pillager_airship`, munição e carvão do estoque da facção, naves com objetivos).

IA dos guardas: veja [17](17-guardas-e-campeao.md) (Campeão, armaduras, Better Combat, luneta, arco nas costas, pescador).

Para depois: Aeronautics Horizons (mod separado que renderiza naves de longe), aprovado como ideia. Veja [07](07-aeronautics-horizons.md).

### Já feito (histórico)

G1 guerra em terra ([14](14-guerra.md)); preparo do terreno ([11](11-construcoes.md)); mineração em grupo, evolução da vila, reserva de suprimentos, captura de animais, estradas, ruínas e vigia ([15](15-mineracao-e-vila.md)); trabalhadores no canteiro e madeira da região ([11](11-construcoes.md)).

## Limitações conhecidas

- A missão de transporte das naves para no ponto depois de ancorar no pack (IA das naves).
- Não há adoção de vilas antigas nem uso dos Villagers/Pillagers do próprio jogo: aguardam decisão do dono.
- O teste do pescador e do criador às vezes falha por acaso (teste instável; o código funciona).
- Os testes dentro do jogo usam jogadores falsos; ainda não houve teste com jogador real.
- FA+ Player e Fresh Moves servem só de referência visual (licença não permite copiar).
- Longe dos jogadores tudo é calculado em números; as construções só aparecem bloco a bloco quando há jogador perto.

## Decisões em aberto

- **D3:** os Ogros próprios substituem os do Kings and Monsters? O dono gostou das texturas, mas não respondeu formalmente.
- Oficina/hangar das naves: a `engineering_house` foi rejeitada; falta escolher outra.
- Construções Goblin/Ogro próprias: aguardam aprovação do dono pelas fotos.

## Como testar

Comandos a partir de `mods/living-world-engine/`:

| O quê | Comando |
|---|---|
| Testes da simulação | `./gradlew :lwe-sim:test` |
| Compilar o mod | `./gradlew :lwe-neoforge:build -x :lwe-neoforge:test` |
| Testes dentro do jogo (GameTest) | `./gradlew :lwe-neoforge:runGameTestServer` |
| Cliente de teste com roteiro (prints) | `DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 ./gradlew :lwe-neoforge:runClient -PlwePreview=<roteiro.txt>` (precisa de `Xvfb :99`) |

- **Roteiro do cliente:** uma ação por linha: `hud off`, `cmd <comando>`, `wait <ticks>`, `shot <nome>`, `quit`. Os prints vão para `lwe-neoforge/run-client/screenshots/`.
- **Scripts de apoio:** [ferramentas/testes/](ferramentas/testes/). Eles usam caminhos da pasta temporária da sessão antiga; ajuste as variáveis no topo.
  - `fetchall.py`: baixa os mods do pack pelo `launcher-go/manifest.json`, conferindo o SHA-1.
  - `srv.sh`: liga, desliga e manda comandos ao servidor com o pack completo.
  - `record.sh`: grava a tela do cliente com ffmpeg.
  - `mp-*.sh`: servidor e cliente para teste multiplayer.
- **Comandos de administrador úteis:**
  - `/lwe settlement info`
  - `/lwe ship spawn <airship|airship_pillager>`
  - `/lwe ship <id> crew <espécie> <facção> <n>`
  - `/lwe ship <id> info`
  - `/lwe ship <a> watch <b>`
