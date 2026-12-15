# 20 — Depósito, caravanas, preços e diplomacia (área C)

Escrito em 2026-12-14. Branch `claude/lwe-economia-diplomacia`. Itens 3.1, 3.2, 3.3, 3.4, parte do 3.5 e 4.1 da
lista [19](19-o-que-falta.md).

Ideia geral, nas palavras do dono: *"Eu não quero guerra toda hora, mas eu quero desenvolvimento."* Então:
- as vilas **trocam coisas sozinhas** (caravanas), o que muda o mundo sem guerra;
- a guerra ficou **rara e sempre com motivo**, e acaba sozinha em trégua e paz.

---

## 1. Depósito da vila (3.1)

**O que faz.** Os baús e barris **vazios** que a obra colocou dentro das construções da vila são o depósito.
Abrir um deles mostra o **estoque da vila** (o mesmo que os moradores comem e usam nas obras). Não há bloco novo
nem textura nova: usa o baú comum do jogo.

- **Deixar coisas = doação.** Entra no estoque. Quem viu (morador com corpo a até 16 blocos, enxergando o jogador)
  fica **grato**, e isso vira boato que se espalha. Um morador agradece no chat. Se ninguém viu, aparece
  "Ninguém viu você deixar isso".
- **Levar coisas = roubo.** Se ninguém viu, a vila só percebe que falta (fica no livro-caixa como roubo, sem
  culpado). Se alguém viu:
  - todos que viram lembram e contam (rancor);
  - roubo pequeno, primeira vez: o guarda vem até o jogador e **avisa** ("Devolva o que levou");
  - roubo grande (40 pontos ou mais, ex.: 8 ferros) ou **de novo depois do aviso**: os guardas **atacam** o ladrão;
  - **devolver** tudo antes acaba com o aviso ("Obrigado por devolver"), e não conta como presente.
- Item encantado, com nome ou com coisas dentro volta para o jogador (o estoque só guarda itens comuns).
- Depósito cheio: o que não cabe volta para o jogador.
- Um jogador por vez mexe no depósito de cada vila.
- Baú com coisas dentro (de um jogador, por exemplo) abre normal: não vira depósito.

**Como testar.** Numa vila com casa pronta, abra o baú da casa. Para ver o efeito: `/lwe opinion` (comando
antigo) ou olhe o chat.

## 2. Preços que mudam (3.4)

Cada item tem um valor base em "pontos" (o que os comerciantes pagam; tabela de materiais comuns; comida pela
nutrição). Na vila, o preço muda com a falta: **o que falta fica caro (até 3×), o que sobra fica barato (até
metade)**. As caravanas usam isso para escolher para onde levar. Comando: `/lwe prices` (na vila).

Falta: o comerciante da vila vender ao jogador com esse preço (precisa de tela de troca; fica para depois).

## 3. Caravanas (3.2, 3.3 e 3.5)

**Por que sai.** Uma vez por dia, de manhã, cada vila com nível de **Aldeia** ou mais olha as vilas amigas a até
900 blocos (mesma facção, mesma civilização, ou civilização aliada/neutra com boa relação) e vê se alguma precisa do
que sobra em casa: material das obras, a reserva do nível (flechas, pedra, madeira, ferro) ou **comida, quando a
outra está passando fome**. A rota nasce da falta de um e da sobra do outro: a vila que minera manda pedra e ferro,
a que planta manda comida. Item que falta lá vale mais (preço com falta), então a carga mais útil ganha.

- A vila nunca manda o que ela mesma precisa, sempre guarda 32 de cada item e 5 dias de comida.
- Uma caravana por vila de cada vez, e descanso de 2 dias entre viagens.

**Quem vai.** Um carroceiro (morador que não luta) e até 2 guardas de escolta, sem tirar a guarnição (um terço
dos guardas sempre fica). As notícias da vila vão junto com o carroceiro: se ele morrer, elas se perdem.

**Na estrada, longe dos jogadores (em números).** Anda 90 blocos por hora de jogo. Pode ser emboscada:
- de noite, por monstros (3× mais chance);
- de dia, por bandidos;
- se passar a até 320 blocos de uma vila de um povo **hostil**, por gente dessa vila.

A luta usa a mesma conta da guerra, com a escolta de verdade: quem morre, morre.

**Perto de um jogador (físico).** O carroceiro e a escolta ganham corpo e andam pela estrada: o carroceiro na frente,
em passo de carroça; a escolta atrás dele. Um **burro de carga** (animal comum do jogo, com baú) vai na guia do
carroceiro. Se alguém matar o burro, a caravana segue sem ele. A carga continua na simulação (não duplica nem some).
Monstros de verdade atacam de verdade.

**Chegada.** A carga entra no estoque do destino. O destino paga com o que sobra lá e falta na vila de origem
(entre vilas do mesmo povo é ajuda; entre povos diferentes, até o valor entregue). **Comércio entre povos
diferentes melhora a relação** entre eles (pode virar aliança, ver abaixo).

