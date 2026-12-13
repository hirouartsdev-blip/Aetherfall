# 12 — Corte de árvores no mundo com replantio obrigatório (E6c)

Pedido do dono do pack: as aldeias precisam usar as árvores do Dynamic Trees e **replantar** o que cortam,
"senão eles vão desmatar meu mapa inteiro".

## Como funciona

1. A coleta de madeira continua sendo calculada na simulação (doc 10): cada tronco que entra no estoque
   vira uma **dívida de corte** da aldeia (no máximo 256 troncos guardados).
2. Quando a área está carregada (algum jogador por perto, ou área forçada pelo administrador), a aldeia
   paga essa dívida derrubando árvores **naturais** de verdade:
   - com um coletor da aldeia presente como entidade, ele anda até a árvore, olha para ela, faz a animação
     de golpe por 3 segundos e só então ela cai;
   - sem coletor presente, a árvore só cai se nenhum jogador estiver a menos de 32 blocos (ninguém vê
     árvore sumir do nada).
3. **Na mesma hora a muda da mesma espécie é plantada no lugar** (Dynamic Trees: a muda da espécie;
   vanilla: a muda do tronco, quatro mudas para tronco 2×2). O solo de raiz do Dynamic Trees volta a ser
   o solo comum.
4. Enquanto as mudas plantadas pela aldeia passam de 30% das árvores adultas que ela conhece, **ninguém
   corta**: a aldeia espera crescerem.

## O que nunca é cortado

- Árvore com qualquer bloco construído a até 5 blocos da base (quintal, jardim, a própria aldeia).
- Árvore com folha posta por jogador (folha "persistente").
- Árvore sem muda conhecida (não teria como replantar).
- Árvore com parte num chunk descarregado. O mod nunca carrega chunks.

## Busca das árvores

A área de coleta (até 128 blocos, doc 10) é vasculhada **aos poucos**: 3 chunks por passada, todas as
256 colunas de cada um, guardando até 512 bases de tronco por aldeia. Cada árvore é conferida de novo na
hora do corte. A primeira versão amostrava só 16 colunas por chunk e, no pack, achava 1 árvore numa
floresta inteira (os troncos do Dynamic Trees têm um bloco de largura); a varredura completa corrigiu isso.

## Testes

- Dentro do Minecraft (16 testes, todos passaram), dois deles do corte:
  - árvore natural é derrubada, a muda é plantada e nenhum item cai no chão;
  - árvore com folhas de jogador é recusada; árvore com cerca a 3 blocos é protegida.
- No servidor com o pack completo (mundo de teste separado, floresta de Dynamic Trees em -720, -656,
  área mantida carregada só neste mundo de teste, sem jogadores):
  - 8 coletores na aldeia "Bosque"; a coleta do dia somou 36 troncos de selva e 11 de carvalho;
  - a aldeia derrubou as árvores devidas e ficou com 4 mudas crescendo; dívida zerada;
  - conferido bloco a bloco na árvore de selva em (-712, 64, -674): muda de selva do Dynamic Trees na base,
    grama comum no lugar do solo de raiz, tronco removido.

## Limitações

- **Não cai item**: a madeira já entrou no estoque pela coleta. Quem quiser pegar madeira de uma árvore
  "cortada pela aldeia" não encontra nada no chão.
- Árvores do Dynamic Trees dão menos troncos do que blocos de galho (galhos finos valem fração de tronco);
  o mod abate um tronco da dívida por bloco de galho, então **corta menos árvores** do que o necessário.
  É o lado seguro para não desmatar.
- Coletores como entidade só existem perto dos jogadores. Longe deles o corte é feito sem ninguém andando
  até a árvore, e só em área carregada.
- Mudas plantadas em área sem jogador por perto não crescem (é assim no Minecraft: sem jogador, não há
  crescimento). Enquanto isso, a regra dos 30% segura novos cortes ali.
- A imagem do teste no pack não mostrou o corte com clareza (encosta de mata densa); a confirmação foi feita
  bloco a bloco por comando.
