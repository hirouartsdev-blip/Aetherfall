# 15 — Mineração em grupo e evolução da vila (2026-12-13)

Pedido do dono do pack: as vilas precisam minerar em grupo, crescer de nível, manter guardas e deixar
suprimentos prontos para quem chega.

## Mineração em grupo

- Pedra, carvão, ferro e cobre **não saem mais da coleta comum**: só de mineração (`"mined": true` em
  `gatherables/*.json`). Madeira, areia e frutas continuam na coleta comum.
- **Quando:** uma vez por dia, a vila confere o que falta (meta de estoque + o que as obras pedem + a reserva
  do nível). Se falta pedra ou minério, manda um grupo.
- **Quem vai:** 2 ou 3 trabalhadores (coletores primeiro, depois carregadores). Se a vila tem pelo menos 2
  lutadores em casa, 1 vai de escolta; o outro fica protegendo a vila. Levam comida do estoque.
- **Aonde:** o levantamento da região agora acha **lugares para minerar**: pedra exposta ao lado de ar
  (encosta, paredão, boca de caverna), com chão para ficar de pé. Conta também os minérios vistos ali.
  Escolhe o melhor por pedra exposta + minério (minério vale 6×), descontando a distância (até 160 blocos).
  Se o levantamento não achou nada, abrem uma pedreira rasa logo fora da vila.
- **Quanto tempo:** 6 horas de jogo cavando, **de dia ou de noite** — não voltam porque escureceu. Voltam antes
  se a carga encher (64 por trabalhador).
- **Longe dos jogadores (em números):** cada hora de trabalho vai para o que mais falta, pesando o que existe
  no lugar (rocha sai em qualquer lugar; minério conforme o que se viu ali, mais um pouco achado cavando).
  A cada hora há 12% de chance de topar com 1 a 3 monstros; a luta é resolvida como as batalhas da guerra:
  a escolta luta inteira, os trabalhadores pela metade. Quem perde foge e larga metade da carga.
- **Perto de um jogador (de verdade):** os trabalhadores andam até o lugar e quebram blocos reais (2,5 s de
  picareta por bloco). Só blocos naturais: rocha do subsolo e os minérios. O bloco tem de estar exposto e
  **tudo em volta dele tem de ser natural** — uma pedra encostada numa tábua (parede de alguém) nunca é cavada.
  Nada dentro de um assentamento e só em chunks já carregados. O bloco some sem soltar item; vai para a carga.
  A escolta ronda o lugar e luta com os monstros de verdade (a IA de combate que já existia).
- **Na volta:** a carga entra no estoque pelo livro-caixa (`GATHERED`).
- **Salvo no mundo:** os grupos fora de casa (`expeditions` no save, campo opcional: saves antigos abrem).
- Quem está fora (tropa ou mineração) não conta como trabalhador em casa.

Configuração `[mining]`: `enabled`, `workers`, `workHours`, `maxDistance`, `dangerPerHour`, `carryPerWorker`.
Comandos: `/lwe mine list`, `/lwe mine send` (o assentamento onde você está manda um grupo agora).

## Evolução da vila

| Nível | Moradores | Casas | Prédios | Guardas | Comida guardada | Raio | Teto de moradores |
|---|---|---|---|---|---|---|---|
| Acampamento | — | — | — | 0 | — | 24 | 10 |
| Aldeia | 6 | 2 | lavoura | 1 | 2 dias | 32 | 18 |
| Vila | 12 | 4 | + oficina | 2 | 3 dias | 48 | 32 |
| Cidade | 24 | 8 | + torre de vigia | 4 | 4 dias | 64 | 60 |
| Capital | 48 | 15 | + biblioteca e templo | 8 | 5 dias | 96 | 120 |

- Sobe **um degrau por dia** no máximo, só com tudo cumprido ao mesmo tempo. Cai um degrau quando os moradores
  ficam abaixo de 60% do mínimo do nível (guerra, fome). O raio só cresce.
- O planejador de obras pede primeiro os prédios que o próximo nível exige; depois os extras; e por fim
  **camas sobrando** para quem vai chegar (até o teto do nível).
- **Guardas:** se faltam guardas para o nível, coletores, carregadores ou comerciantes viram guardas (a
  profissão armada da espécie). Nunca mais que 1 guarda para cada 3 moradores.
- **Moradores novos** (como as casas de Terraria): com cama sobrando, abaixo do teto, com a comida guardada que
  o nível pede, há 50% de chance por dia de chegar alguém da espécie mais comum da vila. Quem chega vira guarda
  se faltar guarda; senão pega a primeira profissão não armada da espécie, e a troca de ofícios ajusta depois.
- **Reserva de suprimentos para quem chega:** cada nível guarda flechas, pedra, madeira e ferro (ex.: Vila: 48
  flechas, 64 pedras, 32 troncos, 4 ferros). O que falta da reserva entra no que a vila precisa juntar, então
  coletores e mineiros a enchem aos poucos. Quem chega pega do estoque comida para 2 dias e, se for guarda, 16
  flechas. Tudo passa pelo livro-caixa.
