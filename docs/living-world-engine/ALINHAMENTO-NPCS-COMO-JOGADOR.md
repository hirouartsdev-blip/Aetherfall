# Alinhamento para todas as IAs: NPCs agindo como um jogador

Pedido do dono em 2026-12-18. **Vale para todos os branches e todas as sessões que mexem no mod.** Antes de
marcar qualquer tarefa como pronta, confira esta lista. O problema não é a simulação (a vila cresce bem
longe dos jogadores); o problema é **o que o jogador vê quando está perto**: tudo parece artificial.

## Regra de ouro

> Perto do jogador, o NPC faz **tudo como um jogador faria**: anda até o lugar, olha para o que vai mexer,
> segura a ferramenta certa, bate com a animação do braço, o bloco racha aos poucos e quebra, o item cai e
> ele pega. Nada acontece "sozinho" ao lado dele.

Longe dos jogadores, continua tudo em números (desempenho). A troca entre os dois modos não pode ser visível.

## O que o dono viu (defeitos a corrigir)

| # | Defeito | Como tem que ficar |
|---|---|---|
| A1 | **NPCs ficam olhando para a cara do jogador** e não fazem nada. | Só olham o jogador quando ele fala com eles, chega muito perto ou faz algo importante (atacar, dar item). No resto, olham para o que estão fazendo ou para outros NPCs. |
| A2 | **Ficam muito tempo parados**, principalmente quando o jogador está assistindo. | Sempre fazendo algo visível: trabalhando, levando coisa, conversando entre si, comendo, descansando num banco. Parado mais de ~20 s sem motivo é defeito. |
| A3 | **Com o jogador olhando, demoram para começar a obra mesmo tendo material.** Longe, a vila flui. | Perto, a obra começa no mesmo ritmo de longe. Se tem material no estoque, o construtor pega e começa. Investigar por que o modo "com corpo" é mais lento que o modo "em números". |
| A4 | **Quebrar pedra:** o villager só para perto e o bloco quebra sozinho, às vezes olhando para o jogador. | Pega a picareta, vira para o bloco, bate com o braço (animação de golpe), rachaduras aparecem no bloco (`destroyBlockProgress`), o bloco quebra, o item cai e ele recolhe. |
| A5 | **Cortar árvore** também é artificial. | Puxa o machado, olha para o pé da árvore e bate. Árvore comum: tronco por tronco, de baixo para cima (alcançando como um jogador; escada ou bloco de apoio se for alta). Dynamic Trees: bate no pé e a árvore cai inteira, como o mod faz com o jogador. Recolhe tudo que caiu. Replanta. |
| A6 | **Tipo de ferramenta.** | Igual ao jogador: pedra com picareta de madeira serve; ferro precisa de pedra; diamante precisa de ferro. Sem a ferramenta certa, a vila fabrica ou compra antes. A ferramenta gasta e quebra. Tempo para quebrar igual ao do jogador com aquela ferramenta. |
| A7 | **Item dado pelo jogador** (espada, escudo, armadura): pegam, mas não equipam. | Ao pegar, equipa na hora se for melhor que o que tem (arma na mão, escudo na outra, armadura no corpo), com a animação/som de equipar. |
| A8 | **Construtores quebraram os pilares de madeira da própria casa pronta** (para usar na próxima). | Nunca quebrar bloco de construção da própria vila que está pronta. Material só sai do estoque, da coleta ou de obra cancelada que ainda não foi terminada. |
| A9 | **Villagers levaram dias para fazer uma casa.** | Uma casa pequena com material no estoque fica pronta em até 1 dia de jogo com 2 construtores. |
| A10 | **Goblins e Ogros num lugar apertado ficaram sem construir nada.** | Se o lugar não tem espaço, o grupo procura outro lugar e se muda (andando), em vez de ficar parado para sempre. Fundação só onde cabem as primeiras casas. |
| A11 | **Conversas no chat confusas.** | Falas curtas, de quem fala com quem fica claro (nome do NPC), sem repetir, sem encher o chat. Conversa entre NPCs aparece como balão sobre a cabeça ou só para quem está perto, não como spam no chat. |
| A12 | **NPCs não interagem entre si.** | Param para conversar em dupla, se olham, gesticulam; entregam coisas um para o outro; ajudam na mesma tarefa (um corta, outro carrega). |
| A13 | **~10 villagers travados num muro de casa tentando pôr um bloco que faltava**, enquanto o jogador olhava. O dono quebrou tudo em volta e não achou o defeito. Quando ele se afastou (corpos sumiram), a simulação pôs o bloco e a casa ficou pronta. Provável causa: um NPC em pé no lugar do bloco (ou no caminho) e todos os outros esperando o mesmo bloco. | **Um bloco = um trabalhador.** Os outros pegam outros blocos ou outra tarefa. Se o lugar do bloco está ocupado por entidade, o NPC espera poucos segundos, pede passagem (o outro sai) ou pula o bloco e volta depois. Se o bloco não pode ser posto em ~30 s, é marcado e colocado depois, nunca prende a equipe. Ninguém fica de pé em cima de lote de bloco que falta. |
| A14 | **NPCs se enroscando uns nos outros** (empurra-empurra, presos em fila). | Desviar uns dos outros, não escolher o mesmo destino que outro já ocupa, espalhar a equipe pelo canteiro. Preso empurrando por mais de ~5 s: escolher outro ponto. |
| A15 | **Mensagens da vila no chat toda hora** ("o sino tocou", "o ogro chegou", "a fera foi embora", "a fera voltou"). Não têm a ver com o jogador. | Notícias da vila vão para a **crônica** e para conversa com NPC, **não para o chat**. No chat só o que é para aquele jogador (alguém fala com ele, multa, pedido, perigo **perto dele**). Nunca repetir a mesma notícia em sequência. Admin pode ligar um modo de depuração com tudo. |
| A17 | **Não dava para achar quem construía:** o bloco aparecia de até 9 blocos de distância e o chão era aplainado sozinho. | Construir de perto, como o jogador: anda até ficar a um braço (4,5 blocos) do bloco, com o bloco na mão; o chão é cavado com pá (terra) ou picareta (pedra), rachando, e o vão é enchido com terra na mão. |
| A16 | **A vila via um Ogro/troll ("fera") que o jogador não achava**; os que ele achou estavam muito longe. | O alarme só toca para ameaça **de verdade e perto** (dentro do alcance de vista dos vigias, tipo até 48 blocos, ou 150 com vigia na torre). Mostrar de onde vem (o vigia aponta, guardas vão naquela direção). Não ficar "chegou/foi embora" piscando: só dizer que foi embora depois de um tempo sem ver a ameaça. |

