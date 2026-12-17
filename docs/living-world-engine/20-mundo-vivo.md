# 20 — Mundo vivo: crônica, conversa, pedidos, líderes e exploradores

Feito em 2026-12-14 no branch `claude/lwe-mundo-vivo` (itens 2.1, 2.3, 2.6 e seção 5 da lista
[19](19-o-que-falta.md)). Objetivo: o jogador **sentir que o mundo muda enquanto ele está fora**.

## O que o jogador vê

### Conversar com um NPC (botão direito)
1. **Cumprimento pela memória do próprio NPC** (não existe reputação mágica):
   - quem ajudou é chamado pelo nome: "Ah, Igor! Que bom te ver de novo.";
   - quem o NPC não conhece, mas os vizinhos falam bem: "Você é Igor, não é? Falam bem de você por aqui.";
   - quem tem rancor é mandado embora ("Não esqueci o que você fez. Saia.") e **não recebe pedido nem
     notícia**; o NPC grita "Guardas!" e um guarda vem **cobrar a multa** (ver "Multas" abaixo);
   - quem tem medo do jogador gagueja e **foge** uns 12 blocos;
   - quem mora na vila ouve "Bom dia, vizinho!".
2. **Pedidos** (ver abaixo): o NPC oferece com um botão verde **[Aceitar]** no chat; depois, ao conversar
   de novo, o jogador entrega e recebe a recompensa.
3. **Notícias**: o NPC conta 1 ou 2 coisas que **a vila dele já sabe** (os mais sociáveis contam 2). Ex.:
   "Um viajante contou ontem: Longe resistiu a um ataque de bandidos. (Isso foi há 3 dias.)". Nunca repete
   a mesma notícia para o mesmo jogador. Sem novidade, fala do dia a dia ("A comida anda curta por aqui").
4. Se os exploradores da vila acharam a casa do jogador: "Nossos exploradores passaram pela sua casa, ao
   norte daqui. Só olharam de longe, juro!"
5. O líder (ou um nobre/mago) oferece o livro **"Crônica de &lt;vila&gt;"** (botão **[Pedir a Crônica]**).
   Amigo ganha; estranho paga **10 esmeraldas** (vão para o estoque da vila). Um livro por dia.
6. Morador que gosta de você avisa: "Cuidado, Igor! Tem 3× Zumbi rondando por aqui." (no máximo a cada 3 minutos).