- Comandos: `/lwe settlement info` (nível, o que falta para subir, por que ninguém chega, reserva),
  `/lwe settlement tier <nível>`, `/lwe settlement arrive`.

## Testes

- Simulação: `MiningTest` (12) e `VillageTest` (11), dentro dos 105 testes da simulação. Incluem: sai com 2-3 +
  escolta só se ficar 1 guarda em casa; trabalha a noite toda; com escolta segura mais lutas e os trabalhadores
  se ferem menos; a coleta comum não dá mais pedra; salvar e carregar; vila sobe só com tudo cumprido, cai ao
  perder gente, guardas por nível, morador novo só com cama e comida, guarda novo pega flechas, a reserva vira
  pedido, a vila cresce sozinha em 20 dias.
- Dentro do jogo: `MiningGameTests` — dois Villagers cavam à meia-noite um paredão com carvão; o carvão e a pedra
  vão para a carga; a pedra encostada numa tábua fica. 19 de 19 testes do jogo passando.

## Limites conhecidos

- O levantamento só vê cavernas até 24 blocos abaixo da superfície nas colunas de amostra; caverna funda e
  fechada não é achada (de propósito: não carregamos nada e é barato).
- Com corpo, os mineiros podem cavar a borda de um morro natural perto da casa de um jogador se não houver
  nenhum bloco de jogador encostado; só não cavam dentro de assentamentos.
- A reserva usa `oak_log`; numa floresta de abeto a vila junta abeto e a reserva de carvalho fica incompleta
  (fica junto com a "madeira da região nas construções").
- Flechas ainda não são fabricadas (não há receita no livro de materiais): a reserva de flechas só enche por
  saque, troca ou administrador. Fica para as unidades novas da Fase 5.

## Animais levados na guia até o estábulo

- Perto de um jogador, o **criador** (profissão de rebanho) de uma vila com **estábulo pronto** procura um animal
  selvagem de uma espécie que a vila ainda não tem casal (vaca, porco, ovelha, galinha) a até 32 blocos, vai até
  ele, **põe a guia** e leva devagar até o estábulo. Lá solta o animal, que entra andando no estábulo e passa a ser
  da vila (marca salva no próprio animal) e a contar no rebanho.
- Nunca pega animal com nome, preso em guia de alguém, com dono (lobos, gatos) ou de outra vila. Desiste se o
  animal morrer, sumir, ficar a mais de 48 blocos ou se demorar mais de 2 minutos.
- **O estábulo segue a conta do rebanho:** com um jogador a até 64 blocos, se a vila abateu um animal na conta, um
  animal marcado some do estábulo (a carne já entrou no estoque); se nasceu, aparece um. No máximo 4 de cada espécie
  aparecem de verdade; o resto do rebanho fica só na conta, para não encher o mundo de bichos.
- Se alguém matar um animal da vila, ele sai do rebanho.
- Longe dos jogadores, a captura continua em números como antes.
- O levantamento da região não conta animais da vila como selvagens.
- Teste dentro do jogo: `HerdGameTests` — um criador Villager põe a guia numa vaca e leva até o estábulo; ela vira
  da vila e entra no rebanho. Os testes de mineração e de estábulo rodam em lotes próprios (sem outros testes ao
  lado). 20 de 20 testes do jogo passando.
- **Limite:** se um jogador levar embora na guia um animal da vila, o estábulo vai repor um na conta (o rebanho não
  sabe do roubo). Roubo gerar memória fica junto com o depósito (E6d).

## Teste no servidor com o pack completo (2026-12-13)

- Os 50 assentamentos do mundo de teste começaram a minerar sozinhos ao ligar o servidor.
- Achado e corrigido: o servidor confere os grupos a cada 200 ticks e cada conferência contava uma hora inteira de
  perigo e de trabalho (130 lutas com monstros em 51 viagens). Agora a chance e o trabalho são proporcionais ao
  pedaço de hora; há um teste que compara conferir a cada hora e a cada 200 ticks.
- Vila nova num morro (windswept hills, -1936 -528): o levantamento achou **12 lugares para minerar**, além de
  carvão, ferro e cobre na região. O grupo (3 + 1 escolta) foi até uma encosta de pedra a 110 blocos (conferido no
  mundo: pedra exposta ao lado do ponto) e voltou em ~6 minutos reais com 70 pedras e 8 carvões.
- A área foi mantida carregada com `/forceload` só neste mundo de teste; o mod nunca força carregamento.


## Vila pequena, noite e creepers (2026-12-13)

O teste de 21 dias no cliente mostrou três problemas:

- **Ninguém voltava a minerar:** o grupo precisava de 2 coletores ou carregadores, e a vila tinha 1. Agora, numa vila
  pequena, qualquer morador que não seja guarda vai junto. O construtor fica se houver obra, e ninguém vai se a
  vila tiver menos de 1 dia de comida. Teste: `MiningTest.aSmallVillageWithOneGathererStillSendsMiners`.
