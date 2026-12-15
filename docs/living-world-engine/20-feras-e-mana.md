# 20 — Feras do Ice and Fire e mana dos magos

Atualizado em 2026-12-14. Branch: `claude/lwe-integracoes`.

## Feras grandes (Ice and Fire) — itens 8.1, 8.2, 8.3 (parte) e 8.7

Feras reconhecidas: dragões (fogo, gelo, raio, geada negra), troll, ciclope, hidra, górgona, a família Dread,
serpente marinha e sereia. Sem o Ice and Fire instalado nada disto faz efeito.

**Perto do jogador:**
- Fera acordada a até 64 blocos da vila: o **sino toca** (três badaladas e depois uma a cada 10 s), aparece um aviso
  para quem está perto, a vila entra em alerta (o mesmo do vigia da torre) e **quem não luta corre para dentro de casa**.
- Guardas e magos vão para cima da fera quando ela está ao alcance (no chão ou voando baixo).
- Morador desarmado foge de uma fera a 24 blocos (de monstro comum, 8).
- Dragão **dormindo ou domado não assusta**: ninguém cutuca o dragão no ninho.
- O fogo, o gelo, o raio e os golpes das feras numa construção da vila **marcam a casa**. Explosão (creeper,
  canhão) também marca.
- Quando a fera vai embora, **os moradores reconstroem**: andam até cada bloco queimado, quebrado ou congelado e
  recolocam, de baixo para cima, com o gesto e o som. O material sai do estoque; se faltar, o bloco é posto assim
  mesmo e a vila fica devendo (paga nos dias seguintes). Nunca troca um bloco que outro pôs ali. Nunca mexe em
  construção de jogador.
- Quem mata a fera perto da vila ganha fama: os moradores que viram espalham o boato ("ajudou a vila"). O guarda
  que mata ganha experiência (dragão vale muito).

**Longe do jogador (em números):**
- Os ninhos e cavernas (caverna e poleiro de dragão, caverna do ciclope e da hidra, templo da górgona, mausoléu,
  ilha da sereia) entram no registro quando o chunk deles carrega. Feras vistas perto de jogadores também.
- Uma vez por dia, cada vila sem ninguém com corpo pode ser atacada por um covil perto. **Raro**: numa vila colada
  num ninho de dragão, de 1 a 6 ataques em 60 dias no teste; no mínimo 6 dias entre ataques à mesma vila.
- O ataque compara a força da fera com a defesa da vila (guardas, milícia; magos valem mais contra dragão).
  - **A vila rechaça:** a fera sai ferida; ferida demais, morre e a vila fica com os troféus (osso e sangue de
    dragão, presa de troll, olho de ciclope…).
  - **A fera vence:** mortos (no máximo 1/3 dos moradores), animais levados, comida perdida e, com dragão, casas
    queimadas que a vila conserta nos dias seguintes pagando o material.
- Cada ataque vira um evento (`BeastEvents.Raided`) para a crônica e os boatos (sessão do mundo vivo). Hoje o aviso
  aparece no registro do servidor e no chat dos administradores.

**Configuração:** `world/serverconfig/livingworld-beasts-server.toml` (ligar/desligar, frequência — 0 = nunca —,
dias de descanso, máximo de mortos, reconstrução, alcance do sino).

**Comandos:** `/lwe beasts` (covis, últimos ataques, consertos); `/lwe beasts raid <vila>` (força um ataque em
números); `/lwe beasts lair <família>` (registra um covil onde você está).

**Save:** arquivo próprio `world/data/livingworld_beasts.dat`. Se der problema nele, o save principal não é afetado.

**Dragões do pack ("hiro"):** o código do Ice and Fire modificado está no branch `claude/mods-codigo-fonte`
(`mods/ice-and-fire`, LGPL-3.0). Lá o dragão selvagem só briga com motivo (ferido, ninho, ovo), rouba ovelhas
(`young_raid`) e tesouro de baús (`hoard_attack`). Por isso: **o sino toca para qualquer dragão acordado, mas os
guardas só atacam dragão agressivo** (com alvo, levando presa, ou nesses dois modos). Atirar num dragão calmo daria
o motivo para ele queimar a vila. O dragão domado com `hiroTamedMode` > 0 e `hiroHomePatrolCenter` patrulha a casa e
ataca hostis (`DragonAIDomesticPatrolGoal`): é o caminho para o dragão de facção (8.12), se o dono aprovar.

