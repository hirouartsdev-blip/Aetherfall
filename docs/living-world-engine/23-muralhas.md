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

## Falta

- Aprovação do dono do desenho (e mudanças que ele pedir).
- Obra bloco por bloco com material do estoque, contornando casas, árvores e obras de jogador, sem forçar chunk;
  paliçada na Aldeia/Vila, troca trecho por trecho para pedra na Cidade; muro crescendo quando o raio aumenta.
- Água no caminho do muro (na amostra do lago a parede foi construída em cima da água).
- Grade que sobe e desce (abre de dia, fecha de noite e no ataque); portão do Create (conferir classes no jar).
- Registrar no `DefenseSites` e escutar fechar/quebrado.
- Torres e portão próprios de cada povo (hoje as torres são iguais nos 4 estilos).