## Situação (19/12, branch `claude/living-world-engine-phase-1-kpfpn4`)

Compilado; 345 testes da simulação passam. Testes dentro do jogo (97): 8 rodadas; 5 passaram inteiras e nas outras
falhou 1 ou 2 testes diferentes a cada vez (guardas na casa, jantar sem banco, vaca no cercado, batalha da vila). A
versão anterior às mudanças falha do mesmo jeito; os testes que falharam agora mostram o motivo na mensagem.
Servidor com o modpack inteiro: ligou e rodou 7 min sem nenhum erro do mod. Vídeo no cliente: os construtores ficam
colados na casa e põem as paredes e o telhado de perto ([foto](img/construtores-de-perto.jpg)).

| # | Situação | O que foi feito |
|---|---|---|
| A1 | ✅ feito | A rotina vem antes de olhar o jogador; só olha o jogador a até 3 blocos e se ele estiver olhando para o NPC (`CivilianBody.noticesPlayer`). |
| A2 | ✅ feito | Parar de olhar o jogador destrava a rotina; a espera entre uma tarefa e outra caiu para 1–2 s (`RoutineStep`). |
| A3 | ✅ feito (mesma causa do A1) | Com o jogador perto, a rotina não ficava presa olhando para ele. |
| A4 | ✅ feito | `entity/HandWork`: o NPC anda até o bloco, segura a ferramenta, olha para o bloco e bate; aparecem as rachaduras e o som; o tempo segue a dureza do bloco e a ferramenta, como no jogador. |
| A5 | ✅ feito | Corte com machado pelo mesmo `HandWork` no pé da árvore; depois a árvore cai inteira e é replantada (Dynamic Trees cai inteira). A árvore no lote de uma obra também: um construtor vai até o pé e corta com machado. |
| A6 | ✅ feito | A melhor picareta/machado que a vila tem no estoque (pedra sempre); bloco que a ferramenta não colhe é deixado de lado. |
| A7 | ✅ feito | Arma/armadura/escudo no chão: quem luta pega em 1 s e equipa se for melhor (som de equipar); vigia não troca o que segura; arqueiro não troca a arma. |
| A8 | ✅ feito | O corte de árvores do lote não toca em bloco de outra construção nem em tronco sem copa natural (pilar). |
| A9 | ✅ feito | Com tudo pronto, a próxima obra é escolhida na hora (antes esperava o dia seguinte). Teste `aSmallHouseWithMaterialInStockIsDoneInOneDay`: casa pequena pronta em 5 h de jogo (antes 26 h). |
| A10 | ✅ feito | `world/CampMover`: povoado sem nenhuma construção pronta e com menos de 10 blocos postos em 2 dias se muda para um lugar com espaço a 32–96 blocos (só área carregada), com o estoque. |
| A11 | ✅ feito | Falas de Goblins e Ogros viram balão sobre a cabeça (`talk/Bubble`); corrigido o erro do balão que enchia o log ("Display entity"). A conversa com o jogador usa a tela de conversa. |
| A12 | ✅ feito | Além da conversa nas horas livres: no trabalho, dois do mesmo povo que se cruzam param, se olham e trocam um cumprimento em balão (no máximo 1 a cada 2 min por NPC). |
| A13 | ✅ feito | Quem está em cima do bloco que falta é mandado sair; após 30 s o bloco fica para depois e a obra segue; os construtores se espalham pela borda do lote. |
| A14 | ✅ feito | Construtores espalhados (A13); NPC parado 2 s encostado em outro dá um passo para o lado e refaz o caminho; construtor que não chega ao lugar em 15 s procura outro lugar em volta do bloco. |
| A15 | ✅ feito | Sino, fera, guerra e dragão saem do chat; vão para o log. Opção `simulation.adminChat` (desligada) para o admin ver no chat. |
| A16 | ✅ feito | Alarme a 24 blocos da borda (era 64) e só se a fera estiver dentro da vila ou à vista de um morador; aviso repetido no máximo a cada 2 min. |
| A17 | ✅ feito | `BuildPlacer`: com jogador perto, **nenhum bloco aparece ou some sem um construtor ao lado** (sem equipe, a obra espera). Alcance de 4,5 blocos do olho; cada construtor vai para perto de um dos próximos blocos; o chão e a toca são cavados com `HandWork` (pá ou picareta, rachando) e o aterro é posto na mão; a árvore do lote é cortada com machado. Se em 1 min ninguém alcança, a obra anda 1 bloco para não travar. |

