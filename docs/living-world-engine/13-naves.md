# 13 — Naves com tripulação NPC (N1–N3)

Módulo opcional: só liga quando Create, Create Aeronautics, Simulated e Sable estão instalados.
Sem eles o resto do mod funciona igual.

## O que existe

- **Montagem (N1):** `/lwe ship spawn <modelo> [rotação]` coloca um dos modelos aprovados
  (Creat Aeronautics Structures, MIT, Pael1as) e transforma todos os blocos dele numa nave do Sable.
  O assento vermelho do `airship` é retirado na montagem, a pedido do dono do pack (o capitão pilota de pé).
  O arquivo do modelo continua sem alteração.
- **Tripulação (N2):** `/lwe ship <id> crew <espécie> <facção> <n>`. O primeiro vivo da lista é o capitão:
  fica de pé no posto em frente ao timão. Os outros ficam no convés.
  - O capitão gira o timão (`SteeringWheelBlockEntity`), mexe na alavanca de aceleração (altitude, pelo
    queimador) e liga/desliga a hélice pela alavanca do câmbio. Nada de força inventada: a nave anda pela física do Sable.
  - Se o capitão sai do posto, o timão é solto e a nave fica sem comando.
  - Se o capitão morre, o próximo vivo da lista vai até o timão e assume.
  - Toda a tripulação fica "fixada": não some quando não há jogador perto, enquanto a nave estiver em área carregada.
  - O capitão olha o chão embaixo e até 32 blocos à frente (só em chunks já carregados) e mantém o timão
    pelo menos 15 blocos acima do topo do terreno, árvores incluídas. Se a nave fica parada por 10 s com a hélice
    ligada, ele pede mais 8 blocos de altura (até 40).
  - Carvão: `/lwe ship <id> coal <n>` (provisório; depois vem do estoque da facção).
- **Canhões:** o `airship` recebe dois canhões próprios do mod, um em cada lateral (`ship_layouts/airship.json`).
  - Cada canhão tem um artilheiro. Sem inimigo, os artilheiros saem do canhão, andam pelo convés e ajudam no reparo;
    com alarme, voltam ao canhão e atiram (arco baixo com gravidade, mira adiantada pela velocidade do alvo).
  - Recarga 4 s, alcance 64, dano 10. A explosão não quebra blocos do mundo (`cannonBreaksBlocks = false`).
  - Bala que acerta uma nave que não é a de quem atirou quebra **no máximo 1 bloco** dela, sem soltar item
    (`cannonDamagesShips`). Construções e terreno nunca são quebrados por isso.
  - Munição: `/lwe ship <id> ammo <n>` (provisório; depois vem do estoque da facção).
- **Vigia:** um Goblin com luneta na proa varre o horizonte e enxerga até 160 blocos (`lookoutRange`, até 256),
  só onde há linha de visão. Ao avistar um inimigo, toca o sino e dá o alarme (30 s, renovado enquanto ele vê o alvo).
  Só existem inimigos em área carregada, então o alcance real é limitado pela distância de simulação do servidor.
- **Ataque:** com alarme, o capitão leva a nave até o inimigo; a ~40 blocos passa a rodeá-lo com a lateral virada
  para ele, mantendo ~20 blocos acima. Não persegue mais de 192 blocos (`engageLeash`) do ponto onde estava. Quando
  o alarme acaba, volta para o destino anterior ou para onde estava parado (`engage = false` desliga o ataque).
- **Reparo:** a nave guarda o projeto dela na montagem. Um tripulante sem tarefa acha o bloco que falta, sobe até
  ele (inclusive no balão) e leva 5 s (`repairSeconds`) para recolocá-lo, gastando 1 de material
  (`/lwe ship <id> materials <n>`, provisório). Prioridade: controles, motor, queimador, canhões e hélice; depois
  o balão; depois o resto. As velas da hélice ficam fora do projeto (quando giram, o Create as tira do plot).
- **Queda (N3, código pronto, teste pendente):** se ninguém vivo sobra a bordo, timão solto, aceleração 0 e
  hélice desligada. Ao bater no chão, parte dos blocos é destruída (controles, motor, queimador e hélices sempre;
  o resto com chance que cresce com a velocidade do impacto) sem soltar itens. Explosão só visual.

