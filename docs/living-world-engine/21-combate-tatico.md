# 21 — Combate tático: escudo, formações, Goblins e Ogros, Simply Swords

Escrito em 2026-12-15. Branch: `claude/lwe-combate-tatico`.

Pedido do dono: "implementar o sistema de formações, os villagers e pillagers (goblins e ogros não, porque eles são
mais desajeitados) [...] uma roda pra ninguém atacar eles pelas costas, usando escudo, ou fazendo uma parede de
escudos. Detectar quando o inimigo tá mirando com a besta e bloquear com escudo [...] E tem outra integração que
falta, com o mod Simply Swords."

## O que ficou pronto

### Escudo de verdade
- O guarda Villager e o soldado Pillager levantam o escudo **como o jogador**. É o bloqueio do próprio Minecraft:
  golpe e flecha de frente não machucam.
- Levantam quando:
  - um inimigo **mira com besta ou arco** neles;
  - uma **flecha vem** na direção deles;
  - alguém de perto **vai bater**.
- Viram o rosto para o perigo, porque o escudo só cobre a frente.
- **Baixam o escudo para contra-atacar** quando o golpe deles está pronto e o alvo está ao alcance.
- **Machado desliga o escudo por 5 segundos**, com o som de escudo quebrando (a mesma regra do jogador).
- **Escudo levantado deixa lento**: anda a 45% da velocidade, como o jogador defendendo.

### Atiradores
- **Villager com arco, Pillager com besta.** São atiradores 1 em cada 4 guardas Villager, 1 em cada 3 soldados
  Pillager e todo batedor Pillager.
- **Atiram de até 32 blocos**, mirando com a queda da flecha.
- **Sem formação**, ficam de 14 a 24 blocos do inimigo, em vez de chegar perto.
- **Atiram em arco por cima** quando tem um companheiro na frente.
- **No alto** (morro, muro) ficam lá em cima atirando, não descem.
- **Fogo contra fogo:** metade dos atiradores mira nos atiradores do outro lado; a outra metade, nos que estão perto.

### Formações (grupos de 3 ou mais Villagers ou Pillagers da mesma facção)
O mais graduado manda: o Campeão primeiro, depois quem tem mais experiência. Ele grita a ordem: aparece na tela de
quem está perto e fica no registro do servidor. Todos andam até o lugar pelo caminho normal, sem teleporte. Se o
terreno não deixa (barranco, água), a formação se desfaz por 3 segundos e tenta de novo.

| Formação | Quando | Como fica |
|---|---|---|
| **Parede de escudos** | inimigo à frente | escudos lado a lado, quem não tem escudo atrás, atiradores nos vãos; a parede avança devagar até o inimigo |
| **Roda** | inimigo dos dois lados ou pelas costas | todos de costas para dentro, atiradores e feridos no meio |
| **Tartaruga** (só Villager) | debaixo de flechas e o inimigo ainda longe | roda apertada, escudos para fora e levantados, andando devagar até o inimigo |
| **Cerco** | inimigo sozinho, ou só sobraram atiradores inimigos | espalham em volta do alvo e batem de todos os lados |
| **Flanco** (só Pillager) | em linha, com 6 ou mais de corpo a corpo | um terço (até 4) dá a volta e bate de lado |
| **Recuo em ordem** | grupo muito ferido ou em muito menos gente | parede virada para o inimigo, andando para trás, feridos atrás |

- **Villager (disciplinado):** prefere parede e tartaruga, só cerca com o dobro de gente e recua mais cedo.
- **Pillager (agressivo):** cerca e flanqueia sempre que pode, não espera debaixo de flechas e recua mais tarde.
- **Ninguém vai embora com inimigo à vista:** depois do choque, quem sobra vai atrás do inimigo mais perto, até 40
  blocos (por exemplo, os arqueiros no morro).
- Atirador inimigo conta meio na conta de "em menos gente". Se só sobram atiradores, todos sobem neles.

### Quem defende e quem ataca
Toda batalha tem um lado que segura o lugar e um lado que vem. O grupo decide sozinho pelo lugar onde está:

| Situação | O grupo faz |
|---|---|
| **Em casa** (dentro da própria vila) e o inimigo vem de fora | **Defende:** forma a parede de escudos e **espera**, virada para o inimigo. Não sai para cercar ninguém longe. O golem aliado vai na frente sozinho; a linha fica. **Quando o inimigo de corpo a corpo chega a uns 12 blocos, a vila vai para cima** ("Agora! Pra cima deles!") e luta normalmente. Arqueiro atirando de longe não puxa a vila para fora. |
| **Na terra do inimigo** | **Ataca:** avança em formação até a linha de quem defende. |
| **Longe de tudo** (uma patrulha topa com outra) ou na divisa | **Encontro:** os dois lados avançam. |

- **A defesa sai para cima** quando o ataque quebra: o inimigo perdeu metade do que tinha e a vila tem o dobro dele,
  ou só sobraram atiradores (eles não vêm, só atiram). Com muita gente desde o começo, a vila não sai correndo:
  espera o ataque vir.
- Contra 1 ou 2 inimigos (um bicho, um bandido) não há cerco: o grupo vai lá e resolve.
- O líder grita: "Segurem a posição! Deixem eles virem!", "Avançar! Em formação!", "Eles quebraram! Atrás deles!".
- Goblins e Ogros não usam isto: atacam do jeito deles (enxame e investida).

### Goblins e Ogros (sem formação, "desajeitados")
- **Goblin, em bando:**
  - todos atacam o mesmo alvo, espalhados em volta dele (enxame);
  - provocam de longe: pulam, batem a arma, ficam bravos;
  - **fogem gritando** quando o bando perde 40% de quem começou ou fica em menos gente que o inimigo, e voltam quando
    se juntam de novo;
  - sem briga, **catam coisas do chão** (nunca o que um jogador jogou). O item vai na mão livre e cai se o Goblin
    morrer.
- **Ogro, sozinho:**
  - escolhe o próprio alvo (o mais forte por perto) e ignora a formação dos outros;
  - faz **investida** com ronco quando o alvo está a meia distância, e a trombada derruba;
  - o **golpe pega também quem está em volta** do alvo (metade do dano).
- Os Goblins ganharam a profissão de guerreiro (`goblin.json`): as vilas Goblin passam a ter lutadores Goblin.

### Simply Swords (opcional)
- **Armas por facção:** Veterano, Elite e Campeão usam armas do Simply Swords do material que a patente e a vila
  permitem (ferro, diamante ou netherite):
  - Villager, armas nobres: rapieira e katana com escudo; espada longa, glaive, alabarda e montante de duas mãos.
  - Pillager, armas brutas: cutelo e sai; machadão, martelão, foice, glaive de guerra e lança.
  - Ogro: machadão ou martelão.
- **Arma única:** o Campeão Elite numa Cidade ou Capital ganha uma.
  - Villager: Stars Edge, Sunfire, Hearthflame ou Frostfall.
  - Pillager: Soulrender, The Devourer, Dreadtide ou Bloodwake.
- **Habilidades:** o efeito da arma roda quando o NPC bate, e de vez em quando ele usa a habilidade ativa. Isso usa a
  API própria do Simply Swords para mobs (`applyEntityWeaponPostHit` e `tryActivateWeaponAbility` com origem `MOB`),
  conferida com `javap` no jar 1.70.2.
- **Sem o mod**, tudo funciona com as armas comuns.
- **Configuração:** em `serverconfig/livingworld-server.toml`, seção `[combat]`:
  - `tactics` liga e desliga as formações;
  - `goblinLoot`, Goblins catando coisas;
  - `simplySwordsArms`, armas do Simply Swords;
  - `simplySwordsAbilities`, efeitos das armas.

### Também corrigido
- O NPC armado já **nasce com arma e armadura**. Antes ele aparecia sem nada e se equipava até 2 segundos depois.

## Como testar