**Caravana atacada (3.3).**
- Quem sobrevive volta e **conta quem atacou** (lembrança e boato).
- Monstros deixam a carga espalhada na estrada; bandidos levam metade e largam o resto.
- A vila só fica sabendo quando um sobrevivente chega em casa (ou um dia depois, se ninguém voltar).
- Se foi a até 500 blocos e a vila tem guardas sobrando (2 ou mais), ela manda uma **patrulha** até o lugar. Metade
  das vezes quem atacou ainda está lá e há luta. Se a patrulha vence, traz o que sobrou da carga.
- Ataque por gente de outro povo não gera patrulha: vira **queixa na diplomacia** (motivo de guerra), e o saque vai
  para o estoque da vila que atacou.
- A carga largada some depois de 5 dias.

**Comandos.** `/lwe caravan list`, `/lwe caravan council` (a vila onde você está pensa em mandar agora),
`/lwe caravan send <vila>`.

## 3b. Flechas no estoque (3.7)

A reserva do nível (flechas, pedra, madeira, ferro) agora é aberta em receitas, como as obras: faltam flechas →
a vila pede pedra-de-fogo, graveto e pena. Os coletores tiram pedra-de-fogo do cascalho (novo coletável
`flint.json`, 1 a cada 10 como no jogo), as galinhas dão pena, e o artesão faz as flechas na bancada.
A munição dos canhões das naves continua vindo do pedregulho do estoque (2 pedregulhos por bala, feito pela parte das
naves em `ShipSupply`); não foi mudado.

## 3d. Carvão e munição para as naves (pedido da parte das naves)

As naves das vilas gastam carvão (mineral ou vegetal) e munição (2 pedregulhos por bala) do estoque da vila. Sem
isso, a frota parava depois de cerca de 1 dia de jogo. Agora toda vila de nível **Vila** ou mais (é ela que tem
estaleiro) guarda uma **reserva para as naves**: 32 de carvão (mineral e vegetal somados) e 48 pedregulhos a mais.
- Falta carvão: o artesão **queima madeira do estoque na fornalha** e faz carvão vegetal, em números, longe do jogador.
- Uma vila amiga com carvão sobrando manda **caravana com carvão** (mineral serve no lugar do vegetal).
- A pedra vem da mineração em grupo, como antes.

## 3c. Pescador na economia (3.6)

- Novo coletável `fish.json`: o levantamento da região conta a água em volta.
- **A vila escolhe pescador sozinha**: com 6 moradores ou mais e água boa perto, um carregador (ou coletor, se
  sobrarem pelo menos 2) vira pescador, se a espécie sabe pescar (Villager e Humano). Vila grande (20+) ou com fome
  pode ter mais um. Despensa cheia: fica só um.
- **Longe dos jogadores, o pescador traz peixe em números**: cerca de 2 por hora com bastante água, 7 bacalhaus para
  3 salmões. Perto de um jogador, o corpo pesca de verdade com vara (isso já existia, `Fisher`).
- Em aldeia pequena o pescador ajuda na obra metade do tempo (como o cozinheiro e o criador).
- Coletor comum só pesca quando a vila passa fome.

## 4. Diplomacia: guerra rara, com motivo e consequência (4.1)

**O ciclo.** neutro → tensão → guerra → trégua → negociação → paz → (aliança).

**Queixas (motivos).** Toda guerra precisa de um motivo registrado. Queixas nascem de fatos:

| Motivo | De onde vem |
|---|---|
| Ataque a caravana | Caravana emboscada por gente de outro povo |
| Ataque a vila | Saque fora de guerra (por fome) |
| Disputa de território | Duas vilas de povos diferentes com terras encostadas (renovada todo dia) |
| Aliança com o inimigo | Ser aliado de quem está em guerra com o outro |
| Ordem do administrador | Comando `/lwe war raid` ou `/lwe diplomacy declare` |

Cada queixa sobe a **tensão** entre os dois povos. A tensão cai sozinha com o tempo (1,5 por dia). Tensão 30 ou
mais: os dois passam de neutros a hostis (desconfiados). Queixas somem depois de 30 dias.

**Declarar guerra.** Só quando **tudo** isto vale: queixa de peso (15 ou mais), tensão alta (60 com intensidade 1),
o tempo mínimo de paz desde a última guerra passou (10 dias), e mesmo assim só às vezes (chance por dia ~8% ×
intensidade × militarismo). Quem declara é quem tem a queixa. Na guerra, as tropas atacam (como antes), as naves
da facção também (elas já seguem a diplomacia).

**Fora de guerra ninguém ataca**, com uma exceção: povo hostil **com fome em casa** pode saquear (e isso vira
queixa do outro lado).

**Guerra custa.** Cada dia de guerra cada vila dos dois povos gasta comida a mais (1 por 4 moradores) e 4 flechas.
Os dois lados **cansam** (1,5 por dia; mais com mortos e derrotas). Quem chega a 60 de cansaço, ou depois de 12 dias
de guerra, pede **trégua**.

