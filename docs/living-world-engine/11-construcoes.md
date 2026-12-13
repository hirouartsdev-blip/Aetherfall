# 11 — Construções (Fase 4: E7a, E7b, E7c)

## E7a — Catálogo e lista de materiais
- As construções são dados (`data/livingworld/livingworld/buildings/*.json`): função (moradia,
  oficina, estábulo, torre…), estrutura do jogo usada como planta, quem constrói (espécies) e prioridade.
- As 14 plantas atuais usam só estruturas do próprio Minecraft (vilas e posto Pillager), lidas pelo
  gerenciador de estruturas do jogo (`BlueprintReader`). As estruturas aprovadas de outros autores
  entram depois, com crédito, quando forem convertidas.
- `BlueprintAnalyzer` transforma a planta em lista de materiais (itens), camas, estações e armazenamento.
- `MaterialBooks` acha as receitas do jogo que levam do que a aldeia coleta até cada material
  (tábua ← tronco, vidro ← areia no forno, tronco descascado ← machado…). 13 de 14 construíveis;
  o templo precisa de suporte de poções (vara de blaze, do Nether) e fica de fora, como deve.

## E7b — Obra na simulação
- `SettlementPlanner` escolhe a próxima obra pela necessidade (camas para todos, lavoura, estábulo,
  oficina, torre de vigia para Illagers, biblioteca e templo em aldeias grandes) e reserva um lote em
  anel em volta da praça.
- Os materiais saem do estoque, com registro no livro-caixa. Artesãos fazem tábuas, portas, vidro;
  a fornalha é fabricada e instalada quando uma receita precisa dela.
- A obra só avança na proporção do material entregue. Pronta, a construção dá a função dela
  (camas, estações, espaço de estoque).

## E7c — Blocos no mundo
`BuildPlacer` coloca no mundo, bloco por bloco, o que a obra já fez no papel.

- **Só com os chunks do lote carregados.** Nunca carrega chunk. Longe dos jogadores, a obra anda
  só no papel; quando alguém chega perto, os blocos que faltam vão aparecendo.
- **Limite:** `[building] blocksPerSecond` (padrão 48) para o servidor inteiro, dentro do orçamento de
  tempo da simulação. `[building] enabled = false` deixa as obras só no papel.
- **Ordem:** blocos inteiros de baixo para cima, depois o que se apoia neles (portas, tochas, camas).
- **Lote conferido antes do primeiro bloco:** o piso fica no nível do chão (mediana do terreno);
  inclinação máxima de 4 blocos; nada de árvore no lote nem na borda (tronco, folha, galho ou solo de
  raiz do Dynamic Trees), nada de água ou lava, nada que não seja natural. Lote ruim → a obra muda de
  lote (até 24 lotes examinados) ou fica parada com o motivo, visível em `/lwe settlement info`.
- **Nunca destrói construção de ninguém:** só troca ar, mato, terra, areia, pedra, cascalho, argila e
  neve. Se depois de escolhido o lote aparecer um bloco de jogador no caminho, a obra para antes dele.
- **Nivelamento:** o mato de dentro da casa é limpo e o vão embaixo do piso (até 6 blocos) é
  completado com terra, sem cobrar material (é a terra tirada ao nivelar).
- **Jogador dentro da área da obra:** ela espera ele sair.
- **Baús e barris vão vazios:** o saque das estruturas vanilla não é copiado.

Comandos de administrador (para testes): `/lwe building plan <construção>` reserva o lote dessa
construção no assentamento mais próximo; `/lwe building complete` termina a obra no papel sem gastar
material (o comando aparece no log do servidor).

### Testes
- GameTests: casa girada 90° sobe só até o progresso do papel e depois termina; porta girada junto,
  com as duas metades; mato limpo; árvore e baú de jogador recusam o lote; obra para antes do baú
  e não o destrói.
- Simulação: mudança de lote para um lote aprovado pelo mundo, sem sobrepor outros; sem lote bom a
  obra fica parada com o motivo; depois do primeiro bloco a obra não muda mais; tudo sobrevive ao salvar.

### Limitações
- Construtores ainda não aparecem andando e carregando blocos: os blocos surgem no ritmo da obra.
  Os corpos dos NPCs trabalhando no canteiro vêm com a coleta física (E6c).
- A madeira da planta é fixa (casa de carvalho pede carvalho). Trocar pelo tipo de madeira da região
  é um passo futuro.
- Ruas e caminhos entre as casas ainda não são feitos.

### Teste no servidor com o pack completo (2026-12-12)
Aldeia "Bosque" numa floresta do Dynamic Trees (mundo de teste separado). `/lwe building plan
livingworld:plains_small_house` reservou o lote em (-713, -661); ao conferir o terreno, o mod achou
folhas de carvalho do Dynamic Trees no lote e mudou a casa para (-726, -669), sem árvore. Com
`/lwe building complete`, os 153 blocos apareceram em poucos segundos (48 por segundo). Nenhuma
árvore foi cortada. Imagens geradas dos blocos do próprio mundo salvo (`ferramentas/region2nbt.py`
recorta a área do save e o renderizador da Fase 1 desenha):

