# 10 — Economia de comida (Fase 3, E6f)

Pedido (2026-12-12): NPCs sentem fome bem mais devagar que o jogador e se sustentam sozinhos —
plantam, colhem, capturam e criam animais, abatem parte do rebanho, cozinham e guardam comida.

## O que foi feito

| Parte | Como funciona |
|---|---|
| Fome lenta | Um NPC leva **108 horas de jogo (4,5 dias)** para ficar com fome e come ~meio pão por dia. Sem comida, morre em 4 dias. Configurável em `livingworld-server.toml` (`life.hoursUntilHungry`, `life.daysToStarve`). |
| Livro-caixa | Todo item que entra ou sai do estoque da aldeia tem motivo (colhido, plantado, ração, cozinhado, consumido...). `/lwe settlement info` mostra se a conta fecha. |
| Lavouras | A aldeia abre até 3 canteiros por morador, semeia com as sementes guardadas, colhe quando amadurece (48 h) e guarda parte da colheita como semente. Escolhe a planta que dá mais comida. |
| Cercados | Constroem cercado (até 10 animais por espécie), capturam animais enquanto não têm um casal, alimentam com trigo/sementes/cenoura para procriar, sempre mantêm um plantel de 4 e abatem o resto quando falta comida ou o cercado lota. Galinhas botam ovos e ovelhas dão lã. |
| Cozinha | Usam as receitas reais do jogo: bancada (pão), fogueira (carnes), defumador e fornalha. Com o Farmer's Delight instalado, as receitas da panela dele também entram — só quando a aldeia tiver uma panela. |
| Troca de ofício | Uma vez por dia: se a reserva está abaixo de 20 dias, coletores, carregadores e comerciantes viram agricultores (30%), criadores (10%) e cozinheiros (10%). Com mais de 40 dias guardados, quem sobra volta a coletar; a lavoura para de semear até a reserva baixar. |
| Kit de fundação | Quem funda uma aldeia traz 16 sementes de cada planta conhecida e 10 dias de pão. |

