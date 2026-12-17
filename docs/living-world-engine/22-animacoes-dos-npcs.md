# 22 — Animações dos NPCs: sentar, dormir e andar como o jogador

Escrito em 2026-12-17. Branch: `claude/lwe-animacoes`.

Pedido do dono: "As animações deles tá tudo bugado e por algum motivo eles ficam sentados. Eu não sei se eles estão
puxando a animação de sentado ou se, porque pararam de andar, sentaram no chão." Antes: "todas as animações, eles têm
que herdar as mesmas animações pra tudo do jogador... ele anda, ele senta, ele anda, ele senta... ele se movia com a
animação de sentado." E: "vi o Verde (guarda de armadura de diamante) andar sem animação nenhuma, parecia deslizar
pelo chão."

## O que estava errado

Gravei a vila de teste com o pack inteiro (Fresh Moves e FA+Player ligados) **antes** de mexer
(`video/animacoes-antes.mp4`). Achei três causas:

1. **"Dormir" virava sentar no chão.** De noite a atividade do morador é "dormir". O desenho do Villager mostrava
   "dormir" como **sentado no chão**, toda vez que o corpo parava, mesmo no meio do caminho para casa. Por isso ele
   "anda, senta, anda, senta": cada paradinha no caminho (virar uma esquina, recalcular o caminho) virava sentar.
   O mesmo acontecia de dia quando o vigia dá o alarme (quem não luta corre para casa como se fosse de noite).
2. **O lazer sentava no chão de propósito.** Sem banco livre, a folga e o jantar punham o morador sentado no chão
   em volta da fogueira. De longe parecia que ele tinha sentado porque parou.
3. **"Parado" era adivinhado do jeito errado.** O desenho decidia "parado" pela velocidade que o servidor manda, que
   chega atrasada no cliente. O corpo ainda andando aparecia sentado por um instante (andar na pose de sentado), e o
   tamanho e as pernas eram decididos em dois lugares diferentes, que às vezes discordavam (pernas de sentado em pé,
   ou corpo em pé afundado no chão). Com o FA+Player, que só conhece o "sentado" de quem está montado, o morador
   sentado no banco aparecia com as pernas em pé enterradas no assento.

## O que mudou

- **Só senta quem está num assento de verdade** (degrau de escada, laje, banco) **e parado**. Nunca no chão.
  - Na folga sem banco por perto, fica **em pé** na roda da fogueira, olhando o fogo, ou passeia e conversa.
  - No jantar, come sentado se achar banco perto; senão come **em pé** na roda.
  - Ao sentar, o corpo perde o embalo do andar (antes "andava sentado" uns centímetros até parar).
  - Quem chega no banco **fica sentado**: antes o "ande até o banco" continuava ligado, o corpo andava o último
    pedaço e levantava no tick seguinte (no teste com o pack ninguém ficava no banco).
  - O lugar de cada um na roda da fogueira às vezes cai em cima de um banco: aí ele **senta** no banco (antes ficava
    em pé em cima do degrau, ou sentava "no chão" ali, o que parecia sentado no banco).
  - Começou a andar, foi empurrado com força, entrou na água ou montou: levanta na hora.
- **Dormir é deitar na cama, como o jogador.** Quem chega na sua cama de noite deita com a pose de dormir do
  próprio jogo (e o FA+Player usa a animação dele de deitado). De manhã, ou se for atacado, chamado para a luta,
  mandado andar ou fugir, levanta e fica de pé ao lado da cama.
  - Sem cama pronta na vila: fica de pé perto do centro (antes sentava no chão).
  - A cama já tem alguém (dois moradores com a mesma cama): fica de pé no chão ao lado dela (antes ficava em pé em
    cima da cama).
  - No alarme do vigia de dia, quem corre para casa **não deita**: fica de pé, abrigado.
  - A cama **não é marcada como ocupada** (o corpo some quando o jogador vai embora e a cama ficaria "ocupada"
    para sempre). Dois moradores não deitam na mesma cama, e ninguém deita numa cama em que o jogador está.
  - Deitado, a cabeça não fica girando atrás de quem passa.
- **Uma decisão só de "sentado" por quadro**, igual para o corpo, as pernas e o FA+Player: sentado é estar num
  assento e o corpo não ter saído do lugar no último instante (o que o próprio cliente vê, sem esperar o servidor).
  Sentado no banco, as animações do FA+Player/Fresh Moves pausam e vale a pose do jogador sentado.
- **Goblins e Ogros** (modelo GeckoLib): a animação de "cochilar sentado no chão" de noite também saiu (tinha o
  mesmo defeito de sentar a cada parada). Na cama, deitam com o corpo inteiro.

## Andar "deslizando"

O balanço das pernas vem do próprio jogo: o cliente mede quanto o corpo andou de um instante para o outro, para
qualquer jeito de mover (andar normal, ajuste no posto da nave, espremer pelo convés, nadar). Conferi no código do
jogo (`LivingEntity.calculateEntityAnimation`). O que prendia as pernas paradas com o corpo andando era a **pose de
sentado ligada durante o andar** (causas 1 e 3 acima): essa pose trava as pernas. Isso saiu.

**O que não consegui provar aqui:** se, com o FA+Player/Fresh Moves, o guarda andando sempre balança as pernas. O
computador de teste roda o pack a uns 2 quadros por segundo e o servidor do jogo chegou a ficar 19 segundos atrasado;
entre um quadro e outro o morador já terminou de se mexer, então ele aparece sempre parado na medida (e o vídeo pula).
Num vídeo de perto, um morador passando aparece inclinado para a frente com as pernas juntas em alguns quadros: pode
ser só o quadro pego no meio do passo, ou pode ser o FA+Player desenhando o morador com uma pose do jogador que não
serve para ele. **Precisa o dono olhar no jogo dele.** Se o guarda ainda deslizar, dá para desligar as animações
do pacote (FA+Player/Fresh Moves) só nos moradores enquanto andam: eles passam a andar com o passo normal do jogador
do Minecraft. Não fiz sem a decisão do dono.