![Casa na floresta](img/e7c-casa-na-floresta.png)
![Close da casa](img/e7c-casa-close.png)

## Preparo do terreno (2026-12-13)

Pedido do dono: nenhuma construção flutuando nem enterrada. Antes do primeiro bloco da casa, a obra prepara o terreno **aos poucos**, usando metade do ritmo de blocos da obra (`Terrain.java`).

1. **Escolha do lote.** O piso fica na altura da maioria do chão (a mediana). O lote é recusado se:
   - o terreno sobe ou desce mais de 4 blocos dentro dele;
   - alguma coluna não tem chão firme a até 6 blocos embaixo do piso (buraco, caverna, beira de penhasco);
   - ou pelas regras de antes: árvore, água, lava ou construção de alguém.
2. **Dentro do lote:**
   - O vão embaixo do piso é enchido de baixo para cima com terra. Na borda, quando a fundação passa de 1 bloco, vira pedregulho e aparece como alicerce.
   - O topo do chão recebe a "pele" do terreno em volta: grama, areia, neve ou pedra.
   - Terra, pedra natural e mato acima do piso são cavados até 2 blocos acima do telhado, onde a casa não põe bloco.
3. **Em volta (2 blocos):** o terreno desce ou sobe em rampa, da altura do piso até a altura do chão logo depois da faixa. A casa não fica no fundo de um buraco nem em cima de um degrau.
   - Árvore ou obra de alguém em volta conta como nível do piso.
   - Embaixo de areia vai arenito, porque areia solta cairia.

**Regras que continuam valendo:**
- Só blocos naturais são trocados; obra de jogador e árvores ficam.
- Só em chunks carregados.
- O plano do terreno é refeito a partir do mundo a cada passada e só lista o que falta. Por isso não precisa ir para o save e continua de onde parou depois de reiniciar.

**Testes no jogo:** lote com um barranco de 2 blocos em 3 das 5 colunas. O piso fica na altura do barranco, o lado baixo é enchido (nenhum vão embaixo do piso), não sobra terra dentro da casa, e depois disso o plano fica vazio.

**Ainda não testado:**
- **Terreno real no servidor com o pack completo.** O teste usa uma área pequena e plana com um barranco feito à mão.
- **Lote sobre caverna funda.** Não dá para montar esse caso no modelo de teste, que tem só 5 blocos de altura.

**Limitação:** a terra para encher e o que é cavado ainda não passam pelo estoque da vila. A terra cavada não vira recurso e a terra usada não é cobrada.

## Madeira da região, construtores no canteiro e aldeia pequena (2026-12-13)

- **Madeira da região:** a aldeia usa a madeira que mais tem por perto (tronco que ela coleta e que existe no
  levantamento). As tábuas, portas, escadas e cercas de carvalho da planta viram as da madeira da região
  (`WoodPalettes`). Se a madeira da região não tiver alguma peça, aquela peça continua de carvalho.
- **Construtores no canteiro:** com um jogador a até 48 blocos da obra, só sobe bloco se houver construtor a
  até 9,5 blocos dele; cada construtor põe um bloco por vez, olha para o bloco, mexe o braço e o som toca.
  Sem jogador perto, a obra continua nos números e os blocos aparecem quando alguém chega.
- **Aldeia pequena (menos de 12 moradores, até o nível Aldeia):** o foco é crescer. Quem tem ofício que não é
  de armas (cozinheiro, criador, agricultor...) trabalha metade do tempo no ofício e metade ajudando na obra ou
  na coleta, enquanto houver comida para pelo menos metade da reserva. Na troca de ofícios por fome, ficam sempre
  pelo menos 2 coletores e 1 construtor.
- **Casa do pescador:** a estrutura do jogo não tem cama; o mod acrescenta uma no canto ao lado do baú
  (`extra_blocks` no JSON da construção).
- **Construções do Moog's Voyager Structures (LGPL-3.0) e do Create Structures Arise (MIT):** aprovadas pelo
  dono. O mod só aponta para a estrutura do mod instalado (`mvs:1_21_0/...`, `create_structures_arise:...`);
  nenhum arquivo é copiado nem distribuído. Sem o mod, a construção é ignorada no carregamento. Usadas: casa,
  casa de deepslate, celeiro (estábulo), banca vermelha (mercado), poço de carvalho, torre de diorito (vigia),
  torre do cartógrafo (biblioteca). O planejador pede poço com 6 moradores e mercado com 12, e prefere a
  planta que a aldeia tem menos vezes, para não repetir a mesma casa em fila.

**Regra de estilo (dono do pack, 2026-12-13): nada de casa moderna; tudo medieval.** As 3 casas do Create
Structures Arise (com máquinas do Create dentro) foram retiradas por isso. Toda construção nova precisa ser
medieval ou medieval-fantástica.