**Como foi feito (para quem continuar):** pasta `beast/`, `compat/IceAndFireCompat.java` (eventos do Ice and Fire
por reflexão, conferidos com `javap`; nunca cancela o fogo), `build/Rebuilder.java`, e na simulação
`sim/threat/`. Ganchos pequenos em `CivilianBody.isThreat`, `FleeDanger`, `Lookout.raise` e `LivingWorld`.
Nenhum campo "hiro" do dragão é usado.

**Testes:**
- `./gradlew :lwe-sim:test` (`BeastTest`, 7 testes).
- `./gradlew :lwe-neoforge:runGameTestServer` (reconstrução depois do estrago).
- Com o Ice and Fire de verdade:
  `./gradlew :lwe-neoforge:runGameTestServerIaf -PlweModsDir=<pasta>`, com a pasta preenchida por
  `baixar_mods_do_pack.py` (IceAndFireCE, uranus, jupiter, architectury). Um dragão de fogo perto da vila:
  sino, alerta, casa marcada pelo sopro e ataque registrado. Passou.

**Falta:**
- Rodada no servidor com o pack completo e jogador de verdade.
- Ligar o evento de ataque à crônica e aos boatos (sessão B).
- 8.4 caçadas; 8.5 forja com material de dragão (os troféus já entram no estoque); 8.6 expedições aos ninhos;
  8.9 serpentes atacando barcos; 8.10 fadas; 8.11 escriba; 8.8 e 8.12 esperam o dono.
- Caravanas atacadas por feras (quando a sessão C fizer as caravanas).

## Mana dos magos — item 9.1

- Cada mago tem uma reserva de mana pelo grau: Aprendiz 100, Iniciado 150, Mago 200, Mestre 250, Arquimago 300.
- Cada magia custa o que o Iron's cobra do jogador; sem o Iron's, cada poção custa 20.
- Sem mana para nenhuma magia que sabe, o mago **fica esgotado**: solta fumaça, respira pesado, larga a luta e
  recua. Só volta a lutar com metade da reserva.
- **Recuperação rápida** (decisão do dono, 2026-12-14: "não quero que um NPC leve 8 horas pra carregar mana [...]
  às vezes o NPC morre antes de carregar 100%"): em luta 1 a 3 por segundo, em paz 4 a 8, dormindo 8 a 16 (conforme o
  grau). O custo das magias é o do pack: com o Aetherfall Mana Economy, as magias ficam mais baratas também para o NPC
  (o mod troca o preço na fonte, `getManaCost`, e o mago lê de lá).
