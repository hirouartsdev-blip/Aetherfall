# Aether Golems

Addon do **Iron's Spells 'n Spellbooks** que usa o **Sable** para fazer golens de blocos reais, com física.
Minecraft 1.21.1, NeoForge 21.1.x. Precisa de: Iron's Spells 3.16+, Sable 2.0+.

## Despertar

| Magia | Escola | O que faz |
|---|---|---|
| **Despertar Golem** | Evocação | O Totem da Imortalidade vira o núcleo. Ele arranca do terreno o que estiver mais perto (pedra, terra, madeira, ferro…) e se monta. Dura enquanto tiver mana. |
| **Despertar Golem da Natureza** | Natureza | Magia direta, sem totem: gasta uma **Semente Ancestral**. O golem **brota do chão** como uma árvore crescendo: primeiro os pés, depois as pernas, o tronco, os braços e por fim a cabeça. É quase todo de madeira (a madeira depende do bioma: carvalho, bétula, abeto, selva, acácia, carvalho escuro, mangue, cerejeira). Só a parte de cima (cabeça e ombros) tem folhas e azaleia. É **temporário**: dura 90 s (+30 s por nível); o relógio só começa depois que ele termina de crescer. Quando acaba, ele se desfaz em folhas e não deixa blocos no mundo. |

**Semente Ancestral**: muda qualquer + farinha de osso + bagas brilhantes + esmeralda → 2 sementes (sem forma).

O golem de pedra **nasce do chão**: os blocos chegam e ele vai crescendo agachado, com as mãos perto do chão; quando fica completo, ele se levanta devagar, rangendo, e o chão treme.

### Segure para crescer

As duas magias de despertar são de **segurar o botão**. Enquanto você segura, ela gasta mana a cada meio segundo, aparece no
chão um círculo do tamanho do golem e sobe uma coluna de pó até a altura que ele vai ter (a barra mostra a altura e a
porcentagem). Ao **soltar** (ou quando a mana acaba, ou depois de 6 s) o golem nasce do tamanho que a carga chegou:

- **um toque**: golem pequeno, ~6 blocos de altura (uns 60 blocos de corpo);
- **segurando até o fim**: o máximo pelo nível da magia: nível 1 ~17 blocos, **nível 3 = o golem grande de sempre (21)**, nível 5 ~25.

Tudo acompanha o tamanho: alcance dos golpes, força (golem menor bate bem mais fraco), raio dos impactos, passo e
velocidade, mana do núcleo. O limite fica perto da altura atual, que já é grande.

O golem serve a quem o despertou. O golem de pedra gasta mana do núcleo com o tempo: o custo é fixo mais um tanto por bloco.
Quando a mana acaba, ou o núcleo é destruído, ele desmonta e os blocos voltam ao mundo.

## Comandos (aparecem sozinhos na roda de magias)

Quem tem uma das magias de Despertar no livro ou cajado ganha, logo depois dela na roda, três magias de comando
(quase sem custo de mana):

- **Golem: Atacar**:
  - Mirando numa criatura ou jogador, aparece o contorno de alvo do Iron's. Seus golens vão até ela e escolhem o golpe (veja abaixo).
  - Mirando no chão, o golem mais perto (ou o que você está olhando) **levanta os braços, ajoelha e bate no chão**, com onda de choque. Fica um tempo travado com os braços apoiados (dá para subir correndo até o ombro) e se levanta devagar.
- **Golem: Andar**:
  - Aponte o cajado e o golem anda naquela direção sozinho, sem segurar o botão.
  - Para quando receber outro comando ou bater numa parede.
  - Em cima do golem (no ombro, por exemplo), o comando vale para o golem que você está montando.
  - **Agachado**, a magia manda parar.
- **Golem: Dormir/Acordar**:
  - Olhando para um golem, alterna só ele.
  - Sem mirar: se algum dos seus estiver acordado, todos dormem; se todos estiverem dormindo, todos acordam.
  - Dormindo, o golem desaba num monte de blocos e **não gasta mana**. Ao acordar, levanta dali e repõe o que faltar.
  - Dá para deixar vários golens prontos antes de uma luta de chefe e acordar todos juntos.

- **Golem: Mão / Abaixar**:
  - O golem que você olha (ou o mais perto) vem até você, ajoelha e **espalma a mão no chão** na sua frente.
  - Suba na mão: ele levanta devagar e deixa o braço reto na altura do ombro, como uma **ponte até o ombro**.
  - **Agachado**: ele abaixa com as duas mãos no chão e fica assim (rampa para subir) até o próximo comando; agachado de novo, levanta.

### Golem contra golem

Com **Golem: Atacar**, mire no **corpo de outro golem** (de outro mago ou sem dono): seus golens partem para cima dele.
Para fazer seus próprios golens brigarem entre si, mire num deles **agachado**.
Os golpes arrancam blocos do corpo do outro (os blocos caem como entulho), dão tranco na parte atingida, e o núcleo
sofre mais quanto mais aberto estiver o peito. Pedras e braços arremessados também arrancam blocos.
O golem continua **ignorando** quem bate nele sem ordem (ele é só um monte de terra: não pensa em vingança).

