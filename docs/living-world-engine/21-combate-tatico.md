# 21 — Combate tático: escudo, formações, Goblins e Ogros, Simply Swords

Escrito em 2026-12-15. Branch: `claude/lwe-combate-tatico`.

Pedido do dono: "implementar o sistema de formações, os villagers e pillagers (goblins e ogros não, porque eles são
mais desajeitados) [...] uma roda pra ninguém atacar eles pelas costas, usando escudo, ou fazendo uma parede de
escudos. Detectar quando o inimigo tá mirando com a besta e bloquear com escudo [...] E tem outra integração que
falta, com o mod Simply Swords."

## O que ficou pronto

### Escudo de verdade
- O guarda Villager e o soldado Pillager levantam o escudo **como o jogador**. É o bloqueio do próprio Minecraft:
  golpe e flecha de frente não machucam.
- Levantam quando:
  - um inimigo **mira com besta ou arco** neles;
  - uma **flecha vem** na direção deles;
  - alguém de perto **vai bater**.
- Viram o rosto para o perigo, porque o escudo só cobre a frente.
- **Baixam o escudo para contra-atacar** quando o golpe deles está pronto e o alvo está ao alcance.
- **Machado desliga o escudo por 5 segundos**, com o som de escudo quebrando (a mesma regra do jogador).
- **Escudo levantado deixa lento**: anda a 45% da velocidade, como o jogador defendendo.

### Atiradores
- **Villager com arco, Pillager com besta.** São atiradores 1 em cada 4 guardas Villager, 1 em cada 3 soldados
  Pillager e todo batedor Pillager.
- **Atiram de até 32 blocos**, mirando com a queda da flecha.
- **Sem formação**, ficam de 14 a 24 blocos do inimigo, em vez de chegar perto.
- **Atiram em arco por cima** quando tem um companheiro na frente.
- **No alto** (morro, muro) ficam lá em cima atirando, não descem.
- **Fogo contra fogo:** metade dos atiradores mira nos atiradores do outro lado; a outra metade, nos que estão perto.

### Formações (grupos de 3 ou mais Villagers ou Pillagers da mesma facção)
O mais graduado manda: o Campeão primeiro, depois quem tem mais experiência. Ele grita a ordem: aparece na tela de
quem está perto e fica no registro do servidor. Todos andam até o lugar pelo caminho normal, sem teleporte. Se o
terreno não deixa (barranco, água), a formação se desfaz por 3 segundos e tenta de novo.

| Formação | Quando | Como fica |
|---|---|---|
| **Parede de escudos** | inimigo à frente | escudos lado a lado, quem não tem escudo atrás, atiradores nos vãos; a parede avança devagar até o inimigo |
| **Roda** | inimigo dos dois lados ou pelas costas | todos de costas para dentro, atiradores e feridos no meio |
| **Tartaruga** (só Villager) | debaixo de flechas e o inimigo ainda longe | roda apertada, escudos para fora e levantados, andando devagar até o inimigo |
| **Cerco** | inimigo sozinho, ou só sobraram atiradores inimigos | espalham em volta do alvo e batem de todos os lados |
| **Flanco** (só Pillager) | em linha, com 6 ou mais de corpo a corpo | um terço (até 4) dá a volta e bate de lado |
| **Recuo em ordem** | grupo muito ferido ou em muito menos gente | parede virada para o inimigo, andando para trás, feridos atrás |

- **Villager (disciplinado):** prefere parede e tartaruga, só cerca com o dobro de gente e recua mais cedo.
- **Pillager (agressivo):** cerca e flanqueia sempre que pode, não espera debaixo de flechas e recua mais tarde.
- **Ninguém vai embora com inimigo à vista:** depois do choque, quem sobra vai atrás do inimigo mais perto, até 40
  blocos (por exemplo, os arqueiros no morro).
- Atirador inimigo conta meio na conta de "em menos gente". Se só sobram atiradores, todos sobem neles.

### Quem defende e quem ataca
Toda batalha tem um lado que segura o lugar e um lado que vem. O grupo decide sozinho pelo lugar onde está:

| Situação | O grupo faz |
|---|---|
| **Em casa** (dentro da própria vila) e o inimigo vem de fora | **Defende:** forma a parede de escudos e **espera**, virada para o inimigo. Não sai para cercar ninguém longe. O golem aliado vai na frente sozinho; a linha fica. **Quando o inimigo de corpo a corpo chega a uns 12 blocos, a vila vai para cima** ("Agora! Pra cima deles!") e luta normalmente. Arqueiro atirando de longe não puxa a vila para fora. |
| **Na terra do inimigo** | **Ataca:** avança em formação até a linha de quem defende. |
| **Longe de tudo** (uma patrulha topa com outra) ou na divisa | **Encontro:** os dois lados avançam. |

- **A defesa sai para cima** quando o ataque quebra: o inimigo perdeu metade do que tinha e a vila tem o dobro dele,
  ou só sobraram atiradores (eles não vêm, só atiram). Com muita gente desde o começo, a vila não sai correndo:
  espera o ataque vir.