## Medições no servidor com o pack (225 mods)

| Ação | Resultado |
|---|---|
| Aceleração 15 | sobe até ~254 e estabiliza |
| Aceleração 9–10 | paira em ~124–130 |
| Aceleração 0 | cai rápido |
| Hélice ligada (só física) | 0,7–1,4 m/s |
| Hélice com assistência (padrão 0,1/0,15) | 5–5,9 m/s em combate |
| Timão ±45 | ~0,4°/s, raio de curva ~100 blocos |
| Reinício do servidor | nave e tripulação voltam; o capitão retoma o destino |

## Limitações conhecidas

- Sem a hélice assistida as naves são lentas (arrasto do Sable/Aeronautics); a assistência dá o empurrão que falta.
- Nave que sai da área carregada fica guardada pelo Sable e volta quando a área carrega. Longe dos jogadores ela não voa.
- Encalhe num penhasco foi visto no teste (nave 2 em `towering_cliffs`); a regra de altura acima foi a correção.
- Corrente quebrada não inclina a nave (a corrente não tem física no Aeronautics).
- Goblins (Presa-de-Musgo) e comerciantes não são inimigos por padrão: não brigam entre si.

## Combate aéreo — versão de lançamento (dez/2026)

Tudo abaixo foi testado no servidor de teste (batalha 3×3, duelo de magos, timão destruído, reinício).

### Altura
- Viagem a ~45 blocos acima do terreno; combate nunca abaixo de 35 acima do chão. Quem cai de lá morre.
- Nave recém-montada nasce com o queimador no máximo (o balão começa a esquentar na hora); ainda perde uns 50 blocos
  até o ar quente encher o balão, então gere a nave bem alto.
- Sem ninguém no timão (capitão morto ou longe), a nave **não cai**: o balão segura a altura e o tripulante mais
  perto do timão assume.

### Manobras (`ShipTactics`)
- Compara a força dos dois lados (tripulação, canhões, munição, integridade; naves aliadas a até 150 blocos somam).
- APPROACH → BROADSIDE (rodeia de costado a ~50 blocos, 34 com mago a bordo, mudando de distância e altura),
  PURSUE (quem foge é perseguido; nave com canhão de proa vai reta atirando pela frente),
  RETREAT/EVADE (foge; nave com canhão de popa atira para trás). Desvios aleatórios a cada 4–9 s.
- Sem munição: recua. Nave escoltada (comércio) desvia enquanto a escolta luta.
- Canhão de proa: `airship_pillager` e `airship_goblin`. Canhão de popa: `airship_villager` (comércio armado).

### Canhões
- Alcance 110 (`cannonRange`). Miram em partes da nave inimiga, sorteadas: balão 30%, correntes 25%,
  motor/queimador/hélice 17%, casco o resto. Espalhamento cresce com a distância.
- Contra pessoas só a até 35 blocos ou se estiverem em outra nave (ninguém gasta bala em quem caiu no mato).
- Bala quebra o bloco atingido e até 3 vizinhos (30% cada).

### Tripulação em combate
- Longe do inimigo ou acabou de levar tiro: corre para um abrigo agachado do lado oposto; perto: besta na amurada.
- Artilheiros vão para os canhões virados para o inimigo (reavaliado a cada 10 s).
- Peça de comando arrancada (timão, aceleração, motor, queimador, alavanca ou **link de redstone** do queimador):
  alguém conserta na hora, mesmo em combate; se ninguém sobra, o próprio capitão conserta. Com o timão destruído a
  nave não vira.
- **Mago a bordo** (`/lwe ship <id> mage`; evocador em nave illager): nunca vai para canhão ou vigia; fica na
  amurada virada para o inimigo e lança a até 56 blocos. Sem Iron's Spells, arremessa poções (lentidão, veneno,
  dano) com arco longo calculado. Com Iron's Spells, usa as magias dele.