## Magia: Zoltraak

| Magia | Escola | O que faz |
|---|---|---|
| **Zoltraak** | Evocação | Feixe branco e violeta que sai de um círculo mágico na mão. **Segure para carregar** (até 3 s, gastando mana a cada meio segundo; o círculo cresce, partículas convergem, o som sobe e soa um sino na carga máxima) e **solte para disparar**. Um toque é um feixe fino que mal arranha; a carga cheia é grossa, atravessa o golem e treme a tela. Atravessa todas as criaturas na linha. Num golem, **apaga a matéria** (de ~2 a 8 blocos de fundo, os blocos somem) e trava a regeneração (2 a 18 s, fumaça roxa). Com **metade da carga ou mais**, passar por uma **junta** decepa o membro inteiro: pescoço (cabeça), ombro (braço todo), cotovelo (antebraço), quadril (perna toda), joelho (canela). O membro cai como corpo físico e vira entulho; com a regeneração travada, o golem luta mutilado. Acertar o peito fere o núcleo. |

## Resistência

- **Sem pernas ele não para.** Sem as duas pernas, o tronco desce até o chão e ele **se arrasta com os braços**
  e luta deitado (varrida com um braço, martelada de cima; longe, ainda arranca e arremessa pedra). Com uma perna só,
  ajoelha no toco e faz o mesmo. Quando as pernas voltam a crescer, levanta devagar.
- **Regeneração** depois de montado é limitada (`regenPerSecond`, 4 blocos/s no padrão). Montar a primeira vez continua rápido.
- **Alguém em cima dele** (jogador que não é o dono nem aliado, monstro, ou o próprio alvo): ele se **sacode**
  (torce o tronco, dá trancos nos ombros e pula) e depois dá um **tapa no próprio ombro**. Se a pessoa insiste,
  ou se **entrou dentro dele** (cavou até o peito), ele **explode em blocos**, joga todo mundo longe e **se remonta**.
  O dono pode subir à vontade.
- **Buraco não desmonta**: se ele cai ou pisa num buraco, aceita onde o corpo caiu, levanta lá embaixo e sai **escalando** (degraus de até ~4,5 blocos quando está preso). Desmontar e remontar só como último recurso, se falhar várias vezes seguidas.
- **Água**: água não é chão. O golem de pedra afunda e **anda pelo fundo**, 40% mais devagar, soltando bolhas e com som abafado.
- **Não fica mais preso**: só anima o passo quando anda de verdade (antes "andava no lugar" balançando os braços);
  preso num degrau ou parede a caminho do alvo, soca o que está na frente e, se não adiantar, se desfaz e se remonta
  mais à frente. Se não acha pedra para arrancar, vai a pé em vez de ficar ajoelhando em loop. Nenhum golpe passa de 20 s.

## Golpes

O golem escolhe o golpe pelo tamanho do alvo, pela distância e por quantos inimigos estão em volta:

**Soco direcionado**: quando o alvo está na altura do peito ou do ombro dele (ou é do tamanho dele, ou maior), o golem
mira com o corpo todo: agacha dobrando os joelhos se o alvo está mais baixo que o ombro, estica na ponta dos pés se está
mais alto, inclina, gira a cintura para o lado do alvo e o braço aponta do ombro até o centro do alvo. Só bichos bem
menores que ele (abaixo do joelho) levam golpes de cima para baixo (martelo, pancada dupla, pisão). Os limites são
proporcionais ao tamanho do golem: um golem pequeno soca um zumbi de frente.

| Golpe | Quando | Como |
|---|---|---|
| **Soco** | alvo do tamanho dele | puxa o braço para trás girando o tronco e soca reto |
| **Pancada dupla** | alvo pequeno no chão (o golpe principal) | ergue os **dois braços** acima da cabeça e se joga para frente: o tronco deita quase na horizontal (como uma prancha) por cima das pernas abertas e dobradas, e os dois punhos batem no chão lá na frente: onda de choque grande. Fica um tempo com os punhos no chão e levanta devagar |
| **Martelada** | alvo pequeno (alternando) | ergue o braço, ajoelha e martela; o punho no chão dá onda de choque; fica travado e levanta devagar |
| **Pisão** | alvo pequeno colado nos pés | abre os braços para equilibrar, sobe o joelho bem alto com o tronco por cima da perna e pisa com tudo, jogando o peso: o chão racha |
| **Gancho** | alvo grande ou no alto | agacha e sobe o braço de baixo para cima |
| **Giratório** | cercado (3+ inimigos) | abre os braços e gira; se os alvos forem baixos, agacha e gira rente ao chão; fica tonto depois |
| **Arremesso de pedra** | alvo longe (16+ blocos) | ajoelha, põe a mão no chão, **arranca um pedaço do terreno**, ergue acima da cabeça e arremessa |
| **Arremesso do braço** | alvo longe (alternando com a pedra) | arranca o próprio antebraço e arremessa; o braço **volta a crescer** |
| **Clava** | de vez em quando | **arranca uma árvore inteira** (tronco e copa) perto dele, ou um pilar de terreno se não houver árvore, e usa como clava: ergue e desce com tudo. Depois de 5 pancadas ela se parte e cai. Com o alvo longe, **arremessa a árvore** |