Ainda pode deslizar, e é de propósito: quem está **no timão** ou **no posto da nave** é carregado pela nave (as pernas
ficam paradas, como o jogador em pé numa nave andando), e o ajuste fino de poucos centímetros no posto quase não mexe
as pernas.

## Fotos e vídeos

- Antes: de noite, os moradores sentados no chão perto da fogueira: `img/animacoes/antes-noite-sentados-no-chao.png`;
  folga: `img/animacoes/antes-lazer.png`; vídeo `video/animacoes-antes.mp4`.
- Depois: guarda sentado no banco no jantar (pose do jogador sentado): `img/animacoes/banco-sentado.png`; folga em
  pé na roda: `img/animacoes/depois-lazer.png`; morador deitado na cama com a pose de dormir do jogador:
  `img/animacoes/deitado-na-cama.png` (nessa foto o segundo morador, que ganhou a mesma cama, ainda ficava em pé em
  cima dela; isso foi corrigido depois: agora ele fica no chão ao lado, `img/animacoes/segundo-morador-ao-lado-da-cama.png`).
  Vídeo `video/animacoes-depois.mp4` (dia, jantar, folga, noite na casa, manhã com a cama vazia).
- O vídeo é de um computador lento (cerca de 2 quadros por segundo): os movimentos pulam.

## Testes

- `./gradlew :lwe-sim:test`: 288 testes, todos passam.
- `./gradlew :lwe-neoforge:runGameTestServer` (84 testes; rodei várias vezes, 4 com o código final):
  - Os dois testes novos passaram em todas:
    - `withoutbenchesnobodysitsontheground`: praça sem banco, jantar e folga; ninguém senta e todos comem (em pé).
    - `aresidentliesinbedatnightandgetsupinthemorning`: de noite deita na cama com a pose de dormir do jogo, não
      fica sentado, a cama não fica marcada como ocupada, outro não deita na mesma cama; de manhã levanta e fica de pé.
  - Falharam às vezes os testes que já eram instáveis: `guardsvisittheplayershouse`, `aworkerdoesnotkeepafighttarget`,
    `freetimeisspentsittingtalkingandwalking`, `aherderleadsawildcowtothepen` e uma vez `foodrequestroundtrip`.
  - No meio do trabalho, `dinneriseatensittingtogether` e `pillagerssurroundaloneenemy` falharam juntos 3 vezes.
    A causa era minha: tinha deixado o "levanta quando se mexe" sensível demais e um esbarrão do vizinho levantava
    quem estava no banco (sem o "sentar no chão" de antes, o teste do jantar ficou sem ninguém sentado). Voltei ao
    valor de antes; nas 4 rodadas finais os dois passaram. A mensagem do teste do jantar agora diz onde está cada
    um, quem é o alvo e o que está fazendo, para achar a causa se falhar de novo.
- No jogo com o pack inteiro (Fresh Moves e FA+Player ligados): vila de teste plana com fogueira, 4 degraus de banco,
  uma casa com cama (`ctov_plains_small_1`), 6 lavradores e 2 guardas; de dia, jantar, folga, noite e manhã. Roteiro
  em `ferramentas/testes/roteiro-animacoes.txt`. O jogo confirmou o morador deitado na cama
  (`data get entity ... SleepingX`).
  - No modo espectador os moradores não aparecem (o mod só cria corpos perto de quem joga): use o criativo.
  - No mundo plano, slimes perto da vila fazem o vigia dar alarme o tempo todo (ninguém janta nem folga): use
    `difficulty peaceful`.

## Achado fora da animação (não mexi)

- **Os moradores não abrem portas.** O caminho deles trata porta fechada como parede: com a porta fechada, não
  chegam na cama dentro de casa e ficam de pé do lado de fora. No teste tirei a porta da casa. O branch
  `claude/lwe-goblins` só ensina a travessura dos Goblins na porta do jogador, não serve para isto.
- A vila demora uns 20 segundos para achar os bancos (olha 96 colunas por vez num raio de 40 blocos); no começo do
  jantar todo mundo come em pé. Na folga, sentar no banco é uma das 4 escolhas (22% a cada minuto).

## Onde mexi

- `entity/CivilianBody.java`: deitar e levantar da cama (`lieInBed`, `stopSleeping`, `wakeIfNeeded`), levantar do
  banco ao andar (`standUpIfWalking`, chamado também depois do cérebro decidir andar), animação GeckoLib.
- `entity/ai/RoutineStep.java`: de noite, na cama, deita; no alarme só se abriga; cama de outro, fica de pé ao lado.
- `life/VillageLeisure.java`: sem sentar no chão (`ringStand` no lugar de `ringSit`), jantar em pé quando não há banco,
  e quem chega no banco apaga o "ande até o banco" (antes levantava no tick seguinte e ninguém ficava sentado).
- `client/VillagerPlayerModel.java`, `client/VillagerPlayerRenderer.java`, `client/EmfCompat.java`: uma decisão só de
  "sentado" (`VillagerPlayerModel.seated`), sem "dormir sentado".
- `life/LeisureGameTests.java`: os dois testes novos.

Nada do save mudou de formato: deitado usa o campo do próprio jogo (`SleepingX/Y/Z`, opcional).
