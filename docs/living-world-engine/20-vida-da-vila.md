# 20 — Vida da vila (lazer, família, cemitério, mudanças, festas)

Escrito em 2026-12-15 pela sessão das vilas (branch `claude/lwe-vilas-v1`). Itens 1.4, 1.5, 1.6, 2.2 e 2.4 de
[19-o-que-falta](19-o-que-falta.md).

## O que o jogador vê

### Folga de verdade (item 1.6 e 2.2)
No fim da tarde (folga) cada morador escolhe, a cada minuto, uma destas coisas. Quem é mais sociável conversa mais.
- **Sentar num banco**: escadas e lajes das casas (com chão firme, lugar para as pernas e sem ser beira de telhado)
  viram bancos. Ele anda até lá e senta, virado para a frente.
- **Roda de conversa**: chama um vizinho de folga (até 16 blocos) e os dois se encontram no meio do caminho. Até 4
  pessoas por roda. Quem fala mexe a mão; os outros olham para quem fala. **Cada fala passa um boato de verdade** da
  simulação (respeita o limite de conversas por dia).
- **Em volta da fogueira** (ou do sino, ou do centro da vila): em pé olhando o fogo ou sentado no chão, puxando
  conversa com quem está do lado.
- **Passear** pelas estradas da vila e entre as casas, com paradas para olhar em volta.

### Refeição junto
Na hora de comer, todos vão para a fogueira/centro, sentam (num banco perto ou no chão, em roda) e **comem sentados**.
Se o caminho for longo demais (20 s), come onde está: ninguém passa fome por causa do caminho.

### Nunca na água, nunca parado à toa
- Destino na água nunca vale: vai para o chão seco mais perto no caminho. Se o caminho todo é água (lago entre a vila
  e a mina), procura a **margem do outro lado** e atravessa nadando.
- Quem fica na água procura a margem até 24 blocos.
- **Rede de segurança**: quem fica 30 s parado sem motivo (sem dormir, comer, sentar, conversar, trabalhar no lugar,
  lutar ou estar num posto) escolhe outro lugar da vila e vai.
- O vigia anda pelo caminho até o pé da torre (antes ia em linha reta e podia atravessar o morro).

### Família (item 2.2)
- **Casal**: dois adultos solteiros da mesma espécie passam a viver juntos. O casamento marca **festa** no dia seguinte.
- **Nascimento**: casal + cama sobrando + comida guardada → nasce uma criança (no máximo uma por dia em cada vila).
- **Criança**: aparece menor (60%), não trabalha e brinca de pega-pega com outras crianças (corre atrás, depois foge),
  sempre perto da vila. Em 5 dias de jogo cresce e ganha a primeira profissão que não é de guarda.

### Morte, cemitério e luto (item 2.2)
- Morador que morre ganha um **túmulo de verdade** na beira da vila, sempre do mesmo lado, em fileiras: pedra (musgosa
  para Goblin/Ogro, ardósia para Pillager, tijolo lavrado para Villager), **vela acesa** em cima, montinho de terra e
  **placa com "Aqui jaz", o nome, a profissão e o dia**.
- A lápide só é posta em chão natural (nunca em construção, estrada ou bloco de jogador), com o lugar carregado e
  **sem ninguém olhando de perto** (quem chega encontra pronto).
- **Enterro**: no dia da morte, na folga, todos vão ao túmulo e ficam quietos olhando a lápide.
- **Luto**: o par, os pais, os filhos e dois amigos ficam 2 dias de luto e visitam o túmulo na folga.

### Feira e festa (item 2.2)
- **Feira** uma vez por semana (cada vila no seu dia): quem não é guarda larga o trabalho às 15h e a praça enche de
  rodas de conversa.
- **Festa** depois de casamento, de a vila subir de nível ou de colheita farta: igual à feira, e com alegria no ar
  (partículas de festa e notas musicais sobre a praça).

### Mercador de fora na feira (resposta do dono, 2026-12-15)
No dia de feira, a vila amiga mais perto manda **um mercador**: a caravana de comércio da sessão da economia, com o
carroceiro e o **burro de carga com baú**. Ele chega antes das 15h, **monta banca na praça** (fica lá oferecendo a
mercadoria a quem passa, com gesto de conversa) e **vai embora às 21h**. Uma caravana por feira, no máximo (a nave
mercante da sessão das naves pode vir também: uma de cada). Se a viagem leva mais de 8 horas, sai na véspera. Se a
vila amiga não tem nada útil para levar, não vem ninguém. O `/lwe settlement info` mostra "mercador de fora vindo".

### Quando o morador pode "pular" (resposta do dono, 2026-12-15)
Três níveis, decididos pela distância de visão do servidor, pela distância em que o jogo desenha o NPC e pela linha
de visão (`life/Sight.java`):
- **Jogador longe** (fora da distância de visão): viaja tranquilo, sem se preocupar com buraco ou parede.
- **Jogador perto, mas sem ver o NPC** (longe demais para o cliente desenhar, ou atrás de morro/parede): pode aparecer
  no lugar — sair do lago preso, passar o penhasco no caminho da mina, da caravana ou da mudança.