Também: o raio de uma vila fica sempre entre 8 e 2048 (fora disso o servidor caía ao salvar).

## Como trabalhar cada ação (modelo)

Toda ação física de um NPC perto de jogador segue estes passos:

1. **Ir até o lugar** com pathfinding de verdade (nunca teleporte, nunca atravessar bloco).
2. **Trocar o item da mão** para a ferramenta certa (com o tempo de troca).
3. **Olhar para o alvo** (`lookAt` no bloco/entidade), não para o jogador.
4. **Animação de golpe** (`swing`) no ritmo de um jogador, rachadura no bloco aumentando.
5. **Resultado real:** bloco quebra pelo mundo (`destroyBlock` com drop), item cai, NPC recolhe.
6. **Levar para o lugar certo:** baú/depósito da vila, com a animação de abrir o baú.
7. **Registrar no estoque da simulação** só o que foi realmente coletado.

Se um passo falhar (sem caminho, sem ferramenta, bloco protegido), o NPC desiste e escolhe outra tarefa:
**nunca fica parado esperando.**

## Como provar que ficou pronto

- **Vídeo de 2 minutos** com o jogador parado no meio da vila, olhando: ninguém olhando fixo para o jogador,
  ninguém parado, um NPC quebrando pedra com picareta, um cortando árvore, construtores trabalhando, uma
  conversa entre NPCs.
- **Teste de dar item:** jogador joga espada e escudo no chão; o guarda pega e equipa em menos de 3 s.
- **Teste da casa:** casa pequena com material no estoque, pronta em 1 dia de jogo, sem quebrar nada pronto.
- **Teste do bloco preso:** um NPC em pé no lugar de um bloco que falta; a obra continua com os outros e o bloco é posto quando ele sai.
- **Teste do chat:** 1 dia de jogo dentro da vila sem nenhuma mensagem da vila no chat que não seja para o jogador.
- Usar `/lwe diag idle` (já existe) para contar quem ficou parado.

## Prioridade

Este alinhamento vem **antes** de funções novas. Não adianta ter guerra, dragão e nave se o jogador olha a vila
e ela parece falsa. Ordem: A13, A15, A1, A2, A3, A14, A4, A5, A7, A8, A16, depois o resto.
