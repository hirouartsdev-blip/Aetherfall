# 20 — Mundo vivo: crônica, conversa, pedidos, líderes e exploradores

Feito em 2026-12-14 no branch `claude/lwe-mundo-vivo` (itens 2.1, 2.3, 2.6 e seção 5 da lista
[19](19-o-que-falta.md)). Objetivo: o jogador **sentir que o mundo muda enquanto ele está fora**.

## O que o jogador vê

### Conversar com um NPC (botão direito)
1. **Cumprimento pela memória do próprio NPC** (não existe reputação mágica):
   - quem ajudou é chamado pelo nome: "Ah, Igor! Que bom te ver de novo.";
   - quem o NPC não conhece, mas os vizinhos falam bem: "Você é Igor, não é? Falam bem de você por aqui.";
   - quem tem rancor é mandado embora ("Não esqueci o que você fez. Saia.") e **não recebe pedido nem
     notícia**; com rancor muito forte, o NPC grita "Guardas!" e um guarda da vila vem até o jogador avisar
     (não ataca só por isso);
   - quem tem medo do jogador gagueja e não conversa.
2. **Pedidos** (ver abaixo): o NPC oferece com um botão verde **[Aceitar]** no chat; depois, ao conversar
   de novo, o jogador entrega e recebe a recompensa.
3. **Notícias**: o NPC conta 1 ou 2 coisas que **a vila dele já sabe** (os mais sociáveis contam 2). Ex.:
   "Um viajante contou ontem: Longe resistiu a um ataque de bandidos. (Isso foi há 3 dias.)". Nunca repete
   a mesma notícia para o mesmo jogador. Sem novidade, fala do dia a dia ("A comida anda curta por aqui").
4. Se os exploradores da vila acharam a casa do jogador: "Nossos exploradores passaram pela sua casa, ao
   norte daqui. Só olharam de longe, juro!"
5. O líder (ou um nobre/mago) oferece o livro **"Crônica de &lt;vila&gt;"** (botão **[Pedir a Crônica]**).
   Amigo ganha; estranho paga 1 esmeralda (vai para o estoque da vila). Um livro por dia.

### Agachar + botão direito: "o que ele pensa de mim"
Só para o jogador: sentimentos em palavras ("grato, confia em você"), as 3 lembranças mais fortes ("Lembra
que você ajudou a vila (há 2 dias)", "ouviu dizer" quando foi boato), a opinião geral da vila e, se for o
líder, o que ele quer para a vila.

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
| `/cronica livro` | todos | pegar o livro com o líder perto (o botão no chat faz isso) |
| `/lwe cronica [vila]` | admin | últimas 30 notícias (de tudo, ou de uma vila, com quantas ela conhece) |
| `/lwe pedidos` | admin | todos os pedidos guardados |

## Save
Campos novos e opcionais em `livingworld.dat`: `chronicle`, `requests`, `exploration`. Save antigo carrega
com tudo vazio (testado). Na primeira passada num mundo antigo a crônica só anota o estado das vilas, sem
inventar notícias.

## Testes
- Simulação (`./gradlew :lwe-sim:test`): `ChronicleTest` (6), `RequestTest` (6), `LeaderTest` (2),
  `ExplorationTest` (3), `FiveDaysTest` (5 dias de relógio normal: 3 vilas com líder, exploradores, e Vale
  sabendo de um ataque em Longe, 2.500 blocos, pela Ponte). Todos passam.
- Dentro do jogo (`./gradlew :lwe-neoforge:runGameTestServer`, `TalkGameTests`, jogador falso): pedido de
  comida de ponta a ponta (oferta, notícia contada, entrega de pão, esmeraldas, NPC vira amigo); zumbis
  viram pedido, abates contam, quem tem rancor não mexe no pedido; livro da crônica com várias páginas.
  Todos os 42 testes do mod passam.

## O que NÃO foi testado / falta
- Não rodei no servidor com o pack inteiro nem com jogador de verdade (só jogador falso). Falta ver o
  chat no cliente real (botões, cores) e o ritmo dos pedidos numa partida longa.
- 5.1: desconto no comércio (o jogador ainda não compra das vilas; só do mercador da nave) e "avisar de
  perigo" além do pedido de monstros.
- 5.2: NPC com rancor ainda não foge; o guarda chamado só avisa.
- 5.3: escoltar caravana (depende das caravanas da sessão C) e resgatar mineiro (o tipo existe, não é
  oferecido ainda).
- 5.4 (jogador como morador) não foi feito.
- 2.3: o rumo do líder ainda não muda a ordem das obras (mexeria no planejador de construções da sessão
  das vilas); só guerra e exploração.
- 2.6: exploradores não acham estruturas reais de outros mods (só pontos sorteados); podia usar o
  levantamento da região.
- Texto em português fixo no código (sem arquivo de tradução).
