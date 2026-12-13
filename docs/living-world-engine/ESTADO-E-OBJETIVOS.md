# Living World Engine — estado atual e objetivos (para continuar em outra conta ou sessão)

Atualizado em 2026-12-13. Leia este arquivo primeiro. Depois, [README.md](README.md) (decisões) e [aprovacoes.md](aprovacoes.md) (tudo o que o dono do pack aprovou ou rejeitou).

## Onde está

- **Repositório:** `hirouartsdev-blip/Aetherfall` (GitHub).
- **Código do mod:** `mods/living-world-engine/` (decisão D12).
  - `lwe-sim`: simulação em Java puro, testável sem Minecraft.
  - `lwe-neoforge`: mod NeoForge (modId `livingworld`, pacote `dev.aetherfall.lwe`).
- **Documentação:** `docs/living-world-engine/`.
- **Branches de trabalho (duas IAs em paralelo):**
  - `claude/living-world-engine-phase-1-kpfpn4`: núcleo, economia, construções, facções e guerra em terra. Também contém tudo do outro branch (juntado em 2026-12-13).
  - `claude/great-ramanujan-j45teh`: naves (IA tática de combate, corda da tripulação, animações).
- **Divisão do trabalho combinada com o dono:** uma IA cuida das **naves**; a outra cuida das **outras etapas** e não mexe em `ship/aero/`.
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
| Povoados surgem sozinhos (Villager, Goblin/Ogro, Pillager) pelo bioma, perto de jogadores mas fora da vista, só em área carregada, natural e plana | Pronto; testado na simulação e o terreno dentro do jogo; falta teste no pack | [15](15-mineracao-e-vila.md#povoados-que-surgem-sozinhos) |

## O que falta (em ordem)

Naves (com a outra IA):
- Gravar a batalha com IA tática: naves em alturas e distâncias diferentes, uma vê a outra de longe, aproxima, quem está em desvantagem recua e a outra persegue.
- Testar no pack completo: explosão sem tripulação, conserto que devolve os ajustes do bloco.
- Ligar os controles por alavanca da `pillager_airship` (ela não tem timão; o mapeamento está em [13](13-naves.md)).
- Munição, carvão e material de conserto saindo do estoque da facção.

Outras etapas (esta IA). Pedidos do dono em 2026-12-13, que entram na ordem abaixo:
- **Evolução da vila:** acampamento → aldeia → vila → cidade, com exigências (população, comida, construções, segurança) e o que cada nível libera.
- **Mineração:** grupos de 2 ou 3 procuram uma caverna, mineram um pouco e voltam para a base. Não voltam só porque anoiteceu. Se houver um guarda no grupo, ele luta e defende os mineiros dentro da caverna; depois todos voltam.
- **Vila prepara suprimentos:** guardar munição, comida e materiais prontos para quem vai chegar (tropas, naves, viajantes).
- **Planejamento e preparo do terreno:** antes de construir, aplainar o lote e fazer fundação até o chão, para nenhuma construção ficar flutuando nem enterrada. Planejar onde vai cada prédio, os guardas e o crescimento.

1. ~~G1 — guerra em terra~~: feito ([14](14-guerra.md)). Falta: destruir construções, cercos, paz e trégua, patrulhas e emboscadas.
2. ~~Preparo do terreno e fundação~~: feito ([11](11-construcoes.md#preparo-do-terreno-2026-12-13)). Falta: terra cavada e usada passar pelo estoque; teste no terreno real do pack.
3. ~~Mineração em grupo~~: feito ([15](15-mineracao-e-vila.md)).
4. ~~Evolução da vila e reserva de suprimentos~~: feito ([15](15-mineracao-e-vila.md)). Falta: fabricar flechas; reserva com a madeira da região.
5. ~~Captura de animais com guia até o estábulo~~: feito ([15](15-mineracao-e-vila.md#animais-levados-na-guia-até-o-estábulo)). Falta: roubo de animal da vila gerar memória.
6. ~~Trabalhadores no canteiro de obra e madeira da região~~: feito. Falta: fotos do vilarejo crescendo (em andamento) e teste das construções do Moog's/Arise no pack.
7. **E6d — depósito:** bloco com o estoque da sociedade; roubar ou doar gera memória nos NPCs.
8. Ruas entre as casas.
- **Prioridade agora (pedido do dono, 2026-12-13): vilas jogáveis.** Vilas surgindo sozinhas (feito), vila crescendo sem travar até virar Aldeia (fornalha, vidro, tochas, abrigo de noite; rodando o teste), construções dos Goblins e Ogros (rascunho), mundo de teste separado. As naves com objetivos ficam com a outra IA (texto de passagem em [14-pendencias-e-planos](14-pendencias-e-planos.md)).
9. **Fase 5 — unidades novas:** Villager bombado (Campeão), Pillager bombado (Bruto), Pillager mecânico, Pillager estudioso, Pillager mago (Iron's Spells, opcional), Golem dos Pillagers. Modelos e texturas próprios, mostrados ao dono antes.
10. Teste multiplayer com cliente real no pack completo (ainda não foi feito).
11. Aeronautics Horizons (mod separado que renderiza naves de longe): aprovado como ideia, para depois. Veja [07](07-aeronautics-horizons.md).

## Decisões em aberto

- **D3:** os Ogros próprios substituem os do Kings and Monsters? O dono gostou das texturas, mas não respondeu formalmente.
- Oficina/hangar das naves: a `engineering_house` foi rejeitada; falta escolher outra.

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