### Frotas
- `/lwe ship <id> escort <líder>`: segue a líder e defende quando ela é atacada. Nada prende uma nave na outra: o
  capitão da escolta pilota (timão e hélice) mirando um ponto à frente do lugar dela na formação (34 blocos ao
  lado, 17 atrás); ficou para trás, acelera e vira para voltar; passou à frente, alivia.
- Nenhuma nave encosta em outra: a menos de 32 blocos (centro a centro, mesma faixa de altura) o capitão vira para
  longe e a de número menor sobe. A líder não desvia das próprias escoltas (quem abre espaço é a escolta).
- Exemplo de comboio: nave de comércio + 2 escoltas com mago contra 3 naves pillager.

### Missões do diretor
- `/lwe ship <id> auto on`: a cada 30 s, sem missão, a nave escolhe sozinha: RAID (ataca o povoado inimigo mais
  perto, se tem canhão e munição; chance = militarismo da facção) ou CARGO (leva carga a um povoado amigo, se tem corda).

### Persistência
- Corda, quem está em terra e quem está na manivela ficam salvos no mundo; a nave volta amarrada após reiniciar.
- Quem caiu da nave fica em terra e volta pela corda quando a nave ancora (anda até a corda se estiver a até 160 blocos).
- Tripulante que escorrega ao aparecer (física assentando) volta para o convés em vez de contar como queda.

### Comandos novos
| Comando | Para que |
|---|---|
| `/lwe ship <id> mage` | embarca um mago (ou evocador) |
| `/lwe ship <id> escort <líder>` | escolta |
| `/lwe ship <id> auto on\|off` | diretor de missões |
| `/lwe ship thrust <ganho> <máximo>` | ajusta a hélice assistida (padrão 0,1 e 0,15; volta ao padrão ao reiniciar) |

## Naves das vilas e simulação no papel (dez/2026)

**Estaleiro.** A cada 5 minutos, cada vila de facção pensa em construir uma nave
(`PaperShips.yard`). Precisa de:

- tamanho: Aldeia ou Vila → 1 nave, Cidade → 2, Capital → 3;
- estoque: 96 tábuas (ou 24 troncos) e 6 carvões;
- gente: pelo menos 8 moradores. Saem até 4 tripulantes (nunca o líder; um mago, se houver) e ficam 5 em casa.

Modelo por facção: Guilda Mercante → `airship_villager`, Legião Pillager → `airship_pillager`,
Clã Mossfang → `airship_goblin`. Carvão, balas e material de reparo saem do estoque da vila. A nave nasce
"no papel" sobre a vila, com `auto` ligado, e o diretor escolhe as missões dela como de qualquer outra.

**No papel (qualidade baixa, como o LOD do Distant Horizons).** Nave automática sem jogador a menos de
128 blocos, sem combate, corda recolhida e sem contrato sai do Sable e vira só um registro: posição,
rumo, tripulação, carvão, balas, reparo e a lista de blocos quebrados. Uma vez por segundo, o registro:

- voa em linha reta a 5 blocos/s, gastando carvão; sem carvão, fica parado;
- cumpre a missão de forma resumida:
  - ataque: saqueia o estoque e às vezes mata um morador;
  - carga: leva itens de uma vila para a outra;
  - transporte: deixa os passageiros;
- troca tiros por sorteio com outro registro inimigo a menos de 64 blocos. Estrago demais derruba a nave;
- reabastece instantaneamente numa vila amiga e descansa meio dia entre missões.

Com um jogador a menos de 96 blocos, a nave é montada de novo onde o registro está (sobe até 36 blocos se o
lugar estiver ocupado), com o mesmo número, tripulação, carga, missão e os mesmos blocos quebrados.

Comandos de teste: `/lwe ship yard` (constrói agora), `/lwe ship <id> paper` e `/lwe ship <id> unpaper`.

Limitações:

- O Distant Horizons desenha só terreno: a nave no papel não aparece de longe. Mostrá-la seria um próximo passo,
  com caixas pela API de render do DH no cliente.
- Uma nave cujo chunk descarregou antes de virar registro fica congelada até alguém voltar perto.

## Sem empurrão do mod (dez/2026)