**Trégua → negociação → paz.** Na trégua ninguém ataca (tropas, naves e guardas param de se ver como inimigos). Depois
de 3 dias, o povo mais cansado manda um **emissário de verdade** (4.2): o líder da vila mais populosa (ou outro
morador que não luta) e um guarda saem andando até a capital do outro povo. Perto de um jogador, eles têm corpo e
andam pela estrada; longe, em números (e podem morrer para monstros: aí sai outro). **A negociação só começa quando o
emissário chega.** Se ninguém pode ir, ou depois de 3 dias sem conseguir, negociam por carta. A negociação leva 2
dias. Se a mágoa baixou (tensão abaixo de 50), **paz**; senão, mais trégua.

**Matar o emissário é crime grave.** Se um jogador mata o emissário, quem estava perto (o guarda dele e moradores a
até 32 blocos) lembra com intensidade máxima, e a facção do emissário declara o jogador **procurado**.
Na paz, as queixas da guerra ficam para trás (a disputa de terra continua, se houver).

**Aliança.** Povos em paz, sem tensão, com relação 60 ou mais (comércio de caravanas entre eles sobe a relação;
lutar contra o mesmo inimigo também) mandam um emissário propor **aliança**; quando ele chega, viram aliados.
Tensão alta quebra a aliança.

**Conquista (4.6).** Na guerra, se a tropa vence e a vila não tem mais **nenhum defensor armado** de pé, a vila
**muda de dono** em vez de sumir. Quem pode pertencer à facção vencedora fica (agora dela, mas lembrando do ataque:
rancor). Quem não pode (ex.: Villagers numa vila tomada pelos Pillagers, que só aceitam Illager, Goblin e Ogro) vai
embora **a pé**, como refugiado, até a vila mais perto do próprio povo, e passa a morar lá. Sem refúgio, fica sem
casa. O povo que perdeu a vila cansa muito (pede trégua mais cedo). Configurável: `war.conquest`.

**Território (4.3).** Cada vila reivindica um círculo (o raio dela, que cresce com o nível). Terras de povos
diferentes que se encostam geram tensão todo dia (mais quanto mais se sobrepõem). Comando `/lwe territory`: lista
cada vila, o centro, o raio e onde há disputa.

**Configuração** (`world/serverconfig/livingworld-economy-server.toml`):

| Chave | Padrão | O que é |
|---|---|---|
| `war.intensity` | 1 | 0 = nunca há guerra sozinha (só por comando), 1 = rara, 2 = normal, 3 = frequente |
| `war.minPeaceDays` | 10 | dias mínimos de paz entre duas guerras dos mesmos povos |
| `war.maxWarDays` | 12 | guerra não passa disto sem trégua |
| `war.truceDays` / `war.talkDays` | 3 / 2 | duração da trégua e da negociação |
| `war.conquest` | true | vila vencida sem defensores muda de dono |
| `caravans.enabled` | true | liga as caravanas |
| `caravans.range` | 900 | distância máxima entre as vilas |
| `caravans.everyDays` | 2 | dias entre caravanas da mesma vila |
| `caravans.escorts` | 2 | guardas de escolta no máximo |
| `caravans.riskPerHour` | 0.006 | chance de emboscada por hora (de noite 3×) |
| `caravans.packAnimal` | true | burro de carga perto do jogador |
| `depot.enabled` | true | baú do depósito mostra o estoque da vila |

**Comandos.** `/lwe diplomacy` (estado, tensão, cansaço, motivo, queixas), `/lwe diplomacy day`,
`/lwe diplomacy declare|truce|peace <povo> <povo>` (ex.: `livingworld:illager_empire livingworld:villager_league`).

**Mudança no comportamento antigo.** Antes, os Pillagers atacavam qualquer vizinho hostil sempre que tinham
vantagem. Agora só atacam com guerra declarada (ou por fome). Saves antigos que já estavam "em guerra" sem motivo
entram em trégua no primeiro dia.

---

## Testes

- A crônica (outra sessão) recebe: rota de caravana nova, caravana atacada, patrulha, refugiados, trégua, paz, aliança, tensão e conquista (`ChronicleBridge`).
- Simulação (JUnit, `./gradlew :lwe-sim:test`): `DepotTest` (5), `CaravanTest` (6), `DiplomacyTest` (11), `ArrowTest` (1), `FishingEconomyTest` (2), `PortReserveTest` (2) e o
  `WarTest` ajustado (guerra declarada antes do ataque). Todos passam.
- Dentro do jogo (GameTest, `./gradlew :lwe-neoforge:runGameTestServer`): `EconomyGameTests` — depósito com doação,
  aviso e ataque do guarda; caravana com corpo andando e burro de carga na guia.

## O que falta (próximos passos desta área)

- 3.4: comerciante da vila vender ao jogador com o preço da falta (tela de troca).
- 3.8 Farmer's Delight;
  3.9 Create.
- 4.4 cerco; 4.5 destruição e reconstrução; 4.7 bandidos como facção sem terra; 4.8 jogador
  mercenário.
- Rodada no servidor de teste com o pack (ver [16](16-servidor-de-teste.md)) para ver caravanas reais no mapa.