- **Moradores morrendo de noite:** 5 de 8 morreram para creepers, zumbis e um Enderman. Mudanças:
  - De noite, cada morador vai para uma cama das construções da vila; só conta cama que está de fato no mundo.
    Sem cama, dormem juntos perto do centro. Teste: `BuildGameTests.bedsCountOnlyOnceTheyAreInTheWorld`.
  - Todos fogem de creeper a partir de 12 blocos, até o guarda, que não parte mais para cima dele.
  - Enderman e outros neutros só são ameaça quando estão bravos.
- **Pedras novas:** andesito, diorito, granito, tufo, ardósia, calcita, ametista e lama só são mineradas quando uma
  obra pede (meta de estoque 0), e cada uma conta só o seu bloco.

## Povoados que surgem sozinhos

- **Tipos de povoado em `data/<ns>/livingworld/founding/*.json`:** facção, biomas (id ou `#tag`), peso, moradores
  (espécie, ofício e quantos), nomes e comida dos primeiros dias. Hoje são três:
  - `villager_camp`: Guilda Mercante, em biomas de vila do Minecraft, campina e floresta.
  - `goblin_camp`: Clã Presa-de-Musgo, com Goblins e Ogros, em floresta, taiga, selva e pântano.
  - `pillager_camp`: Legião Pillager, com um Goblin lavrador, em biomas de posto Pillager, floresta escura e taiga.
- **Quando:** a cada `intervalMinutes` minutos reais (padrão 15), perto de um jogador escolhido ao acaso, entre
  `playerMinDistance` (96) e `playerMaxDistance` (160) blocos dele. Assim ninguém vê o povoado aparecer.
- **Onde:** só em área já carregada (o mod nunca carrega chunk para isso), a pelo menos `minDistance` (400) blocos
  de qualquer outro assentamento, e com o terreno certo:
  - num raio de 14 blocos, só coisa natural (árvore e água contam), nenhum bloco de jogador;
  - no meio, chão firme, sem água e com no máximo 5 blocos de desnível.
- **Limites:** no máximo `maxSettlements` (24) assentamentos no servidor; também respeita o limite de NPCs. Tudo
  fica na seção `[founding]` da configuração do servidor.
- **Comandos de administrador:** `/lwe found here` (funda onde você está, se o terreno servir) e `/lwe found now`
  (uma rodada agora, perto de um jogador).
- **Limitações:**
  - Os Pillagers não têm lavrador próprio; o Goblin lavrador e a comida de 16 dias seguram o começo.
  - Os humanos ainda não fundam povoados.
  - Falta teste no servidor com o pack completo.

## Mineiros fogem, feridos saram e construtor busca material (2026-12-13)

O vilarejo de teste perdeu os dois coletores numa ida à mina (luta em números, sem escolta) e a casa
parou esperando terra e tronco que ninguém mais buscava. Mudanças:

- **Mina sem escolta:** quem só sabe cavar não luta. Ao topar com monstros, o grupo corre para fora,
  larga metade da carga e cada um leva um ou dois golpes (10% a 35% da vida). Só morre quem já estava
  muito ferido. Teste: em 60 grupos de 2 sem escolta, no máximo 1 em 20 morre.
- **Mina com escolta:** a escolta luta enquanto os trabalhadores recuam. Se ela vence, ninguém mais se
  fere; se cai, os trabalhadores fogem como acima.
- **Feridos saram:** longe dos jogadores, quem está alimentado recupera 1,5% da vida por hora (o dobro
  dormindo), uns dois dias para quem quase morreu. Com corpo, o NPC sara meio coração a cada 10 segundos
  fora de luta.
- **Construtor de vila pequena:** com a obra parada por falta de algo que se colhe na região (terra,
  tronco, areia), metade das horas ele mesmo vai buscar. O ofício não muda.