O leme assistido e a hélice assistida foram retirados. Antes, o mod somava velocidade à nave pela física; agora
ela anda só pelo que o modelo tem: timão, alavancas, queimador e hélices do Aeronautics. A tripulação só
decide o que fazer com os controles e quando.

Velocidade e curva medidas sem ajuda, a uns 150 blocos de altura:

| Modelo | Velocidade | Curva |
|---|---|---|
| airship e variantes | 0,6–1,2 m/s | quase nenhuma: 18° em 140 s com o timão todo para um lado |
| Starter | ~2,5 m/s | nenhuma visível |
| Akis | até 6 m/s | nenhuma visível |

No Aeronautics, o empuxo da hélice de rolamento é velas^1,5 × RPM × config, e o fluxo de ar (o teto de velocidade)
é √velas × RPM. O empuxo também cai com a altitude. O motor portátil dá 32 RPM.

A nave guarda a velocidade que mede voando (`cruise`), e é essa velocidade que ela usa quando está no papel.

O layout pode acrescentar blocos ao modelo (`"add"`), só onde o modelo tem ar. A variante herda os blocos a mais
do modelo base. A primeira tentativa, velas a mais no disco da hélice do airship, não funcionou: o rolamento não
levou as velas novas.

### Ajuste recomendado no pack

Com o padrão do Aeronautics (`propellerBearingThrust = 0.2`), o airship mal vira. No teste com
`propellerBearingThrust = 1.0` em `config/aeronautics-server.toml`, o airship foi a ~2,4 m/s e virou ~0,6–0,9°/s:
deu meia-volta num arco de ~150 blocos. Esse valor vale para todas as naves, também as do jogador. Não é script:
é a força que o próprio Aeronautics dá à hélice. Recomendo usá-lo no pack.

## Naves distantes, transporte e correções (dez/2026)

### Naves no papel vistas de longe (Distant Horizons)

A cada 2 s, o servidor manda as naves no papel até 4096 blocos a quem tem o mod no cliente (`FarShips`, canal
opcional `livingworld:far_ships`; cliente sem o mod continua entrando). Com o Distant Horizons instalado, o cliente
desenha cada uma como duas caixas: o casco marrom e o balão na cor do modelo (villager azul-claro, pillager
cinza-escuro, goblin verde, Starter branco, Akis vermelho). As caixas andam junto com a simulação. Quando o jogador
chega perto, a nave de verdade aparece no lugar.

![Naves no papel desenhadas pelo Distant Horizons](img/naves-distantes-dh.png)

### Transporte entre vilas

O diretor às vezes manda uma nave com corda levar até 2 moradores de uma vila amiga grande (10 ou mais moradores)
para morar em outra. Eles embarcam como passageiros. No destino, descem pela corda e mudam de comunidade. No papel
acontece o mesmo, resumido. Se o passageiro não alcança a portinhola em 2 minutos, a descida é cancelada e a nave
segue. Antes, o transporte travava para sempre.

Carona para o jogador: basta subir no convés de uma nave das vilas. Ninguém expulsa, e a nave segue a rota dela.

### Correções

- Ao virar papel, só sai junto o leme ligado à nave pelo `SubLevelID` do rolamento. Antes, a corrente de ligações
  do Sable às vezes levava outra nave encostada. Dois registros que apontam para o mesmo corpo se desfazem sozinhos.
- Nave tripulada e em serviço segura o próprio chunk carregado. A última posição fica salva: depois de reiniciar,
  o chunk dali é recarregado e a nave vira papel normalmente. Antes ela ficava congelada "fora do mundo carregado".
- Nave no papel volta ao mundo quando uma nave inimiga de verdade chega a ~96 blocos, para lutar com física.
- Ao voltar do papel, o tripulante aparece no convés e o corpo antigo dele no chão some. Esse corpo existe porque a
  vila dá corpo às Personas perto do jogador. Antes ele contava como "caiu da nave".
- Alvo bem atrás (desvio perto de 180°): o capitão mantém o lado da volta. Antes o timão alternava de um lado para o
  outro e a nave seguia reto, para longe.
- Inimigo a mais de 64 blocos (um Illager no chão, por exemplo) não tira mais a tripulação do conserto. O vigia
  continua de olho.

### Testado