- **Batalha encenada** (operador, mundo de teste): `/lwe combat stage battle`.
  - Cria 10 espadachins com escudo e 5 atiradores em cima de um morro, de cada lado, 16 blocos à sua frente.
  - Todos aparecem parados e armados; a luta começa em 3 segundos.
  - Outras cenas: `/lwe combat stage villagers` (6 contra 6) e `/lwe combat stage goblins` (8 Goblins e 2 Ogros
    contra 6 guardas e 2 arqueiros).
  - `/lwe combat stage cerco`: a mesma batalha com magos, mas os Pillagers atacam a vila e os Villagers seguram a
    posição. `/lwe combat stage ataque`: o contrário (a vila vai ao posto Pillager).
  - `/lwe combat stage clear` apaga tudo: lutadores, morros e a guerra encenada.
- **Grupos lutando agora:** `/lwe combat squads` mostra cada grupo, a formação, se está defendendo, atacando ou em
  encontro, e onde está.
- **Testes automáticos:**
  - `./gradlew :lwe-sim:test` (regras das formações, do escudo, do bando e do Ogro);
  - `./gradlew :lwe-neoforge:runGameTestServer`: 57 testes, todos passando (um deles: a vila segura e os Pillagers vêm). Os novos estão em
    `combat/CombatGameTests.java`: escudo contra besta, flecha e machado; parede, roda e cerco; besteiro de longe;
    Goblins em enxame e fuga; investida e golpe em área do Ogro; armas sem o Simply Swords.
  - `./gradlew :lwe-neoforge:runGameTestServerSwords`: os mesmos testes com o Simply Swords instalado. Os jars vão
    em `lwe-neoforge/run-swords/mods` (ver o `build.gradle`). Os 11 testes de combate passam. Os testes antigos que
    usam "jogador de mentira" falham lá porque o Simply Swords tenta mandar dados para ele (o mesmo acontece com o
    Iron's Spells); isso é só do teste.

![Batalha vista de cima](img/combate/batalha-de-cima.jpg)
![Atrás do morro dos Villagers](img/combate/batalha-morro.jpg)
![Goblins e Ogros](img/combate/goblins-ogros.jpg)

## O que não foi testado ou falta

- **Pack inteiro:** só testei no servidor de teste, sem o pack. Falta conferir com Better Combat e Better Mob Combat
  (as animações de golpe) e com as armas de outros mods.
- **Arma única do Simply Swords:** o efeito roda sem erro (teste automático), mas não vi o efeito na tela.
- **As armas não saem do estoque da vila** (a vila não precisa ter o ferro nem a espada guardados). É da economia,
  outra sessão.
- **A formação troca rápido demais:** a tartaruga às vezes troca para parede e volta várias vezes no choque.
- **Goblin fugindo:** a fuga do bando foi testada no teste automático, mas não apareceu no vídeo porque os Goblins
  venceram.
- **Longe dos jogadores** a guerra continua em números (como antes); as formações só existem perto deles.

## Mudanças fora da minha área (pequenas)

- `entity/CivilianBody.java`:
  - o escudo passa pelo combate tático;
  - comportamento `TacticalMove` na luta;
  - besteiro no kit e escudo também para o Pillager;
  - arma do Simply Swords para veteranos;
  - equipamento no primeiro tick;
  - o alvo vale até 40 blocos em batalha.
- `entity/GuardGameTests.java`: os testes antigos pedem guarda de espada e escudo (não besteiro).
- `entity/LookoutArcher.java`: o vigia avisa quando está mirando (para o escudo de quem é alvo levantar).
- `core/LweConfig.java`: seção `[combat]`.
- `species/goblin.json`: profissão `warrior`.
- `lwe-neoforge/build.gradle`: Simply Swords como referência de compilação e a rodada de testes `run-swords`.

## Perguntas para o dono

1. Os arqueiros Villager ficam com **arco** (como está) ou com **besta**, igual aos Pillagers?
2. Os Goblins **catando itens do chão** podem pegar o que cai quando um jogador morre (não pegam o que o jogador
   jogou). Pode ou prefere desligar (`goblinLoot = false`)?
3. As vilas Goblin passam a ter **lutadores Goblin** (antes só os Ogros lutavam). Está certo assim?
