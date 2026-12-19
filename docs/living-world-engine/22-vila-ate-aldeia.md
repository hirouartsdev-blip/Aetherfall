# 22 — Vila chegando a Aldeia no pack, rumo do líder e estradas entre vilas

Escrito em 2026-12-16 pela sessão das vilas (branch `claude/lwe-vilas-v2`). Itens 1.3, 2.3 e 2.4 de
[19-o-que-falta](19-o-que-falta.md).

## Por que nenhuma vila virava Aldeia (item 1.3)

A pista da sessão anterior estava certa, e o teste no pack achou mais três problemas.

1. **Casas antes da plantação.** A vila de Villagers nasce com 8 moradores e nenhuma cama. O planejador só
   aceitava fazer a plantação depois de ter cama para todos (8 camas). Com casas de 1 cama, isso levava a semana
   inteira. **Agora:** com as 2 casas que a Aldeia pede de pé (ou com metade das camas), a plantação vem antes
   de mais casas.
2. **Casa escolhida pela novidade.** Na vila pequena, a casa que a vila ainda não tinha vinha antes da mais barata.
   O Vau das Pedras escolheu a casa média (530 blocos) só por ser nova, e a do pescador (323 blocos por 1 cama)
   vinha primeiro por ter prioridade 0. **Agora:** até virar Vila, a vila escolhe pelo custo de cada cama. Cada
   cópia que a vila já tem deixa a planta 50% mais cara na conta, para variar sem escolher a mais cara.
3. **Mineiros em cima das copas.** O mineiro que ganhava corpo de novo aparecia na altura das folhas, não do chão.
   Na floresta do Dynamic Trees ele ficava em cima do abeto, sem descer, e o grupo nunca chegava à mina. A casa
   ficou parada dias esperando pedra. **Agora:** o corpo aparece no chão. Ao "pular" no caminho, nunca para em cima
   de árvore, incluindo as folhas do Dynamic Trees, que não têm a etiqueta de folha do jogo. Quem já estiver numa
   copa desce sozinho em 30 s, se ninguém estiver olhando.
4. **Moradores presos numa caverna.** Trigal nasceu em cima de uma caverna. 5 dos 8 moradores caíram nela e ficaram
   20 blocos abaixo, sem trabalhar. **Agora:** quem está mais de 6 blocos abaixo do chão, sem céu em cima, fora das
   construções da vila (a toca dos Goblins não conta) e longe de um grupo de mineração ou de uma tropa, volta para
   o chão da vila depois de 30 s, se ninguém estiver olhando.
5. **Minas em cavernas fechadas.** O levantamento aceitava como mina um vão de ar ao lado de pedra até vários blocos
   abaixo da superfície. **Agora:** só vale mina com céu aberto em cima (encosta, paredão, boca de caverna). Uma mina
   muito acima ou abaixo da praça conta como mais longe.

Também corrigido: as camas de uma vila antiga adotada contavam no comando de informação, mas não na escolha da
obra.

### Teste no pack (2026-12-16)

Servidor com os 248 mods, 1 jogador de teste, vila de Villagers **Trigal** fundada numa floresta de abetos do
Nature's Spirit (Dynamic Trees) em cima de uma caverna, com 8 moradores. É o mesmo começo do Vau das Pedras.

| | Antes das correções | Depois |
|---|---|---|
| Primeira obra | casa grande (339 blocos, a mais barata por cama) | — |
| Segunda obra | — | **a plantação** (antes era a 6ª) |
| Mineração | 12 idas sem caminho; a casa parou em 239/339 por 76 pedregulhos | o grupo chega à mina e traz pedra (uma ida trouxe 128) |
| Moradores presos | 5 na caverna, 2 em cima das copas | 27 resgates em ~10 dias de jogo (caem de novo pelo mesmo buraco; ver "Falta") |
| Aldeia | — | **virou Aldeia** com 3 casas e a plantação |

Trigal virou Aldeia entre os dias 17 e 19 depois da fundação. Os primeiros ~10 dias foram perdidos com a mineração
travada, antes das correções; depois delas, levou ~9 dias. No fim da rodada (dia ~32): **13 moradores, 13 camas,
4 casas (3 grandes e 1 pequena), plantação**. Faltam a oficina (ferreiro em obra) e mais 1 guarda para
virar Vila. Nenhum erro do Living World no log.

![Trigal, Aldeia: casas de abeto e a plantação (árvores e mato tirados da imagem)](img/v2-trigal-aldeia-outro-lado.png)
![Trigal do outro lado](img/v2-trigal-aldeia.png)
![Trigal com a floresta](img/v2-trigal-com-floresta.png)

As imagens são geradas dos blocos do próprio mundo salvo (`ferramentas/region2nbt.py` + `nbtrender.py`, com os jars
do pack em `TEXJARS` para as cores dos blocos de mods). Nas duas primeiras, árvores e mato foram tirados para a vila
aparecer. A torre de pedra já existia no mapa; não é da vila.

## Rumo do líder muda a ordem das obras (item 2.3)

Depois das camas e do que o próximo nível pede, os prédios extras seguem o rumo do líder. A lavoura vem sempre
primeiro.

| Rumo | Vem antes |
|---|---|
| Guerreiro | torre de vigia (com 4 moradores) e oficina (com 6) |
| Comerciante | banca de mercado (com 8, em vez de 12) e depósito |
| Construtor | estábulo, poço e casas para gente nova (3 camas sobrando, em vez de 2) |
| Explorador | biblioteca e mapas (com 12, em vez de 20) e torre de vigia |

Sem líder vivo, a ordem de sempre. Teste: `HamletGrowthTest.theLeadersAgendaChangesWhatComesNext`.

## Estradas entre vilas (item 2.4) — parte da simulação

- Uma vez por dia, cada vila de nível Aldeia ou mais, com construtor e sem estrada em obra, começa uma estrada até
  a vila amiga mais perto que ainda não está ligada a ela: mesma facção, mesma civilização ou aliada, até 400 blocos.
- A obra anda dos dois lados: 24 blocos por dia de cada vila com construtor, 48 se a vila não tem outra obra.
- Pronta: a crônica conta ("Uma estrada agora liga X e Y"). A caravana entre as duas anda 50% mais depressa e corre
  40% menos risco de emboscada de monstros.
- Fica no save em `communities.highways` (campo novo e opcional: saves antigos começam sem estrada).
- **Falta:** pôr os blocos no mundo. A estrada fica em trechos de 24 blocos, já marcados no save como prontos, postos
  ou sem caminho. Falta o lado do jogo traçar e pôr o caminho de terra quando o trecho estiver carregado, como as
  estradas de dentro da vila. Ainda não testado no pack.

## Testes

- Simulação: `HamletGrowthTest` (4 testes novos); todos os testes da simulação passam.
- Pack: a rodada acima.

## Falta

- O buraco por onde os moradores de Trigal caem na caverna continua lá (o resgate os tira, mas eles caem de novo).
  O certo é a vila tapar o buraco, ou o caminho desviar dele.
- Estradas entre vilas no mundo (blocos).
- Rodada com Goblins e Pillagers depois destas correções.