### Impactos

- **Tranco:** quando um golpe acerta o chão, com o som do impacto, quem está até 7 blocos dali e não levou o golpe é empurrado para longe (mais forte perto do centro) (o dono e as invocações dele, com metade da força). Quem está em cima do golem não sente.
- **Chão desalinhado:** os blocos em volta do impacto saltam, tortos, numa onda que sai do centro, e depois voltam ao lugar. É só visual (feito com Block Display do próprio jogo): o bloco de verdade não sai do lugar.
- **Rachaduras:** o chão embaixo do golpe fica trincado (a mesma rachadura de quando se minera) e solta lascas e brasas. O chão **nunca quebra**, para não abrir cratera e ele cair nela.
- **Blocos quebrando:** soco, clava e o que ele arremessa trincam o que tocam acima do chão (paredes, árvores, casas). Golpe de novo no mesmo bloco trinca mais, até quebrar. Terra, areia, folhas e madeira quebram num golpe; pedra em dois; bloco de ferro em três; obsidiana e bedrock aguentam. No máximo 6 blocos por golpe. A trinca some depois de uns 20 segundos sem apanhar. Respeita a regra `mobGriefing`.

Tudo que ele arremessa é feito de blocos de verdade, com física. Depois de um tempo no chão, os blocos voltam ao mundo
(o braço do golem da natureza vira folhas e some).

## Dynamic Trees (opcional)

Não é obrigatório. Se o **Dynamic Trees** estiver instalado, ele entra como complemento:

- O golem da natureza continua sendo de toras, mas ganha **galhos de várias grossuras** do Dynamic Trees: gravetos finos saindo da copa e dos ombros, e galhos grossos e retorcidos misturados nas mãos e nos pés.
- A **clava** também arranca as árvores do Dynamic Trees (os galhos vêm junto, cada um com sua grossura). As folhas viram folhas normais que não secam, e o solo com raiz embaixo do tronco volta a ser terra.

## Física de verdade

Cada parte do corpo (tronco, cabeça, braços, antebraços, coxas, canelas) é um corpo do Sable feito de blocos de verdade:

- Os blocos não têm vida extra. Madeira pega fogo e queima.
- Quebrar a perna derruba o golem: com uma perna ele tomba para o lado; sem as duas, desaba.
- O chão embaixo dos pés nunca é arrancado, para ele não afundar.
- Dá para subir e ficar em cima dele (ombro, cabeça) enquanto ele anda ou luta, sem montar: é só ficar em pé lá em cima.
- Dá para **colocar blocos nele**, como numa nave do Create Aeronautics: eles andam junto com a parte do corpo onde foram colocados. Quando o golem desmonta, esses blocos voltam ao mundo.
- Cada passo faz um som pesado, levanta poeira e **treme a câmera** de quem está perto; golpes no chão tremem mais.
- Os braços nunca dobram para trás: o cotovelo e o joelho têm limite, e o antebraço sempre acompanha o braço de cima. Para alcançar o chão ele se ajoelha em vez de esticar só o antebraço.

## Configuração (`config/aethergolems-server.toml`)

| Grupo | Opções |
|---|---|
| Montagem | `maxFlyingBlocks`, `pullRadius`, `footProtection`, `blockMaxHardness` |
| Mana | `baseMana`, `manaPerSpellLevel`, `manaDrainBase`, `manaDrainPerBlock` |
| Movimento | `walkSpeed`, `turnSpeed`, `partSpeed`, `partAccel`, `partTurn`, `flySpeed` |
| Combate | `punchDamage`, `slamDamage`, `commandRange`, `breakBlocks` (quebrar blocos), `blockToughness` (quantos golpes os blocos aguentam), `groundShatter` (chão desalinhado), `golemPunchBlocks` (blocos que um soco arranca de outro golem), `shakeOffRiders` |
| Regeneração | `regenPerSecond`, `regenSuppressedFactor` (quanto sobra da regeneração com o Zoltraak) |
| Visual | `refineSoil` (terra vira musgo), `bevelEdges` (quinas em escada/laje) |

## Compilar

```
./gradlew build      # jar em build/libs
```

O teste automático com prints (só no ambiente de desenvolvimento) fica em `src/main/java/.../dev/AutoTest.java` e não vai no jar:

```
AG_AUTOTEST=true ./gradlew runClient                 # golem de pedra: todos os comandos
AG_KIND=nature AG_AUTOTEST=true ./gradlew runClient  # golem da natureza
AG_SCENARIO=features AG_AUTOTEST=true ./gradlew runClient  # sem pernas, Zoltraak, golem x golem, intrusos, Mão
AG_ONLY=VERSUS,HAND AG_SCENARIO=features AG_AUTOTEST=true ./gradlew runClient  # só algumas fases
```

As dependências para o teste ficam em `run/mods` (Iron's, Iron's Lib, GeckoLib, Curios, Player Animation Lib, Sable).