- Configuração `[mages] manaRegen` em `livingworld-beasts-server.toml`: FAST (padrão); SCARCE (8 horas, como o jogador) ou AUTO (SCARCE só com o Mana Economy) ficam como opção.
- Não vai para o save: depois de reiniciar, todos acordam descansados.
- Testes: `ManaTest` (simulação) e `aMageRunsOutOfMana` (no jogo, com e sem o Iron's).
- **Atenção:** na rodada com o Iron's (`runGameTestServerMagic`), 9 testes antigos falham porque usam jogador falso
  e o Iron's tenta mandar dados a ele. Já era assim antes desta mudança (conferido: 10 falhas antes, 9 depois). Os
  testes dos magos passam.

## Defesa mágica da cidade — item 9.4 (Barreira Arcana do dono)

Aprovado pelo dono em 2026-12-14 ("Pode [...] o que você achar melhor, não estragando meu mod").

- **O mod do dono não foi alterado.** O código que subiu para o GitHub (`mods/arcane-ward`) é a versão 0.2.2; o pack usa a
  0.4.0, bem mais nova. Mexer no código antigo apagaria o que mudou. Tudo é feito do nosso lado, chamando a API pública
  da 0.4.0 em tempo de jogo (`compat/ArcaneWardCompat.java`, conferida com `javap` no jar do pack).
- **Totem:** uma Cidade ou Capital que tem mago ergue o totem perto do centro, fora dos lotes e sem encostar em outra
  barreira. Custa 32 pedregulhos do estoque. A vila é a dona (o jogador não administra o totem da vila).
- **Mana de verdade:** magos livres (sem luta, acordados, com mais de 40% de mana) andam até o totem e passam a mana
  deles, até 40 por segundo, com rastro de partículas e som de ametista, até o totem ter 60% da capacidade.
- **Sobe só no ataque:** a barreira do dono só deixa passar jogadores da lista, nunca criaturas. Ligada o tempo todo,
  quem estivesse fora não voltaria para casa. Então ela **sobe quando o sino toca** (vigia ou fera agressiva) e **desce
  quando o perigo passa**, como fechar os portões. Os jogadores perto da vila entram na lista dela.
- **Teste:** `./gradlew :lwe-neoforge:runGameTestServerWard -PlweModsDir=<pasta com arcane-ward-1.21.1-0.4.0.jar>`
  (o jar sai do pack com `baixar_mods_do_pack.py ... arcane-ward`). Passou: totem erguido, pedra paga, mana passada da
  maga para o totem (a mesma quantidade), barreira subiu com o sino e desceu depois.
- **Falta:** na barreira ligada, um morador que ficou fora espera o fim do ataque (só um gancho no mod do dono deixaria
  moradores passarem; decidimos não mexer nele). Barreira nas naves: com a sessão das naves (o totem do dono é fixo no
  mundo e não acompanha a nave). Em números (longe do jogador), a barreira ainda não conta na defesa.

## Cajados para todos os magos (pedido do dono, 2026-12-15)

- O mago escolhe entre **todos os cajados instalados** do tipo do Iron's (`StaffItem`): os do Iron's (bengala do artífice,
  Barba-Cinza, gelo, sangue, pirita, bastão do raio...) e os de addons, como os **15 cajados do Arcanum** do dono.
- Raridade pelo grau: Aprendiz comum, Iniciado até incomum, Mago até raro, Mestre e Arquimago qualquer um. Entre os de
  mesma raridade, um com a cara da escola (gelo → cajado de gelo/lua; fogo → pirita/sol/rubi...); senão um sorteado
  pela pessoa (sempre o mesmo para ela). Cada cajado mantém os bônus dele.
- Teste: `magesPickFromAllInstalledStaffs` (com o Iron's: 6 cajados, variedade e limite por grau conferidos). Com o
  Arcanum instalado a lista cresce sozinha (não testado aqui: o Arcanum não estava na rodada de teste).

## Mago golemante (Aether Golems do dono, pedido de 2026-12-15)

- Na luta, um mago de grau Iniciado ou acima desperta o **Golem da Natureza** e manda o golem atacar o inimigo dele
  (o mesmo que a magia "Golem: Atacar" faz). Um golem por vila de cada vez, no máximo um a cada 3 minutos.
- Precisa da **Semente Ancestral**, como o jogador: do estoque, ou o mago faz pela receita do dono (muda + farinha de
  osso + bagas brilhantes + esmeralda = 2 sementes) se a vila tiver tudo. Ritual de 2,5 s com círculo de esporos; o
  golem brota entre o mago e o inimigo, serve ao mago e não ataca os aliados dele (regra do próprio mod).
- **Duas versões do Aether Golems:** o jar do pack (`pack/mods/aethergolems-1.21.1-0.2.6.jar`, de 2026-12-09) é mais
  antigo que o código-fonte que subiu (sem o golem que cresce, sem Zoltraak e Levitar). Com o jar do pack o golem nasce
  grande (21 blocos); com a versão nova sai médio (~12 blocos, `SCALE` 0,55) para não esmagar a vila.
- Magias de golem no grimório do mago não são mais sorteadas como ataque (despertar é do golemante; comandos e
  levitar não são de luta).
- **Testado** com o jar do pack + Iron's + Sable: `runGameTestServerGolem -PlweModsDir=<pasta com aethergolems-*.jar>`.
  A semente é feita pela receita, o golem brota e a maga segura um cajado. **Instável:** passou em 3 de 4 rodadas; na
  que falhou a maga não começou o ritual (o alvo dela estava vazio). Investigar.
- **Não testado:** a versão nova do Aether Golems (código-fonte); o golem dentro de uma vila de verdade (se os golpes no
  chão estragam casas, a reconstrução de 8.2 só conserta o que foi marcado por fera ou explosão).
- **Falta:** a vila não tem de onde tirar bagas brilhantes e esmeralda sozinha (economia); golem de pedra (Totem da
  Imortalidade) para Capital e Pillagers.

## Dragão contra nave voadora (pedido do dono, 2026-12-15: "é o que eu mais quero ver")

- **O dragão escolhe a nave:** a cada 10 s, um dragão selvagem, acordado e crescido (estágio 2 ou mais) a até 128 blocos
  de uma nave tripulada pode mergulhar contra ela: mira num tripulante. Chance por vez `dragonsHuntShips` (padrão 0,2);
  depois o mesmo dragão descansa 5 minutos e a nave fica em paz `shipRestMinutes` (padrão 8). Aviso no chat para quem
  está perto ("Um dragão de fogo está atacando a nave!") e para os administradores.
- **A nave reage sozinha:** dragão com alvo é inimigo; o vigia da nave dá o alarme, os canhoneiros atiram, os outros
  pegam a besta e o capitão manobra (isso já existia nas naves; nada em `ship/aero` foi mudado).
- **O sopro queima a nave:** a cada sopro (evento do Ice and Fire), a linha da boca do dragão até onde o sopro bateu é
  conferida; bloco de nave no meio quebra como bala de canhão (até 3 em volta) e o dragão de fogo às vezes deixa fogo
  no casco. A tripulação conserta com o material de reparo.
- **Testado** com dragão e nave de verdade:
  `./gradlew :lwe-neoforge:runGameTestServerDragonShip -PlweModsDir=<pasta com os jars do Ice and Fire>`
  (Create, Create Aeronautics e Sable vêm do Modrinth). O dragão mira o marujo, vira inimigo da tripulação e o sopro
  quebra o casco. **Não testado:** o sorteio automático do ataque (só o ataque em si) e a batalha inteira com o dragão
  voando (a IA dele estava desligada no teste); falta ver no servidor com o pack.

## Expedição ao tesouro do ninho de dragão (pedido do dono, 2026-12-15)

- Uma vila forte (nível Vila ou maior, com pelo menos 6 lutadores) perto de um ninho ou caverna de dragão conhecido
  (até 640 blocos) pode mandar uma expedição ao ouro dele. Rara: chance pequena por dia, 10 dias entre expedições da
  mesma vila, e o tesouro de um ninho leva 20 dias para "juntar" de novo.
- Vai metade dos lutadores (no máximo 10); a vila não fica sem guarda.
- **Dragão em casa:** luta em números contra o dragão, que luta em casa (mais forte). Com 12 guardas contra um dragão
  jovem, a vila vence cerca de metade das vezes. Derrota: metade ou mais da expedição morre, sem tesouro. Vitória: o
  dragão morre, 16 a 64 barras de ouro, às vezes esmeraldas, e os troféus (osso e sangue de dragão).
- **Ninho vazio:** só o ouro (16 a 48), com pouco risco.
- Aviso para os administradores e evento `BeastEvents.ExpeditionReturned` para a crônica.
- Hoje é só em números (longe do jogador); o grupo não aparece andando no mundo.

## Dragão da facção (muito raro; aprovado pelo dono)

- **Só por ovo:** depois de vencer o dragão do ninho, 15% de chance de achar um ovo inteiro (se a vila ainda não tem
  dragão). O ovo choca em 7 dias na vila; o dragão cresce um estágio a cada 6 dias, até o estágio 4.
- **Com jogador perto:** o dragão aparece domado (sem dono jogador), no tamanho do estágio, no modo de patrulha da
  versão "hiro" do Ice and Fire (`hiroTamedMode = 1`, `hiroHomePatrolCenter` no centro da vila): ronda a vila e ataca
  monstros sozinho. **Quando o sino toca**, parte para cima do inimigo da vila (soldado de outra facção, fera,
  tripulação inimiga), que a patrulha do mod sozinha não ataca.
- **Na guerra:** quando a tropa da vila está lutando no alvo, ele sai da ronda e ataca os moradores da vila atacada.
- **Na defesa em números:** cada estágio vale uns 4 guardas contra ataques de fera.
- Morreu: a facção perde o dragão (aviso para os administradores).
- Comandos de teste: `/lwe beasts expedition <vila>` (força uma expedição), `/lwe beasts egg <vila>` (dá um dragão de
  fogo já chocado).
- **Testado:** simulação (`DragonHoardTest`: ninho vazio, derrota de grupo fraco, ovo raro que choca e cresce,
  expedição rara e só de vila forte, save) e com o Ice and Fire de verdade (`IafGameTests`: o dragão aparece domado e
  em patrulha na vila, não assusta ninguém, ataca o inimigo no alarme e a morte dele é registrada).
- **Não testado:** o dragão na guerra (ir até a vila atacada) e a ronda dele no jogo com o pack; o ataque em números da
  tropa ainda não conta a força do dragão (isso exige mexer na guerra, da outra sessão).