- **Jogador vendo**: só anda pelo caminho, de verdade.

### Vilas que já existiam no mundo (resposta do dono, 2026-12-15)
Quando o mod entra num mundo que já existe, as vilas do Minecraft (e as de mods marcadas como vila) **entram no
sistema** quando um jogador chega perto (`world/VillageAdopter.java`):
- A vila vira um povoado com nome e facção (Villagers).
- **Cada villager do jogo vira morador**: ganha memória, nome (o que ele já tinha, se tinha), facção e a profissão
  mais parecida (fazendeiro → fazendeiro, pescador → pescador, pastor e curtidor → criador, açougueiro → cozinheiro,
  armeiro/ferreiros → ferreiro, pedreiro → construtor, bibliotecário/cartógrafo/clérigo → comerciante; os outros →
  coletor). **O próprio villager continua sendo o corpo dele**: as trocas, a casa e a cama de sempre. O mod não cria
  outro corpo, então nada é duplicado.
- **Nenhum bloco é mexido.** As camas das casas que o jogo gerou contam como camas da vila e as casas contam para o
  nível. Obras novas só vão para terreno natural, nunca em cima das casas antigas.
- A vila ganha a reserva de comida de um povoado recém-fundado.
- Villager que morre vira morte na simulação (e túmulo); villager que nasce depois entra como morador. Villager
  nativo não sai em grupo de mineração (o corpo dele é o do jogo, que fica na vila).
- Vila sem ninguém (todos viraram zumbi) entra como ruína, que um grupo novo pode ocupar.
- Desliga com `founding.adoptOldVillages = false`.

Testado num mundo criado num servidor **sem mod nenhum** (Minecraft 1.21.1 puro, semente 12345, vila em -144, -832,
5 villagers) e depois aberto com o mod: a vila virou "Trigal" com 5 moradores, 4 camas e 60 pães; continuaram 5
villagers e nenhum corpo do mod; ao matar um villager, a Persona morreu e a vila ganhou 1 túmulo; depois de reiniciar,
nada foi adotado de novo nem duplicado.

### Crescer e encolher (item 2.4)
- **Fome**: vila com menos de meio dia de comida perde um morador por dia para a vila amiga (mesma facção, senão mesma
  civilização) mais perto, com cama e comida, até 2.000 blocos. Ele **vai andando** (com corpo perto de jogador, anda de
  verdade; longe, em números) e chega depois do tempo do caminho.
- **Refugiados**: vila que perde uma batalha em casa e fica com 3 moradores ou menos manda todos para a vila amiga
  mais perto.
- **Teto de povoados por região**: `founding.maxPerRegion` (padrão 4) numa região de `founding.regionSize` blocos
  (padrão 1024). Ruínas contam.

### Fundação automática (item 1.5)
Conferido no pack: um povoado Goblin surgiu sozinho a ~100 blocos de um jogador. Corrigido: rochedos do Terralith
(lajes, escadas e muros de pedra bruta), barro compactado e plantas de mods (som de planta) não contam mais como
"construção em volta" — antes nenhum povoado nascia no planalto do Terralith nem no prado do Biomes O' Plenty.

### Obra parada (item 1.4)
O tempo que uma obra está parada vai no save: a troca de madeira depois de 2 dias acontece mesmo se o servidor
reinicia todo dia.

## Rodada de 7 dias no pack (item 1.3, 2026-12-15)

Servidor com os 248 mods, 3 jogadores de teste, 4 povoados: Covil Torto e Brejo das Presas (Goblins, o segundo surgiu
sozinho), Forte Negro (Pillagers) e Vau das Pedras (Villagers). 7 dias de jogo seguidos (gametime 74.507 a 244.420),
acelerado (~30 ticks por segundo).

- **Nenhum erro do Living World no log** em 7 dias.
- **Problema grave achado:** em terreno acidentado, o grupo de mineração não saía da vila (o passo reto caía num
  penhasco e o jogo apagava o destino) ou caía num lago ao lado de um barranco de 7 blocos e ficava boiando. O grupo
  nunca desistia e segurava o construtor e o coletor: o Forte Negro passou a semana sem coletar nem construir, e o Vau
  das Pedras ficou sem pedra para terminar a casa. Corrigido: o passo da viagem é conferido pelo pathfinding (desvia de
  penhasco e lago), quem está na água sai pela margem baixa, e o grupo **desiste da mina** passado o triplo do tempo de
  caminhada e a vila escolhe outra.
- Vau das Pedras chegou a 307/323 blocos na casa do pescador e 111/153 na segunda casa (parado por pedra).
- 3 Pillagers do Forte Negro morreram juntos numa explosão de creeper logo depois da fundação (à noite).
- A troca de madeira não chegou a ser necessária: havia carvalho-escuro na região; faltava quem cortasse.

## Rodadas 2 e 3 (3 dias + 1,5 dia, com as correções)