### Agachar + botão direito: "o que ele pensa de mim"
Só para o jogador: sentimentos em palavras ("grato, confia em você"), as 3 lembranças mais fortes ("Lembra
que você ajudou a vila (há 2 dias)", "ouviu dizer" quando foi boato), a opinião geral da vila e, se for o
líder, o que ele quer para a vila.

### Multas (`/multa`) — pedido do dono em 2026-12-14
Quem fez mal à gente de uma vila (feriu, matou, roubou, quebrou) e volta a ela é parado por um guarda, que
**anda até o jogador** e cobra: "Alto lá, Igor! Vale tem uma queixa contra ti: feriu 2 dos nossos. Pela lei de
Ana, deves pagar multa de 6 esmeraldas." Aparecem quatro botões:
- **[Pagar N esmeraldas]**: tira as esmeraldas do inventário (pode pagar só uma parte).
- **[Pechinchar]**: uma vez por multa, o guarda pode baixar 25% (depende do coração dele: "Hm... está bem,
  está bem" ou "A lei é a lei"). Depois mostra o que o jogador tem de valor (diamante, ouro, ferro,
  netherite, maçã dourada, pérola do End..., e qualquer material que a vila esteja precisando), cada um com
  botão **[Dar N× ...]**, pegando só o necessário. Bens valem 80% do preço.
- **[Vou buscar]**: 1 dia de prazo para levar as esmeraldas até a vila.
- **[Recusar]**: fora da lei nessa vila: os guardas atacam na hora e toda vez que o virem lá. Ainda dá para
  pagar depois (o botão aparece quando os guardas gritam).

Valor: 3 esmeraldas por morador ferido, 15 por morte, 5 por roubo, 4 por destruição (mínimo 3, máximo 64).
Só conta o que aconteceu depois da última conta acertada. Pagou: todos da vila perdoam (lembram, mas não
guardam rancor) e a crônica registra. Cobrança ignorada por 1 dia, ou promessa vencida, vira recusa.

**Guardas na sua casa:** se a vila é de fora da lei para você e os exploradores dela conhecem a sua casa
(ponto de renascer), o líder manda **dois guardas a pé** (a viagem leva o tempo da distância, até 3.000
blocos; no máximo uma visita a cada 3 dias). Eles esperam perto da casa por até 1 dia. Se você estiver lá,
eles andam até você e falam à moda antiga: "Salve, Igor. Viemos de Vale, por ordem de Ana. Recebemos denúncia
de que feriu um dos nossos. Por isso, nosso senhor te impõe multa de 3 esmeraldas. Paga, e a paz voltará
entre ti e nossa gente." Mesmos botões. Pagou, prometeu ou recusou: viram as costas e vão embora andando.
Se você não estiver em casa, a crônica conta que "foram até a casa de Igor, mas não o encontraram".
Na porta, recusar não vira luta (só "nosso senhor saberá da tua resposta").

### Morar na vila (`/vila morar`) — 5.4
Com a sua cama (ponto de renascer) dentro de uma vila, `/vila morar` faz de você morador: os NPCs te
cumprimentam como vizinho e **qualquer** morador te oferece os pedidos da vila. Quem deve multa ou é malvisto
não pode; fora da lei perde a casa. `/vila` mostra onde você mora; `/vila sair` deixa de morar.

### Pedidos (`/pedidos`)
Nascem de necessidades reais:
| Pedido | Quando aparece | Quem pede | Como cumprir |
|---|---|---|---|
| Comida | reserva abaixo de 1,5 dia | cozinheiro ou fazendeiro | segurar comida na mão e falar com alguém da vila |
| Material | falta algo na obra ou na reserva do nível | construtor | ter o item no inventário e falar com alguém da vila |
| Monstros | 2+ monstros do mesmo tipo rondando a vila por duas olhadas seguidas (só com jogador perto) | guarda | matar perto da vila; depois falar com alguém |

- Recompensa: esmeraldas, se a vila tem; senão, o que sobra no estoque. Sem nada: "a gratidão da vila".
- Ao cumprir: quem pediu fica grato (lembrança pessoal), mais alguns moradores viram testemunhas, a ajuda
  vira **boato** que corre pelas conversas e entra na **crônica** ("Igor ajudou Vale: trouxe comida...").
- Aceitar e sumir: prazo de 3 dias (monstros: 1 dia). Passou, quem pediu fica decepcionado (desconfiança
  leve, que se perdoa com o tempo). Desistir (`/pedidos desistir N`) decepciona menos.
- Limites: 2 pedidos ativos por vila, 3 aceitos por jogador. Oferta sem ninguém aceitar some em 2 dias.
- `/pedidos` mostra os seus e os abertos na vila onde você está.

### Falas (pedido do dono: muitas, variadas, sem "jogador")
- As falas ficam num arquivo próprio, fácil de aumentar sem mexer no código:
  `lwe-neoforge/src/main/resources/data/livingworld/livingworld_dialogue/*.json` (qualquer datapack pode
  acrescentar mais). Hoje são **183 falas em 19 assuntos**: cumprimento (estranho, conhecido, amigo, vizinho,
  "ouvi falar de você"), rancor, medo, conversa do dia a dia, a casa do jogador, abertura das notícias, pedidos,
  agradecimento, aviso de perigo, multas (na vila e na porta), pechincha e o líder.
- Cada fala pode valer só para: um humor, uma espécie (Goblin fala "Grak...", Ogro fala "OGRO..."), um ofício
  (guarda, cozinheiro, ferreiro...), a hora (manhã, dia, tarde, noite), o tempo (chuva, trovão), o tamanho da
  vila, o rumo do líder, a personalidade de quem fala (corajoso, tímido, bondoso, frio, sociável, bravo...) e a
  situação (fome, obra, guerra). O NPC prefere a fala que mais combina e **não repete** as últimas 60 que
  aquela pessoa ouviu.
- **Tratamento:** os NPCs chamam o jogador de **"o senhor"**. Cada um escolhe com `/vila tratamento senhor`,
  `senhora` ou `nome`. Nenhuma fala diz "jogador" (um teste confere).
- **A casa do jogador:** quando o jogador está perto da própria cama, o jogo olha a casa e guarda uma
  descrição ("uma casa grande de pedra, com muitas janelas e uma horta"). Se os exploradores de uma vila
  passaram por ela, os moradores comentam: "O senhor é quem mora a leste daqui, não é? Nossos exploradores
  viram sua casa: uma casa grande de pedra, com muitas janelas e uma horta. Muito bonita!"

### Tela de conversa (feita, 2026-12-15)
Clicar num NPC abre uma tela de conversa **dentro do jogo**:
- o mundo continua aparecendo atrás (sem escurecer nem borrar) e o NPC **para e olha para o jogador** enquanto
  conversam (volta ao que fazia quando a tela fecha ou o jogador se afasta);
- no retrato, um **close no rosto do próprio NPC**, desenhado ao vivo (acompanha o mouse quando ele passa por
  cima); o enquadramento se ajusta ao tamanho de cada um (Goblin pequeno, Villager, Ogro grande);
- nome, humor (Estranho, Conhecido, Amigo, Vizinho, Rancor, Com medo, Cobrança), ofício, espécie e vila;
- a fala aparece aos poucos (Espaço, Enter ou clique mostram tudo);
- botões do próprio Minecraft, teclas 1 a 9: "Quais as novidades?", "Conte da vila", "O que pensa de mim?",
  "Quero morar aqui" (com a cama dentro da vila), "Pedir a Crônica", "Aceitar" pedido, Pagar/Pechinchar/Vou
  buscar/Recusar multa, "Até logo";
- chat, barra de itens e vida somem enquanto a tela está aberta.

A tela também abre sozinha quando o guarda vem cobrar a multa e quando os guardas chegam na porta de casa.
Quem entra sem o mod no cliente continua vendo tudo no chat, com botões clicáveis.

Fotos do jogo de verdade: [Villager](img/interface-conversa.png), [Goblin](img/interface-goblin.png),
[Ogro](img/interface-ogro.png), ["Conte da vila"](img/interface-vila.png).

`/lwe conversa demo [goblin|ogre|villager]` (administrador) cria uma vila de teste com um morador na frente e abre
a conversa, para ver a tela.

## O que acontece longe do jogador

### Crônica
- Registra sozinha: fundação, ruína, reocupação, troca de facção, novo nível, obra pronta ("Um novo poço
  ficou pronto em Vale"), fome, moradores novos, ataques e batalhas, guerra declarada, mineiros atacados,
  rota de comerciantes nova, líder morto e novo líder (com mudança de rumo), expedições e descobertas, e a
  ajuda dos jogadores.
- **Notícia viaja**: o povoado onde aconteceu sabe na hora; os outros só depois do tempo de um viajante
  chegar (um quarto de dia + 1 dia a cada 1.200 blocos; entre facções diferentes, 50% mais devagar).
  Notícia pequena (obra pronta) só chega aos vizinhos (700 blocos); média, 2.000 blocos; grande (ataque,
  guerra, nave perdida), 6.000. Passa de vila em vila.
- Exploradores que visitam outro povoado trazem todas as notícias de lá.
- Limites para o save não crescer: 4.000 acontecimentos, 300 por vila, 96 "já contei" por jogador.

### Líderes (2.3)
- Toda vila com gente escolhe um líder: mais velho, experiente, leal e corajoso; nobre tem preferência.
- A personalidade dele vira o **rumo** da vila: fortalecer as defesas (agressivo), fazer negócio (sociável),
  crescer em paz (empático/leal) ou explorar (curioso). Hoje o rumo muda: a vontade de atacar no conselho de
  guerra (chefe agressivo +25%, pacífico −25%) e a chance de mandar exploradores (60% contra 20%).
- Morreu ou foi embora: outro assume e a crônica conta se o rumo mudou ("antes era crescer em paz, agora é
  fortalecer as defesas").
- A opinião do líder sobre o jogador já pesava 3 vezes na reputação da vila.

### Expedições de exploração (2.6)
- Aldeia ou maior, com comida para 2 dias, a cada 4 dias no mínimo: dois moradores (batedor primeiro; nunca
  o líder nem guarda) vão de 250 a 700 blocos numa direção e voltam (~1 dia). Enquanto isso ficam "fora".
- Na volta contam o que acharam: a casa de um jogador perto do caminho (ponto de renascer: cama ou âncora;
  a vila passa a lembrar), outro povoado (trazem as notícias de lá), ruínas, um veio de minério (trazem
  minério para o estoque), boas terras, ou caça. 8% de chance de alguém não voltar.

## Para as outras sessões (API)

```java
// Naves, guerra, Ice and Fire...: frase pronta em português
dev.aetherfall.lwe.chronicle.Chronicles.record(NewsKind.SHIP, vila.id(), "A nave de Vale levou 2 passageiros a Ponte.");
dev.aetherfall.lwe.chronicle.Chronicles.record(NewsKind.SHIP_LOST, vila.id(), "A nave de Vale caiu no mar.", 3);
dev.aetherfall.lwe.chronicle.Chronicles.recordAt(NewsKind.SHIP_LOST, level, pos, "Uma nave caiu perto do Rio Fundo.", 3);
// Na simulação: sim.chronicle().record(...), sim.requests(), sim.leaders().agendaOf(vila), sim.exploration()
```
`NewsKind` tem SHIP, SHIP_LOST, ATTACKED, WAR, PEACE, DISCOVERY, OTHER etc. Importância: 1 vizinhos, 2 região,
3 região inteira.

## Comandos
| Comando | Quem | O quê |
|---|---|---|
| `/pedidos`, `/pedidos aceitar N`, `/pedidos desistir N` | todos | pedidos |
| `/multa`, `/multa pagar N`, `/multa pechinchar N`, `/multa buscar N`, `/multa recusar N` | todos | multas (os botões do chat chamam estes) |
| `/vila`, `/vila morar`, `/vila sair` | todos | morar na vila |
| `/vila tratamento senhor\|senhora\|nome` | todos | como os NPCs chamam você |
| `/cronica livro` | todos | pegar o livro com o líder perto (o botão no chat faz isso) |
| `/lwe cronica [vila]` | admin | últimas 30 notícias (de tudo, ou de uma vila, com quantas ela conhece) |
| `/lwe pedidos` | admin | todos os pedidos guardados |

## Save
Campos novos e opcionais em `livingworld.dat`: `chronicle`, `requests`, `exploration`, `justice` (multas,
visitas, moradores), `players` (tratamento e casa). Save antigo carrega
com tudo vazio (testado). Na primeira passada num mundo antigo a crônica só anota o estado das vilas, sem
inventar notícias.

## Testes
- Simulação (`./gradlew :lwe-sim:test`): `ChronicleTest` (6), `RequestTest` (6), `LeaderTest` (2),
  `ExplorationTest` (3), `FiveDaysTest` (5 dias de relógio normal: 3 vilas com líder, exploradores, e Vale
  sabendo de um ataque em Longe, 2.500 blocos, pela Ponte). Todos passam.
- Dentro do jogo (`./gradlew :lwe-neoforge:runGameTestServer`, `TalkGameTests`, jogador falso): pedido de
  comida de ponta a ponta (oferta, notícia contada, entrega de pão, esmeraldas, NPC vira amigo); zumbis
  viram pedido, abates contam, quem tem rancor não mexe no pedido; livro da crônica com várias páginas.
  `JusticeGameTests`: o guarda anda até quem feriu, cobra 6 esmeraldas, o jogador paga 2 e quita o resto
  pechinchando com diamantes, e a vítima perdoa; recusar faz o guarda atacar; dois guardas vão até a casa do
  jogador, andam até ele, falam e recebem na porta. `JusticeTest` (4) na simulação.

## O que NÃO foi testado / falta
- Não rodei no servidor com o pack inteiro nem com jogador de verdade (só jogador falso). Falta ver o
  chat no cliente real (botões, cores) e o ritmo dos pedidos numa partida longa.
- 5.1: desconto no comércio: o jogador ainda não compra das vilas (só do mercador da nave). Fica para quando
  a sessão da economia (C) fizer o comerciante da vila; a regra pronta para usar é `Talk.Mood` (amigo = desconto).
- 5.3: escoltar caravana (depende das caravanas da sessão C) e resgatar mineiro (o tipo existe, não é
  oferecido ainda).
- 5.4: a casa do jogador ainda não conta como cama da vila (isso mexe no planejador das vilas, sessão A) e não
  há votação para líder.
- 2.3: o rumo do líder ainda não muda a ordem das obras (mexeria no planejador de construções da sessão
  das vilas); só guerra e exploração.
- 2.6: exploradores não acham estruturas reais de outros mods (só pontos sorteados); podia usar o
  levantamento da região.
- Texto em português fixo no código (sem arquivo de tradução).
