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
- Usar `/lwe diag idle` (já existe) para contar quem ficou parado.

## Prioridade

Este alinhamento vem **antes** de funções novas. Não adianta ter guerra, dragão e nave se o jogador olha a vila
e ela parece falsa. Ordem: A1, A2, A3, A4, A5, A7, A8, depois o resto.