- Conserto: 3 tábuas arrancadas do convés foram repostas em ~30 s, gastando 3 de material. O tripulante anda até o
  lugar.
- Carga: a nave parou sobre o ponto, desceu até 7 blocos da água, amarrou, carregou e recolheu a corda.
- Papel: vilas montam naves (estaleiro), saqueiam e voltam no papel. A nave reaparece quando o jogador chega perto.
- Distant Horizons: as caixas das naves no papel aparecem de longe (imagem acima).
- Erros "Sub-level dependency" do Sable: só nos primeiros ~40 s depois de ligar o mundo de teste, que tem sobras de
  naves antigas. Naves novas que viram papel não criam erros novos.

### Ainda não testado ao vivo

- Nave no papel contra nave física: a lógica existe, mas o teste não foi feito.
- Ida e volta completa da carga com entrega no segundo ponto: só a ida foi testada.

## Ecossistema das naves sem o jogador (dez/2026, segunda rodada)

### Leme maior

O airship (e as variantes das facções) ganhou velas no leme: eram 8, agora são ~23, no mesmo plano. Os blocos a
mais recebem a cor da facção. Curva medida: de ~0,6°/s para ~1,45°/s, com a mesma velocidade (~2,3 m/s); o círculo
de curva caiu de ~400 para ~180 blocos de diâmetro. Nada de empurrão do mod: é a física do Aeronautics.

### Limpeza

- Montagem que falha depois de o modelo estar no mundo tira os blocos. Antes sobravam balões flutuando, que
  confundiam outras naves na hora de ancorar.
- Nave sem ninguém a bordo (tripulação morta ou toda em terra) e descarregada há 3 dias sai da lista. O casco
  fica onde está, como destroço. Quem caiu volta a ser morador comum.
- Só segura o chunk carregado quem ainda tem tripulante a bordo.

### Sem jogador perto, tudo no papel

- Alarme, combate e reabastecimento em andamento não impedem mais a nave de virar papel quando não há jogador
  a 256 blocos. Antes, duas naves inimigas se viam e ficavam num ciclo sem fim de virar papel e voltar.
- A nave no papel só volta ao mundo para lutar com uma nave física se houver jogador por perto.

### Carvão e munição

- No papel, com menos de 6 carvões (ou pouca bala, se tem canhão), a nave desvia para o porto amigo mais perto,
  mesmo no meio de uma missão, e depois retoma.
- Porto sem carvão: a nave espera atracada. Porto sem bala: segue sem.
- Sem carvão longe de porto por um dia: a tripulação volta a pé para casa e vira notícia.
- As vilas a partir do nível Vila guardam reserva para as naves (carvão e pedregulho) e fazem carvão vegetal
  quando falta (sessão de economia, doc 20).

### Guerra rara

- A mesma vila só é saqueada por nave uma vez a cada 3 dias, e vila com menos de 5 moradores não é alvo.

### Notícias

Estaleiro, saque, carga entregue, mudança de moradores e nave perdida, derrubada, abandonada ou sem carvão viram
notícia na crônica (`ShipNews` → `Chronicles`) e correm como boato até o jogador.

### Teste longo (3 dias acelerados, sem jogador)

Tick do servidor em ~1 ms; 8 saídas para atacar, 6 saques no papel, nenhuma nave encalhada depois da reserva
de carvão. No mundo de teste há só uma vila Villager, então carga e mudança de moradores entre vilas amigas não
aconteceram sozinhas.

### Ainda falta

- Teste de ida e volta do transporte de moradores entre duas vilas amigas (precisa de um mundo com duas).
- Reiniciar o servidor no meio da descida pela corda (a lógica existe: quem estava na corda volta a bordo).
- Nave no papel contra nave física, com jogador olhando.
- Facções construindo Starter e Akis sozinhas (hoje o estaleiro só faz o airship da facção).
- Nave sem munição: recuar ou abordar? (decisão do dono).
- Barreira Arcana acompanhando a nave (depende de uma mudança no mod do dono; doc 20-feras-e-mana).

### Naves mercantes na feira (dez/2026)