- Contra 1 ou 2 inimigos (um bicho, um bandido) não há cerco: o grupo vai lá e resolve.
- O líder grita: "Segurem a posição! Deixem eles virem!", "Avançar! Em formação!", "Eles quebraram! Atrás deles!".
- Goblins e Ogros não usam isto: atacam do jeito deles (enxame e investida).

### Goblins e Ogros (sem formação, "desajeitados")
- **Goblin, em bando:**
  - todos atacam o mesmo alvo, espalhados em volta dele (enxame);
  - provocam de longe: pulam, batem a arma, ficam bravos;
  - **fogem gritando** quando o bando perde 40% de quem começou ou fica em menos gente que o inimigo, e voltam quando
    se juntam de novo;
  - sem briga, **catam coisas do chão** (nunca o que um jogador jogou). O item vai na mão livre e cai se o Goblin
    morrer.
- **Ogro, sozinho:**
  - escolhe o próprio alvo (o mais forte por perto) e ignora a formação dos outros;
  - faz **investida** com ronco quando o alvo está a meia distância, e a trombada derruba;
  - o **golpe pega também quem está em volta** do alvo (metade do dano).
- Os Goblins ganharam a profissão de guerreiro (`goblin.json`): as vilas Goblin passam a ter lutadores Goblin.

### Simply Swords (opcional)
- **Armas por facção:** Veterano, Elite e Campeão usam armas do Simply Swords do material que a patente e a vila
  permitem (ferro, diamante ou netherite):
  - Villager, armas nobres: rapieira e katana com escudo; espada longa, glaive, alabarda e montante de duas mãos.
  - Pillager, armas brutas: cutelo e sai; machadão, martelão, foice, glaive de guerra e lança.
  - Ogro: machadão ou martelão.
- **Arma única:** o Campeão Elite numa Cidade ou Capital ganha uma.
  - Villager: Stars Edge, Sunfire, Hearthflame ou Frostfall.
  - Pillager: Soulrender, The Devourer, Dreadtide ou Bloodwake.
- **Habilidades:** o efeito da arma roda quando o NPC bate, e de vez em quando ele usa a habilidade ativa. Isso usa a
  API própria do Simply Swords para mobs (`applyEntityWeaponPostHit` e `tryActivateWeaponAbility` com origem `MOB`),
  conferida com `javap` no jar 1.70.2.
- **Sem o mod**, tudo funciona com as armas comuns.
- **Configuração:** em `serverconfig/livingworld-server.toml`, seção `[combat]`:
  - `tactics` liga e desliga as formações;
  - `goblinLoot`, Goblins catando coisas;
  - `simplySwordsArms`, armas do Simply Swords;
  - `simplySwordsAbilities`, efeitos das armas.

### Também corrigido
- O NPC armado já **nasce com arma e armadura**. Antes ele aparecia sem nada e se equipava até 2 segundos depois.

## Como testar

- **Batalha encenada** (operador, mundo de teste): `/lwe combat stage battle`.
  - Cria 10 espadachins com escudo e 5 atiradores em cima de um morro, de cada lado, 16 blocos à sua frente.
  - Todos aparecem parados e armados; a luta começa em 3 segundos.
  - Outras cenas: `/lwe combat stage villagers` (6 contra 6) e `/lwe combat stage goblins` (8 Goblins e 2 Ogros
    contra 6 guardas e 2 arqueiros).
  - `/lwe combat stage cerco`: a mesma batalha com magos, mas os Pillagers atacam a vila e os Villagers seguram a
    posição. `/lwe combat stage ataque`: o contrário (a vila vai ao posto Pillager).
  - `/lwe combat stage clear` apaga tudo: lutadores, morros e a guerra encenada.
- **Grupos lutando agora:** `/lwe combat squads` mostra cada grupo, a formação, se está defendendo, atacando ou em
  encontro, e onde está.