Dados: `data/livingworld/livingworld/crops/*.json` (trigo, cenoura, batata, beterraba; tomate,
repolho e cebola do Farmer's Delight) e `animals/*.json` (vaca, porco, ovelha, galinha).
Profissões novas: `farmer` (lavoura), `herder` (criador), `cook` (cozinheiro).

## Integração com o Farmer's Delight (opcional)

- **Benefício:** tomate, repolho e cebola nas lavouras; as receitas da panela (molhos, sopas, pratos) entram sozinhas.
- **Como:** nenhuma classe do Farmer's Delight é usada. Os itens são lidos pelo id e as receitas pela
  interface comum de receitas do Minecraft. Sem o mod, essas plantas são ignoradas com aviso no log.
- **Limitações:** a tigela que a panela exige não é cobrada da aldeia; arroz ficou de fora (precisa de água alagada).
  A panela só é usada quando a aldeia a tem; até a Fase 4 isso é dado por `/lwe settlement station farmersdelight:cooking_pot`.

## Testes

- Simulação (63 testes): acampamento de 20 Goblins que começa só com coletores se sustenta 60 dias sem
  ninguém morrer, a reserva estabiliza em ~40–45 dias, o rebanho nunca perde o último casal e o livro-caixa fecha.
- Dentro do Minecraft (10 GameTests): o livro de comida carrega trigo, vacas, pão = 3 trigos, carne na fogueira, e deixa o bolo de fora.

## Limitações honestas

1. **Tudo isso é abstrato por enquanto.** Os NPCs ainda não aram a terra nem levam vacas para um cercado real; a lavoura e o rebanho são números salvos. A versão física (blocos de plantação, cercados e animais de verdade, conferidos quando o chunk carrega) depende das construções da Fase 4.
2. ~~A captura de animais não olhava o ambiente~~ — corrigido na E6b: só capturam animais que o levantamento da região viu.
3. NPCs com corpo (perto do jogador) contam como trabalhando na lavoura abstrata, para a aldeia não passar fome só porque alguém está por perto.

## Coleta e levantamento da região (E6b)

- **Levantamento:** uma vez por dia de jogo, para cada assentamento com o centro carregado, o servidor olha os chunks **já carregados** num raio do assentamento (até 49), amostra 16 colunas por chunk do topo do terreno até 12 blocos abaixo e conta árvores de cada tipo, areia, cascalho, argila, terra, arbustos de frutas e macieiras. Também conta os animais soltos na área. Nunca carrega chunk. Fica salvo no assentamento e aparece em `/lwe settlement info`.
- **Coleta:** cada hora de coletor vai para o recurso que mais falta, entre os que a região tem. Madeira (32 de cada tipo encontrado), pedra (64) e carvão (16) ficam guardados sempre; o resto só é coletado quando uma obra pedir. Frutas silvestres são procuradas quando a comida está baixa. Com pouco do recurso na região, o rendimento cai.
- **Subsolo:** pedra, carvão, cobre e ferro existem em qualquer lugar do Overworld (mineração), em ritmos baixos para os minérios.
- **Espaço:** a coleta nunca ocupa as 4 últimas pilhas do estoque, que ficam para colheita, abate e cozinha.
- **Limitação:** a coleta longe dos jogadores é abstrata e não derruba as árvores de verdade. A coleta física, perto dos jogadores, é a etapa E6c.
- Dados: `data/livingworld/livingworld/gatherables/*.json`.
- Testes: floresta junta madeira até a meta e para; deserto não junta madeira nem captura vacas; GameTest com árvores e uma vaca reais confere o levantamento.

## Dynamic Trees, alcance da madeira e reposição (pedido do dono do pack)

Pedido: "Meu modpack usa as árvores do Dynamic Trees, então tem que ter essa compatibilidade. E eles
também poder replantar essas árvores, senão eles vão desmatar meu mapa inteiro" e "coloca para eles
ir buscar madeira mais longe, porque as árvores do Dynamic Trees demoram muito para crescer".

**Reconhecimento das árvores.** Sem usar nenhuma classe do Dynamic Trees (só dados que ele publica):
cada galho `<mod>:<família>_branch` é ligado ao tronco comum da família, lido do campo
`primitive_log` em `trees/<mod>/families/<família>.json` dentro do jar do mod. Vale para o DT e os
addons (dtbop, dtquark, dtterralith, dtru, dtnatures_spirit). Troncos de outros mods sem coletável
próprio ganham um automaticamente. Sem o Dynamic Trees, nada muda (`compat/DynamicTreesCompat`).

**Alcance.** A madeira é procurada até `wood.reach` blocos do centro (padrão 128). Dentro do
assentamento o levantamento amostra 16 colunas por chunk; fora, 4 colunas por chunk (até 440 chunks),
só para recursos com alcance. O que está fora rende metade (`Survey.FAR_YIELD`), por causa da
caminhada. Continua valendo: só chunks já carregados, nunca força carregamento.

**Reposição (cota diária).** Cada recurso com `regrowth_per_day` só pode ter tirada por dia essa
fração do que a região tem (perto + longe). Padrão: 5% com árvores vanilla, 3% com o Dynamic Trees
(crescem mais devagar). A conta do dia é salva com o assentamento: reiniciar o servidor não libera
cota nova. Ajustável em `livingworld-server.toml`, seção `[wood]`. `/lwe settlement info` mostra
"tirado da região hoje".

**Teste no servidor com o pack completo (225 mods, mundo de teste separado, 2026-12-12).**
O log mostrou "Dynamic Trees — 81 tipos de galho ligados a 81 troncos" e 104 coletáveis (31 do mod
+ 73 troncos de outros mods). Aldeia criada numa floresta em (-720, -656), com a área mantida
carregada por `/forceload` só no mundo de teste. Resultado do levantamento (108 chunks):
perto — carvalho 320, selva 288, abeto (Nature's Spirit) 352; longe — selva 1536, coqueiro 320,
abeto 448, pinheiro (Regions Unexplored) 384, carvalho 64. Cota do dia: selva 55, carvalho 12, abeto 24.
Como o Dynamic Trees substitui as árvores do mundo, esses números vêm dos galhos dele.

**Ainda não feito (próximo passo, E6c).** A coleta abstrata não derruba árvores. O corte físico,
perto de jogadores, terá replantio obrigatório da mesma espécie (semente do DT / muda vanilla), só
de árvores naturais e nunca mais que 30% das árvores da área de uma vez.