No dia de feira de uma vila amiga (LifeService.marketDay), de manhã (antes das 15h), uma nave da facção pode sair
como mercador (`ShipDirector.fairToday`, 80% de chance; uma nave por feira por dia). Ela vende ao jogador como o
mercador de sempre (ShipTrade), fica parada até as 21h e volta para casa, onde a missão acaba. Longe dos jogadores
(no papel) leva 8 itens do estoque de casa para a vila da feira. Os dois casos viram notícia na crônica. Testado no
papel (7 dias acelerados: a nave do Covil Torto foi à feira da Vila do Vale); falta ver uma nave física na feira com
o jogador olhando. Comerciantes com burros de carga ficam com a sessão das vilas.

### Silhueta das naves distantes (dez/2026)

Antes a nave no papel aparecia no DH como duas caixas (balão e casco). Agora o servidor manda ao jogador, uma vez
por modelo, a forma de verdade da nave (`ship/far/FarShapes`): todos os blocos do modelo com as cores da facção,
os blocos a mais do layout e os canhões. O cliente (`client/FarShipsDh`) gira a forma no rumo da nave (de 5 em 5
graus perto, 10 a meia distância, 22 no horizonte), amostra numa grade e junta vizinhos da mesma cor em caixas:

| Distância | Detalhe |
|---|---|
| até 384 blocos | bloco a bloco |
| até 1024 | células de 2 blocos |
| além | células de 4 blocos |

Entre um pacote e outro (2 s) a nave desliza em vez de pular. Volta ao mundo perto do jogador: tenta mais alturas e
um pouco para os lados se o lugar estiver ocupado, espera 5 s entre tentativas e diz no log por que não conseguiu.
Espectador não conta como jogador perto (a câmera de teste não monta naves), por isso de espectador se vê a silhueta.

## Transporte no pack (2026-12-16)

Testes no servidor com o pack inteiro (248 mods), mundo novo, airship com 4 tripulantes e 2 passageiros entre
Vila A e Vila B.

### Corrigido

- **Nave parada para sempre** (o defeito do item 1.1): quando uma descida desistia, a fila de quem ia descer não
  era limpa; a missão achava que ainda havia gente descendo e esperava sem fim, à deriva.
- **Passageiros agiam como tripulação**: iam no gancho, giravam a manivela e assumiam o timão. Agora só descem no
  destino deles. Em ataque, se abrigam no lado do convés contrário ao inimigo (usam o abrigo da tripulação).
- **Corda instalada fora do alcance** (Starter): só lugares do convés ligados ao timão por caminho; a amurada de
  painel serve de manivela. Save antigo com corda no lugar errado é reinstalado.
- **Lugares**: transporte respeita `max_crew` (a Starter, com 2 lugares e 2 tripulantes, não leva passageiro).
- **Gancho enroscado em árvore ao recolher**: a manivela puxava a nave para baixo, ela inclinava 64° e todos
  escorregavam. Agora a tripulação dá folga; na terceira vez corta a corda e põe outra (testado: ninguém caiu).
- **Quem começou a descer junto com a chamada de volta** ficava em terra e a nave partia sem ele. Agora sobe também.
- **Manivelista fora do convés** pula de volta; **pulo do topo da corda** não trava mais (antes 4 minutos parado).
- **Tempo de ajuste da posição** não conta mais contra quem anda até a portinhola (a descida desistia cedo).
- **Quem caiu e ficou em terra**: a nave ancora de novo (até 3 vezes) para buscá-lo. Testado: "vem para a corda".
- **Nave voltando do papel na beirada do mundo carregado** ficava congelada fora do mundo. Agora só volta onde as
  entidades rodam e guarda a última posição.

### Ainda falta

- Viagem completa de Vila A a Vila B. O airship vira muito devagar (círculo de ~180 blocos) e, no teste, ancorava
  em cima de floresta, encostava nas copas e ficava preso. Próximo passo: escolher para ancorar um lugar sem
  árvore embaixo do casco inteiro, não só do gancho, e um ponto de partida já alinhado com o rumo.
- Ver os passageiros se escondendo com imagem: o alarme disparou com Pillagers no teste, mas sem cliente gráfico não
  deu para confirmar a postura.
