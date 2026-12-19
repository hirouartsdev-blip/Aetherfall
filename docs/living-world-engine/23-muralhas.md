# 23 — Muralhas, portões e torres (em andamento)

Pedido do dono (2026-12-16): portões que sobem e descem, inimigos quebrando portões, guardas no portão e nos muros,
vila evoluindo para construir as muralhas bloco por bloco, portão com Create, Goblins e Ogros sem muralha de pedra nem
portão do Create, muro que cresce com a vila, escadas e rampas para subir e atirar de cima. As construções se adaptam ao
terreno. Nível de detalhe das fotos de referência que ele mandou (só ideia de estilo; nada copiado).

Divisão: este chat (vilas) faz as construções; o chat de combate (`claude/lwe-combate-pack`) faz os NPCs usarem.
Combinado o registro `dev.aetherfall.lwe.combat.site` (`DefenseSites.register`, `GateInfo`, `FiringSpot`, `Stairs`,
`towerTops`), já juntado neste branch.

## Primeiro rascunho do desenho (2026-12-16)

`build/wall/WallDesign.java` gera a muralha de um retângulo em volta da vila, seguindo o terreno:
- parede de 1 bloco do chão até a altura do peito de quem está na passarela; a cada 3 colunas, uma abertura para
  atirar (lugar de tiro registrado para o combate);
- passarela de tábuas por dentro, na altura 5, subindo e descendo no máximo 1 bloco por coluna, com escoras;
- 3 escadas de bloco por dentro (nunca escada de mão: o pathfinding não sobe);
- torres 5×5 nos cantos, com piso na altura da passarela, parapeito, telhado em pirâmide e lanterna;
- portão de 3 blocos com pilares, viga com a passarela em cima, grade de cerca (que vai subir e descer) e caminho de
  terra saindo;
- alicerce de pedra onde o chão afunda embaixo da parede.

| Estilo | Quem | Blocos principais |
|---|---|---|
| Paliçada | Villagers (Aldeia, Vila) | tronco de carvalho descascado, postes de abeto com lanterna, pontas de cerca |
| Pedra | Villagers (Cidade, Capital) | tijolo de pedra com musgo e rachado, ameias, base de pedregulho, torres de pedra com telhado de abeto |
| Pillager | Pillagers | carvalho-escuro, base de pedregulho, pontas de espeleotema, bandeira vermelha nas torres |
| Goblin | Goblins e Ogros | troncos misturados e tortos, base de tijolo de lama, pontas de osso, caveiras, estacas do lado de fora |

Comando de administrador para ver: `/lwe wall preview <palisade|stone|pillager|goblin>` monta na hora uma amostra de
25×25 em volta de onde roda (tira as árvores da área). A vila de verdade vai construir bloco por bloco.

![Os 4 estilos (rascunho)](img/muralha-rascunho-4-estilos.png)

As imagens são geradas dos blocos do mundo; o renderizador mostra pontas e cercas de forma simplificada.

## Muro torto em volta das casas (2026-12-16)

Pedido do dono: o muro não precisa ser quadrado nem reto. Ele cerca as casas que já existem, fazendo curva para pegar a
casa que ficou mais de fora, e fecha o anel. `lwe-sim/.../build/WallOutline.java` faz uma "mancha" em volta das
construções: cada uma com 5 blocos de folga, um corredor até a praça e os vãos estreitos entre elas fechados. O muro
segue a borda da mancha (teste `WallOutlineTest`). As torres vão nas curvas mais fortes, a pelo menos 18 colunas uma da
outra. O portão fica num trecho reto virado para a vila amiga mais perto, com 5×7 livres por dentro para os guardas. A
passarela acompanha a curva por dentro. Se a praça ficou longe das casas, o centro do muro é o meio das construções.

Teste: `/lwe wall preview palisade village` em volta de Trigal (4 casas e a plantação): 7 torres, 40 lugares de tiro,
3 escadas e 1 portão.