- Vau das Pedras terminou a primeira casa, a do pescador ficou em 318/323 e a casa média chegou a 216/530; formou o
  primeiro **casal**, teve **dia de feira** e **festa de colheita farta**. Para virar Aldeia só falta a plantação.
- Forte Negro passou de 0 para 128/153 na casa (o grupo agora desiste de minas sem caminho).
- Parados sem motivo: 3 casos em 1,5 dia (antes ~12 por dia). Na água: 7 casos (antes ~20 por dia).
- Achado e corrigido: corpos nasciam e sumiam sem parar (8.910 em 3 dias) porque o surgimento media a distância no
  chão e a remoção media em 3D (jogador voando alto ou minerando fundo). Agora as duas usam a mesma régua: 11 corpos
  criados num dia.
- Achado e corrigido: o corte de árvores **carregava chunks** ao examinar uma árvore cuja copa passava para um
  chunk descarregado (travamento de até 6,5 s). Agora confere antes de ler, e não reexamina árvores de madeira que a
  vila não quer.

## Desempenho (item 1.8)

Medido em 2026-12-15 no servidor com o pack inteiro (248 mods, 4 núcleos), 3 jogadores de teste, 4 povoados, 27 NPCs,
1 dia de jogo acelerado (`/lwe diag`):

| O quê | Número |
|---|---|
| Tempo médio do mod por tick | **0,05 ms** (meta: abaixo de 5 ms) |
| Pior tick do mod | 65 ms (uma vez, ao derrubar uma árvore grande) |
| Corte de árvores | 0,48 ms por chamada (antes 4,7 ms) |
| Corpos (NPCs perto de jogador) | 0,08 ms por chamada |
| Levantamento da região | 1,5 ms por chamada, 281 chamadas no dia |
| Save do mod | 4,6 ms, 9 KB |

Ainda não medido: 10 jogadores reais, 20 povoados e 3 naves ao mesmo tempo (a máquina de teste tem 4 núcleos e o
pack sozinho já fica no limite com 3 jogadores gerando terreno).

## Comandos novos (administrador)

| Comando | O que faz |
|---|---|
| `/lwe diag idle` | quantos moradores ficaram parados mais de 1 min sem motivo ou boiando parados na água, e os últimos casos com coordenadas |
| `/lwe diag idle reset` | zera essa contagem |
| `/lwe found near <facção>` | procura sozinho um lugar bom até 96 blocos e funda um povoado; se nenhum serve, diz os motivos mais comuns |
| `/lwe settlement info` | agora tem a linha **Vida**: casais, crianças, túmulos, festa ou feira de hoje, quem está de mudança |
| `/lwe testplayer add/remove <nome>` | só servidor de teste (`debug.testPlayers = true`): jogador falso para testar sem ninguém conectado |

O log do servidor recebe, a cada 5 minutos, um resumo se houver alguém parado sem motivo ou na água.

## Como testar

- Simulação: `./gradlew :lwe-sim:test` (testes novos: `FamilyLifeTest`, `ConstructionTest.stalledDaysSurviveSaveAndLoad`,
  teto por região em `FoundingTest`).
- Dentro do jogo: `./gradlew :lwe-neoforge:runGameTestServer` (testes novos: `LeisureGameTests` — folga e jantar —
  e `FamilyGameTests` — lápide com nome e corpo de criança).
- No pack: servidor de teste com `debug.testPlayers = true`, `/lwe testplayer add Vigia1` perto de uma vila e
  `/lwe diag idle` de vez em quando.

## Onde está no código

| Parte | Arquivo |
|---|---|
| Folga, refeição, enterro, festa, crianças brincando, andar sem entrar na água | `lwe-neoforge/.../life/VillageLeisure.java` |
| Fiscal de parados e de quem boia | `lwe-neoforge/.../life/IdleWatch.java` |
| Lápides do cemitério | `lwe-neoforge/.../life/GravePlacer.java` |
| Família, túmulos, luto, mudanças, feira e festa (números, vai no save) | `lwe-sim/.../world/LifeService.java`, `lwe-sim/.../life/LifeBook.java` |
| Poses de sentar, comer sentado e conversar (Goblin e Ogro) | `art/leisure_anims.py` (rode de novo depois de `goblin.py`/`ogre.py`) |
| Poses de sentar e conversar (Villager e Pillager, modelo de jogador) | `client/VillagerPlayerModel.java` |
| Jogador de teste | `core/TestPlayers.java` |

Eventos novos na simulação, para a crônica (sessão B) usar: `Funeral`, `Married`, `Born`, `GrewUp`, `Migrated`.

## O que falta

- Feira: o mercador ainda não vende ao jogador pela banca (só troca com a vila).
- Casamento: o casal ainda não escolhe uma casa só para os dois (dormem em qualquer cama da vila).
- Crianças só aparecem menores; não há modelo próprio de criança.
- Refugiados sem vila amiga por perto ficam onde estão (não fundam vila nova).
- Lápide de Ogro usa a mesma pedra do Goblin.