- **Fundação:** plantas de outros mods (lavanda alta do Biomes O' Plenty e outras flores altas) contam
  como mato; plantação de trigo, batata etc. conta como de alguém e impede a fundação por perto.

## Terceiro vilarejo de teste: virou Aldeia no dia 8 (2026-12-13)

Mesmo lugar e mesmos 8 Villagers dos testes anteriores, com as correções acima (guarda armado, fuga da
mina, construtor buscando material e minerando, guardas do próximo nível). Fotos em
`img/vilarejo-3-dia-a-dia.jpg`.

| | Vilarejo 2 (antes) | Vilarejo 3 (com as correções) |
|---|---|---|
| Mortes em 21 dias | 5 de 8 (2 zumbis na 1ª noite, 2 mineiros, 1 creeper/outro) | **nenhuma** |
| Casas prontas | 2 (dia 10) | 4 (dia 8) + horta |
| Nível | Acampamento | **Aldeia no dia 8** |
| Mineração | grupo inteiro morto no dia 2 | 14 idas, fugiu de monstros 7 vezes sem perder ninguém |

Problema que sobrou: do dia 8 ao 21 a horta grande ficou parada esperando 38 sementes de trigo (a vila
planta cenoura). Corrigido depois do teste: a plantação desenhada na planta não cobra semente e nasce como
broto; a lavoura da vila já desconta a semente quando planta. Sem a horta pronta, o planejador não chegou a
pedir casas com camas sobrando, então ninguém novo chegou (8 camas, 8 moradores).

## Quarto vilarejo de teste: mineiros empacados no caminho (2026-12-13)

- Até o dia 12: casa do pescador e casa pequena prontas; a casa média parou em 455/530 esperando
  71 pedras e 3 tochas.
- A pedra não sumia: as 40 pedras da primeira ida entraram na casa média antes de ela aparecer
  no status. O problema era o grupo seguinte, que saiu no dia 9 e **nunca chegou à mina**: os
  corpos ficaram parados no caminho (a mina estava a ~170 blocos, com rio e morro no meio).
- Em 6 idas, 5 toparam com monstros e fugiram (a chance era 12% por hora de trabalho, ~54% por ida).

Correções:
- **Grupo empacado**: cada mineiro mede se está chegando mais perto da mina. Se em 30 segundos não
  chegou 2 blocos mais perto, desvia para um lado; se não tem nenhum jogador a menos de 32 blocos,
  passa o obstáculo (aparece 24 blocos adiante, no chão, só em chunk já carregado e nunca na água).
- **Monstros na mina**: chance padrão baixou para 5% por hora (~26% por ida). Ajustável em
  `[mining] dangerPerHour`.
- Teste novo (`ConstructionTest.buildersGoMiningWhenTheHouseWaitsForStone`): vila só com
  construtores e carga pequena; a casa só fica pronta porque eles mesmos vão minerar. Sem a correção
  do construtor minerador, o teste falha (a casa nunca recebe a pedra).

## Quinto vilarejo de teste: Aldeia no dia 8, ninguém morreu (2026-12-13)

| | Vilarejo 3 | Vilarejo 5 |
|---|---|---|
| Mortes | 0 | 0 |
| Idas à mina | 14 (7 fugiram) | 22 (6 fugiram) |
| Virou Aldeia | dia 8 | entre os dias 6 e 8 |
| Prontos no dia 21 | 4 casas (plantação parada em 131/173) | 4 casas e a plantação grande; armeiro em 347/350 |
| Camas / moradores | 8 / 8 | 8 / 8 |

- O grupo empacado do vilarejo 4 não se repetiu (nem num teste curto só da mina, com 4 idas).
- Falta para virar Vila: 12 moradores (tem 8) e 2 guardas (tem 1). Ninguém chegou porque não havia
  cama sobrando: o planejador pôs o armeiro (oficina, pedida pela Vila) antes de mais casas, e o
  armeiro esperou ferro (2 barras de ferro) até o fim.
- Correção: se o próximo nível pede mais moradores, a vila primeiro faz camas para quem vai chegar
  (até 2 a mais que os moradores), e só depois os prédios do nível. Teste
  `VillageTest.bedsForNewcomersComeBeforeTheNextTiersBuildings`.

## Sexto vilarejo de teste: virou Vila sozinho no dia 15 (2026-12-13)

- Acampamento (8 moradores) → **Aldeia** entre os dias 8 e 10 → **Vila** entre os dias 12 e 15, sem
  nenhum comando: chegaram 5 moradores novos (a correção das camas funcionou).
- 7 casas, a plantação grande e o armeiro; 18 idas à mina (5 fugiram); 1 morador morto por zumbi.
- Do dia 15 ao 21 nada mais andou: 12 camas para 12 moradores, e o armeiro (347/350) seguiu esperando
  2 barras de ferro. Como a vila toca uma obra por vez, ele segurou as casas que a Cidade pede.

Correções:
- **Fila de obras**: uma obra que já dá para usar (paredes, piso, telhado, portas) e está parada há 2
  dias sem receber material vai para o fim da fila; a vila começa a próxima e volta a ela quando o
  material chegar ao estoque ou quando não houver outra. Fica salvo no mundo (`parked`). Teste
  `ConstructionTest.aUsableBuildingStuckOnMaterialGoesToTheBackOfTheQueue`.
- **Camas**: a contagem de camas para a chegada de moradores agora vale para casa que já dá para
  morar, como o planejador e o nível já contavam (antes só casa 100% pronta).

## Sétimo vilarejo de teste: a fila de obras destravou (2026-12-13)

- Aldeia no dia 10; 5 moradores novos; no dia 21, 11 moradores (falta 1 para a Vila, mais o 2º guarda).
- A fila funcionou: o armeiro (esperando 2 barras de ferro) e o estábulo (5 fardos de feno) foram para
  o fim da fila e a vila seguiu com casas e o poço. No dia 21: 8 obras prontas e 3 esperando material.
- O gargalo agora é **ferro**: armeiro (barras), poço (corrente, caldeirão). O ferro vinha a ~1 por
  ida à mina. `gatherables/iron.json`: 0,5 → 1,5 por trabalhador-hora (sem minério à vista, ~3 por ida
  de 2 mineiros; com minério à vista, bem mais).
- 1 morador morreu sufocado ao ganhar corpo dentro de uma copa de árvore → corrigido (ver commit
  "corpos nunca nascem nem pulam para dentro de um bloco").

## Oitavo vilarejo de teste: mais ferro, nenhuma morte (2026-12-13)

![vilarejo 8](img/vilarejo-8-dia-a-dia.jpg)

- Aldeia no dia 8 (o 7 levou 10). **Nenhuma morte** em 21 dias.
- Com o ferro triplicado, o **armeiro ficou pronto** (estava travado nos vilarejos 6 e 7 por 2 barras de ferro).
  Sobraram 14 barras de ferro no estoque.
- 10 obras prontas no dia 21: 2 casas de pescador, 2 pequenas, 2 médias, 1 grande, plantação, armeiro.
- Moradores: 8 → 10 (12 camas). Falta para Vila: 12 moradores e o 2º guarda.
- Estábulo parou em 336/342 esperando **5 fardos de feno**: a fazenda só plantava cenoura (a que dá mais
  comida) e, com a comida em dia, não plantava nada. Corrigido: se uma obra ou a reserva pede o produto de
  uma lavoura (trigo para o feno), a fazenda planta isso primeiro, mesmo com a comida em dia, só até
  cobrir o que falta. Teste novo: `ConstructionTest.theFarmPlantsWheatWhenABuildingAsksForHay` (falhava
  antes da correção: o celeiro parava em 52/60 sem nenhuma lavoura).

## Nono vilarejo, primeira tentativa: mineiros parados olhando um zumbi (2026-12-13)

- Parou no dia 12 ainda como Acampamento: casa do pescador esperando 2 tochas, casa pequena esperando pedra.
- Causa: o grupo de mineração (2 coletores, sem escolta) ficou dias parado na saída da vila. O
  `/lwe mine list` mostrava "alvo zombie · atividade idle · navegação parada". Quando um aliado é atacado,
  a IA avisa todos os aliados e põe o atacante como alvo de cada um, até de quem não luta. Quem não luta
  não ataca, mas a rotina de mineração esperava "sem alvo" para andar, e ninguém limpava o alvo.
- Correção: a cada meio segundo, um corpo esquece o alvo se ele morreu, está a mais de 24 blocos ou se o
  próprio NPC não luta (quem não luta foge do perigo). Teste dentro do jogo
  `TargetGameTests.aWorkerDoesNotKeepAFightTarget` (falha sem a correção).
- Provavelmente é a mesma causa do grupo preso dos vilarejos 4 e 5.

## Nono vilarejo: virou Vila (2026-12-13)

![vilarejo 9](img/vilarejo-9-dia-a-dia.jpg)

30 dias, com todas as correções (ferro, feno, chegada mais rápida, mineiros sem alvo velho):

| | Vilarejo 7 | Vilarejo 8 | **Vilarejo 9** |
|---|---|---|---|
| Aldeia | dia ~10 | dia 8 | **dia 6–8** |
| Vila | — | — | **dia 12–15** |
| Moradores no fim | 11 (dia 21) | 10 (dia 21) | **17 (dia 30)** |
| Mortes | 1 | 0 | **0** |
| Chegadas | 6 | 2 | **11** |

- 10 obras prontas: 2 casas de pescador, 2 pequenas, 2 médias, 3 grandes, plantação. 20 camas.
- O armeiro ficou em 347/350 esperando 2 barras de ferro (no fim da fila, sem travar ninguém).
- Para virar Cidade faltavam 24 moradores, 4 guardas e uma **torre de vigia**. No cliente de teste não há
  nenhuma torre que Villagers saibam construir (as deles vêm de mods do pack: Moog's, Iron's Spells,
  Apotheosis). O planejador ficava pedindo a torre e parava de construir. Corrigido: um prédio sem
  nenhuma planta da espécie não é pedido pelo planejador nem cobrado pelo nível. Teste:
  `VillageTest.aBuildingNobodyCanBuildDoesNotBlockTheVillage`. No servidor com o pack, a torre existe e
  continua sendo pedida.

## Estradas e ruínas (2026-12-13)

**Estradas.** Quando uma construção com porta fica pronta e a área está carregada, os construtores abrem um caminho
da porta até a estrada mais perto (ou o centro da vila). O caminho só passa por chão natural, desvia de construções
(da vila e de jogador), sobe no máximo um bloco por passo, corta ou aterra até 2 blocos para ficar suave, tira o mato,
vira a terra em caminho de terra e põe escada de pedregulho nos degraus e na frente de porta mais alta. Cada escada
gasta um pedregulho do estoque; sem pedra, o degrau fica sem escada. 3 blocos de estrada a cada 2 segundos.
`/lwe settlement info` mostra quantos blocos de estrada e quantas construções já estão ligadas.
Teste no jogo: `aRoadClimbsWithStairsFromTheDoorToTheVillage` (chão subindo 2 blocos, uma tábua de jogador no meio).

**Ruínas.** Vila sem ninguém vivo vira ruína: casas, estradas e estoque ficam, e ela continua contando no limite de
vilas do servidor. Depois de 3 dias de jogo vazia, quando a área está carregada e nenhum jogador está a menos de
`playerMinDistance`, o surgimento automático de vilas ocupa a ruína mais antiga antes de procurar lugar para uma vila
nova. O grupo novo sai do bioma da ruína (pode ser de outra facção) e traz o kit de fundação. Resultado: o número de
vilas no mundo nunca passa do limite, e vilas mortas são reaproveitadas em vez de ficarem espalhadas.
Testes: `FoundingTest.anEmptyVillageBecomesARuinAndANewGroupMovesIn` e `aNewGroupMovesIntoTheRuins` (no jogo).

Limitações: blocos quebrados das casas da ruína ainda não são consertados pelo grupo novo; ruína em área que nunca
mais é carregada fica para sempre (mas conta no limite).

## Vigia da torre (2026-12-13)

Com uma torre de vigia pronta (função WATCHTOWER) e um guarda com corpo (jogador por perto), um guarda vira vigia:
anda até o pé da torre, escala por fora (pose de escalada) até o alto e fica lá com a **luneta na mão** (a arma fica
guardada e volta quando ele sai). De cima ele vê ameaças até **150 blocos**, inclusive no alto (monstros voadores,
tripulação inimiga de nave). Ao avistar: toca o sino, a vila entra em alerta por 30 s (renovado enquanto ele vê);
guardas no chão vão para cima do que chegar a menos de raio + 48 blocos da vila (o que voa alto, só o alarme); quem
não luta corre para a cama. Se o vigia é atacado lá embaixo, larga a subida, luta e depois volta.
`/lwe settlement info` mostra quem está na torre e o alerta.
Teste no jogo: `theGuardClimbsTheTowerAndSpotsAFlyer` (sobe uma torre de 6 blocos, segura a luneta, vê um phantom a 39 blocos).

Limitações: só com corpo (perto de jogador); não olha linha de visão; a pose de luneta no modelo fica com o chat das
animações (gatilho combinado: luneta na mão principal).

## Construções dos Goblins e Ogros (2026-12-13)

Construções próprias do Living World, feitas para o mod (não vêm de outro mod). O arquivo `mods/living-world-engine/art/goblin_structs.py` gera as plantas em `structure/goblin/`.

| Construção | Tipo | Quem constrói |
|---|---|---|
| Cabana Goblin (`lwe_goblin_hut`) | moradia, prioridade 1 | Goblin, Ogro |
| Casa comprida dos Ogros (`lwe_ogre_longhouse`) | moradia, 3 camas | Goblin, Ogro |
| Oficina Goblin (`lwe_goblin_workshop`) | oficina | Goblin, Ogro |
| Depósito Goblin (`lwe_goblin_storehouse`) | depósito | Goblin, Ogro |
| Torre de vigia Goblin (`lwe_goblin_lookout`) | torre de vigia | Goblin, Ogro |

Só usam blocos que os NPCs conseguem obter (madeira escura, pedregulho, muro de pedregulho, terra). A pedra musgosa foi trocada por muro de pedregulho, porque não há receita para ela.

**Correção na fila de obras:** antes, uma aldeia Goblin ou Pillager pedia um poço (que só os Villagers sabem construir) e a fila parava para sempre. Agora o poço e o mercado só entram na fila se a espécie souber construí-los. Com 6 moradores, qualquer espécie que tenha depósito ou torre de vigia no catálogo pede essas construções. Os Pillagers também podem fazer a lavoura grande.

**Teste:** `VillageTest.aWellOnlyOtherSpeciesBuildDoesNotStopTheQueue` (127 testes da simulação passaram).

**Falta:** fotos dentro do jogo para o dono aprovar; teste de crescimento no pack.

## Tendas de osso e couro e cores dos balões (2026-12-13)

Pedido do dono: cabanas de Goblin e Ogro como tendas de osso e couro (pode usar lã), e balões com as cores de cada povo.

**Tendas** (rascunho, aguardando aprovação; arquivos em `structure/goblin/`, geradas por `art/goblin_structs.py`):
- `goblin_tent`: oca cônica de lã marrom com faixas verdes, feixe de varas na ponta, presas de osso na entrada, 2 camas.
- `ogre_tent`: tenda comprida de duas águas, arcos de osso na frente e no fundo, 3 camas, fogueira.
- `goblin_totem`: totem de ossos na entrada do acampamento.

![Tendas](img/tendas-goblin-ogro.png)

As cabanas de madeira feitas antes: ![Construções atuais](img/goblin-construcoes-atuais.png)

**Limitação de material (ainda não ligadas como construção):** a economia hoje não tem de onde tirar:
- osso (bloco de osso): nenhum animal da economia solta osso;
- lã marrom: corante marrom só vem de cacau (selva);
- lã verde: corante verde só vem de cacto (deserto).
Por isso as tendas ainda não entram no catálogo; dependem da decisão do dono sobre a origem desses materiais.

**Balões por facção** (dados prontos em `ship_layouts/`; a escolha da nave pela facção é código das naves):
- `airship_villager`: branco e azul.
- `airship_pillager`: cinza e preto (já existia).
- `airship_goblin`: verde e marrom.

![Balões](img/baloes-por-faccao.png)

**Também neste dia:** fundar povoado não é mais recusado por enfeites naturais de outros mods (pedrinhas, chapéu de cogumelo gigante, pedregulho solto). Sinais de gente (plantação, tábua, cerca, porta, vidro, baú, tocha) continuam impedindo. Até 4 blocos estranhos na volta são tolerados; no meio do lote, nenhum. Teste: `FoundingGameTests` (28 testes no jogo passaram).

## Materiais por nível e comerciante (2026-12-13)

Pedido do dono: no começo os Goblins e Ogros usam o que tem em volta (madeira, folhas, pedra, barro, argila). Com o tempo, a vila cresce e passa a usar outros materiais, que um comerciante vem vender.

**Construções do começo** (desde o acampamento):

| Construção | Material | Camas |
|---|---|---|
| Cabana de galhos (`lwe_goblin_branch_hut`) | troncos e folhas | 2 |
| Cabana de barro (`lwe_goblin_mud_hut`) | barro socado, tijolo de barro, terracota (argila cozida) | 2 |
| Cabana de terracota (`lwe_goblin_badlands_hut`) | terracota vermelha e laranja do chão das terras vermelhas; só é escolhida se o levantamento achar esse chão perto | 2 |
| Toca de pedra dos Ogros (`lwe_ogre_stone_den`) | pedra bruta, troncos, folhas | 3 |

![Começo](img/goblin-comeco.png)

**Tendas de lã e osso** (`lwe_goblin_tent`, `lwe_ogre_tent`): só numa **Vila** (campo novo `min_tier` nas construções) e só quando o estoque já tem o osso e o corante.

**Comerciante** (`data/livingworld/livingworld/trade/merchant_guild.json`):
- sai de uma vila de verdade da Guilda dos Mercadores (Villagers), a até 1500 blocos, que não esteja em guerra com a vila visitada;
- visita vilas a partir de Aldeia, a cada 4 dias;
- vende o que falta para a construção mais barata que a vila já pode fazer e não tira da região: osso, corante marrom, verde e preto, cacau e cacto;
- leva sobras como pagamento (couro, ferro, cobre, carvão, lã, trigo, troncos, pedregulho), sempre deixando 32 de cada item e o que as obras pedem; o pagamento vai para o estoque da vila dele;
- sem vila de comerciante por perto, ninguém aparece: o material não surge do nada.
- `/lwe settlement info` mostra a última visita e de onde ele viria; `/lwe settlement trader` chama o comerciante na hora (teste).

**Terracota colorida:** coletável onde o chão já é de terracota (terras vermelhas): vermelha, laranja, marrom, amarela, branca, cinza-claro e a comum.

**Sobre tingir:** argila cozida (terracota), concreto e lã só mudam de cor com corante. Por isso o comerciante vende corante. A terracota comum já é marrom-alaranjada sem corante, e a das terras vermelhas já nasce colorida.

**Testes:** `TradeTest` (5 testes: comerciante traz o material e leva sobras; não vem de longe nem em guerra; a vila só compra o que pode pagar; a tenda espera o nível e o material; a visita fica no save). 132 testes da simulação e 28 dentro do jogo passaram. No mod de teste, as 30 construções ficaram construíveis.

**Falta:**
- comerciante com corpo andando até a vila quando há jogador perto (hoje a visita é só na simulação);
- casas improvisadas em cavernas (Goblins e Ogros morando em cavernas): planejado, ainda não feito.

## Toca na caverna e floresta escura (2026-12-13)

Pedido: "Os goblins e ogros, eles podem também morar em cavernas. Eles fazem casas ali improvisadas nas cavernas e moram lá."

![Toca na encosta](img/goblin-toca-caverna.png)

- **Toca na caverna** (`lwe_goblin_cave_home`, 7×5×7, 2 camas): paredes e teto de pedregulho com vigas de
  tronco, frente de tábua com porta e duas janelinhas. Construção original, gerada por `art/goblin_structs.py`.
- A definição tem `"site": "hillside"`. Uma construção assim não vai para o anel em volta da praça: o
  planejador usa os lugares de pedra exposta que o levantamento achou (encosta, paredão, boca de caverna),
  a até 24 blocos além do raio da vila, do mais perto para o mais longe, e tenta as 4 direções da porta.
- No mundo, o lote só serve se: a porta dá para fora (chão firme e 2 blocos livres na frente); pelo
  menos 60% das colunas têm rocha por cima do teto; pelo menos metade do volume é rocha; o piso tem apoio
  em 70% das colunas; e não há árvore, água nem bloco de jogador. A procura desce até 20 blocos a partir
  do topo da coluna da porta, então também acha a boca de uma caverna embaixo de uma saliência.
- A obra não aplaina nada em volta: primeiro cava o vão de dentro, bloco a bloco, depois põe paredes,
  teto e móveis como qualquer outra casa.
- **Floresta escura:** a fundação recusava quase todo lugar por causa do tronco grosso do Dynamic Trees
  (`trunk_shell`), dos cogumelos gigantes e das pedrinhas de mods. Agora tronco grosso, chapéu e talo de
  cogumelo contam como árvore, e blocos estranhos de mod só recusam quando passam de 10 na amostra
  (antes, 4, e qualquer um no meio já recusava). Plantação, tábua, cerca, porta, vidro, baú e afins
  continuam recusando na hora.
- Testes: `CaveHomeTest` (3, simulação) e o GameTest `caveHomeIsDugIntoARockFaceNotIntoAField`
  (campo aberto não serve; encosta serve com a porta para fora; porta virada para a pedra não serve;
  cava o vão, constrói, deixa a rocha por cima e não mexe na frente). Total: 135 testes da simulação e
  29 GameTests passando.

## Porta dupla para os Ogros (2026-12-13)

Pedido: "Tem a fazer uma entrada de 2 portas para os ogros". O Ogro tem 1,3 bloco de largura e 2,7 de
altura, então não passava numa porta comum de 1×2. A casa comprida, a tenda grande e a toca de pedra
agora têm porta dupla (2 de largura) com um bloco livre em cima (vão de 3 de altura).

![Porta dupla dos Ogros](img/ogros-porta-dupla.png)

## Teste de crescimento no pack (mundo `lwe-civ`, 2026-12-13)

Dois acampamentos Goblin (taiga e taiga antiga), 6 dias de jogo acelerados.

Problemas achados e corrigidos:
1. **Nenhuma casa começava.** A tábua de abeto ou de carvalho vinha da receita do mod Dense Trees (só
   aceita o tronco "denso" dele), que ganhava o desempate por ordem alfabética. Agora a receita do
   próprio jogo ganha o desempate, e, quando uma receita aceita vários troncos, a vila usa o que existe
   na região.
2. **Moita rasteira do Dynamic Trees (`*_undergrowth_leaves`) travava o lote** numa floresta fechada.
   Agora ela conta como mato (a obra limpa); tronco, galho e copa continuam intocáveis.
3. Novo no `/lwe settlement info`: a linha **"Próxima obra"** mostra o que a vila quer construir e, se
   não começa, o motivo de cada planta (material que não há na região, nível, falta bloco no pack).

Resultado: "Covil Torto" terminou a 1ª casa (cabana de galhos, 2 camas) e começou a 2ª. "Ninho de
Lama" está erguendo a 1ª. **Ainda lento:** a 2ª casa do Covil Torto ficou 2 dias parada esperando
terra grossa e tronco de selva (só 1 coletor). O ritmo da coleta para obra é o próximo ajuste.

### Rodadas 2 a 4 no pack (2026-12-13 e 14)

Três povoados: "Ninho de Lama" e "Covil Torto" (Goblins) e "Posto Cinzento" (Pillagers, fundado com
`/lwe found here livingworld:pillager_legion` no alto de uma montanha). Rodadas de 2 a 3 dias acelerados.

Corrigido:
1. **Lote ruim travava a obra para sempre.** Agora a obra muda de lote (até 40 tentativas, lotes já
   recusados ficam marcados) e, se nenhum serve e ainda nada foi colocado, é desfeita: o material volta
   ao estoque e a vila escolhe outra construção.
2. **Plantação exigia tronco de carvalho** e por isso Goblins e Pillagers nunca viravam Aldeia. Nova
   `lwe_ground_farm`: só terra arada, um rego de água e a lavoura, sem cerca nem tronco (pedido do dono).
3. **Qualquer madeira.** A vila escolhe a madeira que mais tem (estoque mais a mata em volta). Se uma
   obra fica parada sem a madeira dela, troca o que falta pela madeira que houver, quantas vezes
   precisar; a parte já entregue fica como está (casa com madeira misturada é permitido).
4. **Ingrediente "qualquer tronco"** das receitas sai da madeira da região, e a vila prefere a receita
   cujo material ela consegue produzir.
5. **Fundação em montanha:** agora a fundação exige que metade do terreno num raio de 28 blocos seja
   seco e quase plano (desnível até 4), para caber as casas seguintes.
6. Abóbora, melancia, pedras e minérios de mods contam como terreno natural; raízes e galhos dos
   addons do Dynamic Trees são intocáveis como árvore.
7. Estoque cheio joga fora o excedente em vez de travar a coleta.

Resultado:
- "Covil Torto" fez a roça no chão e **virou Aldeia** (10 moradores, procurando moradia para virar Vila).
- "Ninho de Lama" mudou a casa travada de lote e já tem 147 de 153 blocos no mundo.
- "Posto Cinzento" construiu a 1ª casa e manda grupos minerar, mas ficou preso na montanha (a 2ª casa
  foi desfeita por falta de lote plano). Fundações novas já não aceitam esse terreno.

Nave: a `starter_airship` com tripulação Goblin reabasteceu no Ninho de Lama e chegou ao ponto da
missão de transporte, mas parou depois de ancorar ("ancora 19 blocos mais alto") e os passageiros não
desceram em 10 minutos. Pendência da IA das naves ([14](14-pendencias-e-planos.md), item 1).
