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