![Paliçada torta em volta de Trigal](img/muralha-trigal-torta.png)
![Outro lado](img/muralha-trigal-torta-2.png)

Regras do dono para a obra de verdade:
- **No mínimo** 5 construções antes do primeiro muro. Depois disso, a vila decide pelo perigo por perto, pelo material
  e gente sobrando e pelo rumo do líder (o guerreiro cedo, o construtor depois).
- Com o muro pronto, a vila prefere pôr casas, plantações e oficinas novas nos espaços vazios de dentro.
- Casas novas do lado de fora fazem a vila levantar um anel maior em volta de tudo e só depois desmanchar o antigo
  (material de volta ao estoque).
- O dono pediu "um molho a mais": o muro envelhece (musgo, rachadura, madeira escura), fica com marcas de ataque e
  remendos visíveis, tem braseiros acesos à noite, estandartes da facção e sino na torre do portão.

## Anel largo, espaço para o futuro e nada por cima de construção (2026-12-16)

Pedidos do dono depois da primeira amostra torta:
- **Sem muro estreito:** a folga entre as casas e o muro passou de 5 para 8 blocos. Vãos de até 24 blocos são
  fechados, e as partes finas da mancha engordam até ficarem redondas.
- **Espaço para construções futuras:** antes de desenhar, a vila reserva lotes para o que ainda vai querer
  (`SettlementPlanner.futureSizes`): casas para quem vai chegar no próximo nível (até 4), mais uma plantação, e o
  cercado, a oficina, o poço e o mercado que faltarem. O líder construtor reserva tudo; o guerreiro, só 40% (muro
  compacto); os outros, 75%, com sorte. Os lotes vão para o lugar livre mais perto do centro
  (`WallOutline.futureLots`).
- **Nunca por cima de construção:** a segunda amostra passou por cima da torre de pedra que já existia no mapa (ela
  não é da vila). Agora o muro procura, ao longo da linha, blocos de construção do mundo (de jogador, de outro mod,
  ruína) e cerca o grupo inteiro, refazendo o contorno até não encostar em nada (`WallPreview.obstacles`).
- **Morro íngreme:** o muro acompanha o chão, no máximo 2 blocos acima da altura normal (antes virava um paredão de
  15 blocos). O portão prefere trecho plano.

Amostra em Trigal: 9 torres, 71 lugares de tiro, 2 escadas, portão, espaço para 5 construções futuras, a torre de pedra
dentro do anel.

![Anel largo em Trigal](img/muralha-trigal-larga.png)
![Outro lado](img/muralha-trigal-larga-2.png)

Atenção (teste): para limpar as amostras antigas usei `/fill ... replace` em blocos da área, e isso tirou o pedregulho
das casas de Trigal no mundo de teste. Daqui em diante o comando de amostra desmancha só o que ele mesmo pôs.

## A vila levanta o muro sozinha (2026-12-16)

- **Simulação** (`WallService`): no mínimo 5 construções prontas; depois a vila decide por perigo e rumo do líder.
  A obra anda pelos construtores e gasta qualquer tronco (paliçada) ou pedra do estoque. O muro cresce em anel novo
  quando a vila passa dele, e a paliçada vira pedra na Cidade (Goblin e Ogro nunca). Testes em `WallServiceTest`.
- **Mundo** (`WallBuilder`): põe os blocos até onde a obra chegou, só com chão carregado, e confere antes as construções
  que já existiam (só conta o que é feito por alguém: tábua, tijolo, cerca, vidro, baú; pedra do morro não). Usa a
  madeira da região e a pedra que a vila tem e desmancha o anel velho. O portão abre de dia e fecha de noite e no
  ataque, uma fileira por vez. Registra portão, lugares de tiro, escadas e torres para o combate.
- **Menos torres** (pedido do dono): uma a cada 30 a 60 colunas, só nas curvas fortes.