- **Testes automáticos:**
  - `./gradlew :lwe-sim:test` (regras das formações, do escudo, do bando e do Ogro);
  - `./gradlew :lwe-neoforge:runGameTestServer`: 57 testes, todos passando (um deles: a vila segura e os Pillagers vêm). Os novos estão em
    `combat/CombatGameTests.java`: escudo contra besta, flecha e machado; parede, roda e cerco; besteiro de longe;
    Goblins em enxame e fuga; investida e golpe em área do Ogro; armas sem o Simply Swords.
  - `./gradlew :lwe-neoforge:runGameTestServerSwords`: os mesmos testes com o Simply Swords instalado. Os jars vão
    em `lwe-neoforge/run-swords/mods` (ver o `build.gradle`). Os 11 testes de combate passam. Os testes antigos que
    usam "jogador de mentira" falham lá porque o Simply Swords tenta mandar dados para ele (o mesmo acontece com o
    Iron's Spells); isso é só do teste.

![Batalha vista de cima](img/combate/batalha-de-cima.jpg)
![Atrás do morro dos Villagers](img/combate/batalha-morro.jpg)
![Goblins e Ogros](img/combate/goblins-ogros.jpg)

## Teste com o pack inteiro (2026-12-16)

Branch: `claude/lwe-combate-pack`. Feito com os 248 mods do pack (NeoForge 21.1.268):
- **servidor dedicado** com o pack (só os mods de servidor);
- **cliente com o pack** abrindo o mesmo mundo (para ver as animações). Fora do cliente de teste ficaram só Essential,
  Shoulder Surfing e Do a Barrel Roll (câmera; o último quebra o mundo local no ambiente de teste).

### O que deu certo
- **Nenhum erro do nosso mod** no servidor nem no cliente durante as batalhas.
- **Better Combat pelo Better Mob Combat:** o registro do Better Mob Combat (`debugLogging`) mostra os golpes do
  Better Combat chegando nos nossos lutadores com corpo de jogador (guarda, Pillager, Campeão): corte para a direita e
  para a esquerda, estocada, giro, golpe vertical e pancada com arma de duas mãos. As armas do Simply Swords usam as
  animações próprias dele (estocada de alabarda, corte de glaive de guerra). Em 2 minutos de luta (duas cenas) foram 42 golpes
  animados, de 14 animações diferentes.
- **Armas de outros mods:** os guardas e Pillagers pegam armas de outros mods do pack (Runic Arsenal, Aquamirae, Born
  in Chaos, Kings and Monsters, Drakvyrn): o mod achou 671 armas. Todas recebem o golpe certo pelo tipo.
- **Arma única do Simply Swords:** o Campeão Elite de uma Cidade ganhou a **Stars Edge** e soltou as estrelas dela nos
  Pillagers (foto abaixo). Os Pillagers veteranos usaram machadão e foice de diamante do Simply Swords.
- **Fuga do bando Goblin:** nas duas cenas os Goblins perderam a coragem e fugiram correndo (registro: "Gax (Goblin)
  foge: bando 5 de 7, inimigos 6").
- **Goblins e Ogros (GeckoLib):** aparecem certos, com armas de outros mods na mão. O Better Mob Combat manda o golpe
  para eles também, mas o modelo GeckoLib não usa animação de jogador: eles continuam com a animação própria (não
  quebra nada).

![Campeão com a Stars Edge](img/combate/pack-stars-edge.jpg)
![Stars Edge acertando os Pillagers](img/combate/pack-stars-edge-2.jpg)
![Goblins fugindo](img/combate/pack-goblins-fogem.jpg)
![Ogro e Goblins com o pack](img/combate/pack-ogro-goblins.jpg)
![6 contra 6 com os golpes do Better Combat](img/combate/pack-6x6-golpes.jpg)

Vídeos: [Campeão, Goblins fugindo e 6 contra 6](video/combate-pack-campeao-goblins.mp4) ·
[batalha grande](video/combate-pack-batalha.mp4) · [Goblins e Ogros](video/combate-pack-goblins-ogros.mp4). O jogo
roda sem placa de vídeo aqui, então o vídeo fica aos pulos (poucos quadros por segundo); no computador do jogador é
normal.

### O que foi corrigido
- **A formação trocava rápido demais** (tartaruga para parede e volta; recuo e parede a cada 3 s; besteiros no morro
  entre roda e linha a cada 2 s). Agora:
  - qualquer troca espera pelo menos **1 segundo**; trocas comuns, **3 segundos**;
  - fechar a tartaruga, parar de recuar e abrir a roda esperam **6 segundos**;
  - voltar para a formação que acabou de deixar espera **3 segundos**;
  - depois do choque o grupo continua "em contato" por **10 segundos** (o empurrão do golpe afasta o inimigo por um
    instante, e isso desfazia a tartaruga);
  - quem já está recuando só volta a avançar com a vida bem melhor;
  - se a formação se desfaz por um instante (terreno ruim, inimigo fora de vista), a conta não zera e o líder não grita
    a mesma ordem de novo.
  - Resultado na batalha grande com o pack: as ordens passaram a sair a cada 6 a 14 segundos, em vez de 1 a 3.
- **`/lwe combat stage` dava erro** quando o chão ainda estava carregando (logo depois de entrar no mundo). Agora avisa
  "o terreno ali ainda está carregando".
- **`/lwe combat stage clear`** agora apaga também os lutadores de uma encenação feita antes de o servidor reiniciar.

### Cenas novas para teste
- `/lwe combat stage champion`: Campeão Elite de uma Cidade (com arma única se o Simply Swords estiver instalado) e 2
  guardas contra 5 soldados Pillager veteranos. Mostra no chat a arma de cada um.
- `/lwe combat stage goblinrout`: 7 Goblins contra o Campeão e 5 guardas, para ver a fuga do bando.

### Testes automáticos
- `./gradlew :lwe-sim:test`: todos passam (testes novos: tartaruga não fica trocando no choque, recuo com memória,
  desfeita rápida não zera a conta, voltar para a formação que acabou de deixar).
- `./gradlew :lwe-neoforge:runGameTestServer`: os testes de combate passam. Falham só testes de fora do combate: o do
  criador com a vaca (já conhecido como instável) e, uma vez em duas, o do tempo livre dos moradores (parte das vilas).
- `./gradlew :lwe-neoforge:runGameTestServerSwords`: os 11 testes de combate passam com o Simply Swords.

### Como repetir o teste visual com o pack
1. Baixar os mods (`ferramentas/testes/fetchall.py`) e montar uma pasta de cliente com todos eles (mods de servidor e de
   cliente), menos Essential, Shoulder Surfing, CinematicShoulderFix e do_a_barrel_roll, e menos o jar do nosso mod (o
   cliente de teste usa o código do projeto).
2. Copiar um mundo (por exemplo o do servidor de teste, plano) para `<pasta>/saves/preview` e ligar os comandos no
   `level.dat` (`allowCommands = 1`).
3. Com o Xvfb ligado: `DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 ./gradlew :lwe-neoforge:runClient -PlweClientDir=<pasta>
   -PlweXmx=9G -PlwePreview=<roteiro>` (roteiro de exemplo: `ferramentas/testes/roteiro-combate-pack.txt`; gravação:
   `ferramentas/testes/rec-roteiro.sh <log> <saida.mp4>`).
4. Para ver os golpes no registro: `debugLogging = true` em `config/better_mob_combat_reimagined-server.toml`.
5. Neste ambiente o Maven Central às vezes responde "pedidos demais" (429); um espelho em `~/.gradle/init.d` resolve
   (não muda nada no projeto).

### Achados para outras partes (não mexi)
- O Better Mob Combat do pack controla o ritmo do golpe de **todos** os mobs, inclusive os nossos (espera de 10 ticks
  antes do golpe e 7 a mais depois). No pack os lutadores batem um pouco mais devagar do que nos testes sem o pack.
  Não é erro; se o dono quiser golpes mais rápidos, é na configuração do Better Mob Combat.
- Na batalha grande com o pack, os Pillagers venceram com folga duas vezes. Pode ser o equilíbrio das armas de outros
  mods (os Pillagers pegam armas maiores). Vale observar mais antes de mexer.

## Usar as construções a seu favor (2026-12-16)

Pedido do dono: "eles ganharem mais alcance que o padrão quando estão em cima de uma estrutura alta ou em cima de um
morro [...] Os guardas esperam atrás do portão, e se não tiver portão eles esperam na frente dele fazendo uma barreira
[...] O mago também usa o muro de forma estratégica. Inimigos quebrando portões."

### Vantagem de altura
- Arqueiro, besteiro, vigia da torre e mago **alcançam mais longe de cima** e **menos de baixo para cima**.
- A diferença de altura precisa ser de pelo menos 1,5 bloco (um degrau não conta).
- De cima: **+4% de alcance por bloco**, no máximo +50%. O vigia (alcance 20 no plano) num muro de 10 blocos alcança 28.
- De baixo: **-3% por bloco**, no máximo -30%.
- Tudo configurável em `[combat]`: `highGroundBonusPerBlock`, `highGroundMaxBonus`, `lowGroundPenaltyPerBlock`,
  `lowGroundMaxPenalty` (0 desliga).
- O vigia agora mira contando a queda da flecha (a mesma conta do besteiro), para acertar de longe e do alto. A conta
  passou a tentar ângulos de até 80° para baixo (antes parava em 10°, e do alto do muro a flecha passava por cima).
- Mago no alto com o alvo ao alcance **não desce** para chegar perto.

### Procurar lugar alto
- Na luta, atiradores e magos procuram um lugar **pelo menos 3 blocos mais alto que o inimigo**, a até 14 blocos deles:
  passarela do muro, topo da torre, morro, telhado. Olham também os andares cobertos (passarela com telhado).
- O lugar precisa: dar para ficar em pé, ter caminho (escada de bloco ou rampa: o Minecraft não planeja caminho por
  escada de mão), o inimigo à vista e ao alcance de lá, e nenhum inimigo de perto a menos de 5 blocos.
- Lugares de tiro registrados pelas construções (ameias, topo de torre) valem mais.
- Cada lugar é de um atirador só. **Descem** se um inimigo de perto chega no lugar (o lugar fica proibido por 10 s) ou
  se o mago fica sem mana.

### Portão e muro
- **Com portão (fechado, aberto ou quebrado):** os guardas de corpo a corpo fazem fila **dentro, 4 blocos para trás do
  portão**, mais larga que o vão, escudos na frente: quem passar pelo portão dá de cara com a parede de escudos.
- **Sem portão construído (só a abertura):** a fila fica **do lado de fora, 3 blocos na frente**, como uma barreira.
- **Nunca no vão** (pedido do dono: no vão "fica tudo agrupadinho e parece que estão bugados").
- Cada guarda fica com o seu lugar (não trocam o tempo todo).
- **Atiradores e magos sobem no muro** perto do portão.
- **O mago** ataca quem está quebrando o portão e **cura quem segura o portão** (ferido abaixo de 60%). Sem o Iron's,
  joga poção de regeneração no aliado; com o Iron's, lança a magia de apoio mirando no aliado.
- **Inimigos com a vila fechada:**
  - Pillagers e Ogros **batem no portão** até quebrar. Força do golpe: Ogro 4, machado 2, resto 1. Um portão de 6
    blocos aguenta 36: um Ogro sozinho quebra em uns 15 segundos.
  - **Goblins não batem no portão:** vão para outra entrada (portão aberto ou quebrado); sem outra, esperam a uns 8
    blocos provocando.
  - **Atiradores inimigos miram em quem está no muro.**
- Só quebram os blocos registrados como portão (nunca o muro, nunca construção de jogador). A vila repõe pela obra.
  Configuração `gateBreaking` (desligado: batem, mas não quebra).
- Quando o inimigo chega a 40 blocos de um portão, o combate **pede à vila para fechar os portões**; 10 segundos sem
  inimigo, deixa abrir.

### Combinado com o chat das construções
- Registro em `combat/site/`: `DefenseSite` (portões, lugares de tiro, escadas/rampas, topos de torre) e `GateInfo`
  (centro, lado de fora, largura, blocos do portão, se é do Create, estado). `DefenseSites.register` e `unregister`.
- Pedido de fechar: `DefenseSites.addCloseListener`. Aviso de portão quebrado: `DefenseSites.addBrokenListener`.
- Portão do Create: os blocos não somem; o chat das construções decide.
- Enquanto as muralhas deles não chegam, testei com muros e portões montados nos testes.
- Para o chat das naves ("se soltar quando preso"): `CombatBrain.holdsPosition` diz quem está parado de propósito pelo
  combate.

![Cerco visto de fora: Ogro no portão, besteiros no muro, portão quebrado](img/combate/cerco-de-frente.jpg)

Vídeo: [cerco com o pack inteiro](video/combate-cerco-portao.mp4). Depois de entrar pelo portão quebrado, alguns Ogros e
Goblins sobem a rampa de dentro atrás dos besteiros do muro (pergunta para o dono: deixar assim?).

### Como ver
- `/lwe combat stage siege`: muro com portão, rampas e lugares de tiro; dentro 4 guardas, 2 besteiros e 1 mago; fora 2
  Ogros e 6 Goblins.
- Testes novos no jogo (arena alta `arena_tall`): vigia no alto alcança mais, no chão não; besteiro sobe o morro;
  besteiro sobe no muro; guardas na fila atrás do portão fechado (e o pedido de fechar); Ogro quebra o portão; fila na
  frente da abertura sem portão; Goblins vão para a outra entrada. Todos passam (74 testes no jogo).
- Na simulação: `HighGroundTest`, `HighSpotTest`, `GateTacticsTest`.

## Incursão em estrutura perigosa (2026-12-16)

Pedido do dono (pelo chat das vilas): vila perto de ruína, masmorra ou estrutura de mod aproveita o lugar. Se tiver
gaiola de monstros (spawner) e a vila ainda não tem força, **tapa as entradas**; quando tiver soldados e equipamento,
**entra, quebra os spawners e põe tochas**.

Divisão combinada: o chat das vilas acha a estrutura, decide quando ir e conta o saque; o combate faz a ida
(`combat/raid/DungeonRaid`).

- **Força da vila:** cada lutador vale 1, mais meio ponto por patente e meio por material da armadura. Limpar exige
  força de pelo menos 3 por spawner; com menos, a vila tapa.
- **Tapar:** o pelotão (2 a 6 soldados) vai até cada entrada, fica do lado de fora e fecha o vão (até 3x3) com
  pedregulho do estoque e, quando acaba, com tábua, um bloco a cada 0,4 s, como um jogador. Sem nenhum dos dois, desiste
  e avisa (em números, não gasta nada se não dá para tapar tudo).
- **Limpar:** o pelotão entra, luta com o que aparecer (a luta de sempre), e um soldado quebra cada spawner em 5 s,
  com as rachaduras aparecendo; depois põe uma tocha do estoque do lado.
- **Longe dos jogadores:** tudo em números (chance pela força, mortos de verdade quando a força é pouca). Os blocos
  só mudam quando o lugar carrega sem ninguém olhando. Nunca força carregamento de chunk.
- Avisos para a vila: `DungeonRaid.addResultListener` (tapado, limpo, sem material, recuou).
- Testes no jogo: vila fraca tapa a masmorra (9 pedregulhos do estoque, ninguém preso dentro); soldados quebram o
  spawner no tempo de um jogador e põem a tocha. Os dois passam. Na simulação: `RaidRulesTest`.
- Falta: o registro de estruturas do chat das vilas (`NearbyStructures`) chamar `DungeonRaid.request`; vídeo.

### Mudança pequena fora da minha área (incursão)
- `world/Founder.java`: a procura de lugar para fundar vila ignora o bloco barreira (bloco de administrador). Com as
  arenas altas dos testes de combate ao lado, o teste "campo de grama serve" via a barreira do vizinho como construção.
- Teste instável de outra parte: "a lápide não achou lugar" (vida da vila) pinta grama numa área grande em volta e
  procura lugar a 20 blocos, então depende do teste que fica ao lado. Avisado ao chat das vilas.

## Aventureiros nas masmorras (2026-12-16)

Pedido do dono: grupos de aventureiros da vila vão às masmorras (Dungeon Crawl e as outras), abrem os baús, trazem
os recursos para a vila, ficam com o equipamento mágico bom (armadura, anel, amuleto), mandam o item amaldiçoado para
alguém tirar a maldição, andam de mochila cheia, e quem mexer na mochila leva o troco.

- **Ida:** `DungeonRaid` no modo aventura. O grupo limpa os spawners (se tiver) e depois vai baú por baú, do mais
  perto da entrada para o mais perto do anterior (assim desce os andares em ordem). Só olha baús em pedaços já
  carregados.
- **Abrir o baú:** chega perto, abre a tampa com o som, olha 1 segundo e pega tudo. **Baú do Lootr** (cada jogador tem o
  seu saque): o NPC ganha a cópia dele, sorteada pela mesma tabela; o saque dos jogadores fica intacto.
- **Avaliar:** cada item passa por todos do grupo:
  - armadura ou arma melhor que a dele (proteção ou dano, mais meio ponto por nível de encantamento) e **sem maldição**:
    veste e fica com ela;
  - anel, amuleto, cinto (Curios: Artifacts, Relics, Iron's Jewelry...): põe se tiver vaga;
  - item com maldição: **ninguém veste**.
- **Equipamento pessoal:** o que cada um achou fica com ele (salvo em `world/data/livingworld_loot.dat`, separado do save
  principal). O guarda não troca de volta pelo equipamento padrão da vila.
- **Volta:** o comum (pão, ouro, pedra...) vai para o estoque da vila. O especial (encantado, de mod) vai para a
  **tesouraria** da vila (no mesmo arquivo), para vender, forjar ou equipar alguém depois. Item amaldiçoado: se a vila
  tem mago, ele **tira a maldição**; senão fica guardado amaldiçoado.
- **Mochila:** quem carrega o saque ganha uma mochila do Sophisticated Backpacks (se instalado) e fica com ela. Quem
  desenha a mochila nas costas é o próprio mod (método público dele, por reflexão).
- **Mexer na mochila:** jogador agachado, por trás do NPC de mochila, clica nele: o NPC percebe e leva o item da mão do
  jogador para a vila. De frente não acontece nada. Configuração `backpackTheft`.
- **Fica com o chat das vilas:** achar as masmorras, decidir quando mandar o grupo, vender o saque no mercado, o prédio da
  guilda e o ferreiro forjar armas melhores com os itens.
- Testes no jogo: o grupo abre o baú, veste o peitoral de diamante, não veste o capacete amaldiçoado, pão no estoque e
  capacete na tesouraria; mexer na mochila por trás rouba, de frente não. Todos passam (78 testes no jogo).
- Cena: `/lwe combat stage dungeon`. Gravada com o pack inteiro: o Guarda Caio vestiu o peitoral de diamante e a espada
  encantada, o Guarda Davi abriu o baú (5 itens), e a mochila apareceu nas costas.

![Aventureiros na masmorra](img/combate/aventureiros-masmorra.jpg)
![Aventureiro com peitoral de diamante e mochila](img/combate/aventureiro-mochila.jpg)

Vídeo: [aventureiros na masmorra](video/aventureiros-masmorra.mp4).
- Também: o mago sem Iron's não joga mais veneno em morto-vivo (zumbi não sente veneno); o boneco dos testes não pega fogo
  no sol (dava acerto falso).

## Aventureiros no Dungeon Crawl de verdade (2026-12-17)

Pedido do dono: "tem que ter as outras dungeons do Dungeon Crawl lá, deles fazendo assim, procurando recursos nela.
Quando eles veem que a coisa ficou feia, eles voltam."

Testado no servidor com o pack inteiro, numa masmorra do Dungeon Crawl gerada no mundo (97 spawners, 151 baús, andares
descendo de y 63 até y -40). O que precisou mudar:

- **Achar a masmorra:** quando a estrutura não está registrada no mundo (masmorra colocada por comando, ou de outro
  mod), a vila acha pelos spawners: spawners perto no plano (até 32 blocos) e em qualquer andar viram uma masmorra só.
  Comando `/lwe combat dungeons` lista as masmorras perto, quantos spawners e baús dá para alcançar a pé e por onde se
  entra.
- **Mapa da masmorra (`DungeonRoute`):** o caminho do jogo só enxerga uns 30 blocos; a masmorra desce 60 ou mais. O
  grupo faz um mapa de todos os lugares onde se pisa, **a partir de onde está** (antes começava de qualquer chão de fora,
  e o telhado da torre também é "chão" visto de cima), e desce de trecho em trecho. O mapa:
  - mede **meia altura** como o jogo: a escada em espiral do Dungeon Crawl tem degrau virado em cima da cabeça, e o mapa
    achava que ninguém cabia ali;
  - **nada**: atravessa água na superfície e sobe na beirada (a porta da torre desta masmorra dava para um lago). Na
    incursão o NPC boia e dá o impulso para sair da água, como o jogador; antes ele afundava e se afogava;
  - **quebra grades de ferro** só quando não tem outro jeito (a sala no fim da escada é fechada com grades); o caminho
    usa a porta de verdade sempre que dá;
  - nunca lê pedaço do mundo que não está carregado.
- **Aventureiro vai atrás do tesouro:** abre os baús do mais perto para o mais fundo (antes quebrava todos os spawners
  primeiro e o tempo acabava sem abrir nenhum baú). Quem limpa spawners é a incursão de limpar.
- **Volta:** quando acaba, quando o tempo acaba (10 minutos) ou quando **a coisa fica feia** (vida média abaixo de 40%
  ou metade do grupo morta), o grupo **sobe de volta pelo mesmo caminho** antes de ir para casa, com o que já pegou.
- **Tapar** (vila fraca): a boca da masmorra é achada no mapa (o primeiro passo coberto no caminho que desce) e é
  fechada 3x3.
- **Uma incursão por vila** de cada vez (antes o mesmo soldado ia a três masmorras ao mesmo tempo). "Deu certo" sem ter
  alcançado nada agora é `UNREACHABLE` (sem caminho), não sucesso.
- **Armadura de cavalo:** um guarda "vestiu" armadura de cavalo achada no baú; agora só armadura de gente é vestida (a
  de cavalo vai para o estoque).

Resultado no servidor (sem jogador perto da masmorra, então os spawners ficaram parados): **11 baús abertos em 10
minutos**, nos andares 26, 25, 17 e 16; os guardas vestiram botas de cota de malha, calça de couro, espada de ferro;
quebraram grades no caminho; ninguém morreu; no fim do tempo subiram de volta. Numa rodada anterior (antes do ajuste da
água) a coisa ficou feia de verdade: dois guardas morreram e o grupo voltou (`RETREATED`).

Comandos para testar: `/lwe combat stage adventure` (acampamento com 4 guardas onde você está) e depois
`/lwe combat adventure explore` (ou `seal` para tapar; sem nada, a vila decide pela força). Jogador em modo espectador
também conta como "alguém olhando" (antes a aventura era resolvida em números quando só tinha a câmera perto).

Gravado com o cliente do pack: o grupo atravessa o lago nadando até a porta da torre, desce a escada e abre os baús do
primeiro andar (o Guarda Elias abriu 4 baús: 17, 9, 8 e 7 itens; o Guarda Bento pegou um machado de pedra).

![Guardas chegando nadando na porta da torre](img/combate/dc-porta-do-lago.jpg)
![Guarda de mochila nadando no lago](img/combate/dc-nadando.jpg)
![Guarda armado numa sala da masmorra](img/combate/dc-guarda-na-sala.jpg)

Vídeo: [aventureiros no Dungeon Crawl](video/aventureiros-dungeon-crawl.mp4).

### Pensando em qualquer mundo (2026-12-17)
O dono lembrou: cada jogador joga num mundo próprio, gerado ao acaso; não adianta acertar só o mundo de teste. Por isso
os casos que apareceram no meu mundo viraram **testes automáticos que montam o cenário do zero**:
- **Porta do outro lado de um lago** (`adventurersCrossAPondToTheDoor`): lago de 2 de fundo cortando o caminho, sala
  com a porta um bloco acima da água. O grupo nada, sai pela porta, abre o baú, ninguém se afoga.
- **Masmorra embaixo da terra** (`adventurersWalkDownStairsToTheDungeon`): morro de pedra com uma escada descendo 10
  blocos até a sala do baú.
O teste do lago achou três defeitos gerais (valem para qualquer lago, rio ou pântano), todos corrigidos:
- o grupo "chegava" num ponto do caminho estando a 2 blocos dele, do outro lado da parede, e ia direto ao baú dando
  a volta na sala; agora precisa chegar de verdade (1,4 bloco, mesma altura);
- quem nada ia na diagonal e batia na quina da porta; agora segue o caminho bloco a bloco perto de degrau e porta;
- boiando com os pés na superfície o jogo nem sempre diz "na água", e o guarda ficava parado; agora nada como o
  jogador (braçada para o próximo bloco e pulo na beirada), sem perder o posto (antes a rotina da vila assumia e ele ia
  embora).
Resultado: 84 testes no jogo, os dois novos passam em duas rodadas seguidas; só falham às vezes os antigos instáveis.

### Junção do combate tático de 15/12
O branch `claude/lwe-combate-tatico` tinha 12 commits que não estavam aqui (aviso do chat Diálogo): golem aliado na
frente com o grupo de reserva, mago atrás da parede de escudos, defesa que segura a posição e só avança quando o inimigo
chega, ataque em formação, magos com todas as magias do Iron's sem ferir aliados, Simply Swords com todas as armas,
conjuração com a animação do jogador, mira do Zoltraak, cena `arsenal`, testes `PostureTest` e `SpellUseTest`. Juntei
tudo. Conflitos resolvidos assim: a formação usa o relógio novo (sem ficar trocando) junto com a postura e o golem; o
mago no alto do muro continua lá (o espaçamento do mago só vale no chão) e o alcance cresce com a altura; quem luta
levanta do banco e sai do "dormindo". Testes: regras todas passam; no jogo 82 testes, falham só 4 antigos que já
falhavam às vezes (vaca, guarda na casa do jogador, coletor olhando o zumbi, lápide). A rodada com o Simply Swords
falha igual antes e depois da junção (o Simply Swords recusa mandar uma mensagem dele para o jogador falso dos testes);
não é da junção.

## Magos (2026-12-16)
- **Cura em qualquer luta:** a cada segundo o mago procura o aliado lutador mais ferido (abaixo de 60%, até 16 blocos, à
  vista) e cura ele primeiro. Antes só curava quem segurava o portão. Teste no jogo: passa.
- **Contra dragões (9.9):** o mago tira as magias do mesmo elemento do dragão (o de fogo não sente fogo) e prefere o
  contrário (gelo contra o de fogo, fogo contra o de gelo e o de gelo negro; nada de raio contra o de raio). Testado nas
  regras (`DragonMagicTest`); falta ver contra um dragão de verdade (precisa do Ice and Fire e do Iron's juntos no teste).

## Correção: guardas sentados no meio da luta (2026-12-16)
O dono viu guardas sentados na masmorra e na formação. Causa: quando o morador senta (banco, refeição, roda em volta da
fogueira), o "sentado" fica ligado até 5 segundos, e ninguém desligava quando a luta começava; parado na formação, no
portão ou no posto, o modelo desenhava o guarda sentado. Agora quem está em luta ou segurando posição levanta na hora e sai
do lazer. Também: uma pose nova das mãos não herda mais o tempo longo da anterior. Teste no jogo: "guarda sentado levanta
para a luta" (passa).

## O que não foi testado ou falta

- **Cliente real com servidor dedicado:** o cliente de teste não entra no servidor dedicado do pack por causa de um
  detalhe da biblioteca owo no ambiente de teste (só no teste; o jogo normal não usa esse modo). Por isso o teste visual
  foi com o mesmo mundo aberto no cliente.
- **As armas não saem do estoque da vila** (a vila não precisa ter o ferro nem a espada guardados). É da economia,
  outra sessão.
- **Pillager com arma única:** a arma única bruta (Soulrender etc.) só aparece quando existir o Pillager bombado (seção
  7 do [19](19-o-que-falta.md)); hoje só o Campeão Villager é elite.
- **Longe dos jogadores** a guerra continua em números (como antes); as formações só existem perto deles.

## Mudanças fora da minha área (pequenas)

Em 2026-12-16:
- `lwe-neoforge/build.gradle` ganhou `-PlweXmx=6G` (memória do cliente de teste, que com o pack inteiro precisa de mais).
- `lwe-sim/.../life/LifeBook.java` (vida da vila): os mapas que vão no save (pais, migrações, luto, vilas adotadas,
  moradores antigos) passaram de `HashMap` para `LinkedHashMap`. Os dados não se perdiam, mas a ordem mudava ao salvar e
  carregar, e o teste do save (`worldDataSurvivesNbt`) falhava quando havia 3 ou mais pessoas de luto (os testes de
  combate novos matam mais lutadores). O formato do save não mudou; saves antigos abrem igual.
- `gametest/LweGameTests.java`: o teste do save agora diz qual parte voltou diferente.
- `entity/LookoutArcher.java`: o vigia mira contando a queda da flecha.

Em 2026-12-15:

- `entity/CivilianBody.java`:
  - o escudo passa pelo combate tático;
  - comportamento `TacticalMove` na luta;
  - besteiro no kit e escudo também para o Pillager;
  - arma do Simply Swords para veteranos;
  - equipamento no primeiro tick;
  - o alvo vale até 40 blocos em batalha.
- `entity/GuardGameTests.java`: os testes antigos pedem guarda de espada e escudo (não besteiro).
- `entity/LookoutArcher.java`: o vigia avisa quando está mirando (para o escudo de quem é alvo levantar).
- `core/LweConfig.java`: seção `[combat]`.
- `species/goblin.json`: profissão `warrior`.
- `lwe-neoforge/build.gradle`: Simply Swords como referência de compilação e a rodada de testes `run-swords`.

## Perguntas para o dono

1. Os arqueiros Villager ficam com **arco** (como está) ou com **besta**, igual aos Pillagers?
2. Os Goblins **catando itens do chão** podem pegar o que cai quando um jogador morre (não pegam o que o jogador
   jogou). Pode ou prefere desligar (`goblinLoot = false`)?
3. As vilas Goblin passam a ter **lutadores Goblin** (antes só os Ogros lutavam). Está certo assim?