Teste no pack: vila nova "Colina Verde" (Villagers, neve), 5 casas, `/lwe wall start` e `finish`. O anel de 444
colunas foi posto bloco a bloco pelo mod, com 8 torres.

![Colina Verde de cima](img/muralha-colina-verde-cima.png)
![Colina Verde](img/muralha-colina-verde.png)
![Outro lado](img/muralha-colina-verde-2.png)

Problemas vistos: em dois pontos o muro passa perto de uma casa (a folga de 8 conta do lote, e a casa às vezes muda de
lote depois); o servidor de teste caiu duas vezes com o reinício do ambiente, e a obra continuou de onde parou.

## Muro por etapas e casas agrupadas (2026-12-17)

Pedidos do dono: o muro de Colina Verde ficou grande demais para 4 casas; casas mais agrupadas no começo; "um
vilarejo simples começa com um muro e terreno pequeno e depois vai expandindo, pode até começar com casas conectadas
com o muro, aí tem que ser um muro bem básico"; castelos e fortalezas depois, sem exagero.

| Etapa | Quando | Como é |
|---|---|---|
| Muro pequeno (cerca básica) | no mínimo 5 casas, 15 moradores, plantação e criadouro (2026-12-17); é o mínimo, daí a vila decide | postes de tronco a cada 3 colunas, cerca de 2 de altura entre eles, cancela de 3; colada nas casas (folga 1), sem espaço reservado; a parede da casa faz parte do muro onde a linha encosta |
| Paliçada com corredor | 25 moradores | muro grosso de 3, corredor dos arqueiros em cima, corrimão, postes saindo para fora; anel maior com até 3 lotes futuros; a cerca é desmanchada |
| Pedra | Cidade (Goblin e Ogro nunca) | a paliçada vira pedra trecho por trecho |
| Castelo / fortaleza | depois | a fazer, sem exagero |

- **Casas agrupadas:** o lote da obra nova (e o lote seguinte, quando o terreno não serve) é o livre mais perto da
  praça e das casas que já existem. Antes, a troca de lote sorteava um ponto na vila toda e espalhava as casas por 90
  blocos.
- **Altura:** o muro acompanha o chão médio das 5 colunas em volta (sobe e desce com o morro), com degrau de no máximo
  1 no corredor (vira degrau de escada).
- **Menos torres:** uma a cada 45 a 80 colunas.

Regra nova (2026-12-17, dono): "o muro pode ficar grande, mas eles têm que começar pequeno"; no começo podem morar
juntos; o requisito mínimo para pensar no muro é 5 casas e 15 moradores, com plantação e criadouro. O comando de
informação da vila mostra o que falta ("Muralha: ainda não (... falta 2 casa(s), criadouro)").

Teste no pack (antes da regra nova, forçado pelo comando): vila nova "Campina Alta", num morro, com 3 casas e 8
moradores (6 camas), `/lwe wall start` + `finish`. Pela regra, essa vila ainda não teria muro. A cerca saiu com 144 colunas e 398 blocos, todos postos.

![Cerca de Campina Alta](img/cerca-campina-alta.png)
![Outro lado](img/cerca-campina-alta-2.png)

## Falta

- Aprovação do dono do desenho (e mudanças que ele pedir).
- Obra bloco por bloco com material do estoque, contornando casas, árvores e obras de jogador, sem forçar chunk;
  paliçada na Aldeia/Vila, troca trecho por trecho para pedra na Cidade; muro crescendo quando o raio aumenta.
- Água no caminho do muro (na amostra do lago a parede foi construída em cima da água).
- Grade que sobe e desce (abre de dia, fecha de noite e no ataque); portão do Create (conferir classes no jar).
- Registrar no `DefenseSites` e escutar fechar/quebrado.
- Torres e portão próprios de cada povo (hoje as torres são iguais nos 4 estilos).
