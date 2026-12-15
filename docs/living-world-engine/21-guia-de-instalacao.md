# 21 — Guia de instalação do Living World no servidor (para o dono)

Passo a passo para pôr o mod no servidor do Aetherfall. Feito em 2026-12-15, testado num servidor com o pack inteiro
(248 mods, NeoForge 21.1.268).

## Antes de tudo: cópia de segurança

1. Desligue o servidor (comando `stop`).
2. Copie a pasta do mundo inteira (o nome está em `server.properties`, linha `level-name`) para outro lugar.
   Se algo der errado, é só apagar o mundo e colocar a cópia de volta.
3. Na primeira vez, **teste num mundo separado** (veja [16](16-servidor-de-teste.md)): troque `level-name` por um nome
   novo e o servidor cria um mundo só para o teste.

## 1. O que colocar na pasta `mods/` do servidor

| Arquivo | Para quê | Já vem no pack? |
|---|---|---|
| `livingworld-1.21.1-0.1.0.jar` | o mod | não: pegue o jar mais novo (abaixo) |
| GeckoLib 4.9.3 ou mais novo | modelos e animações | sim |
| SmartBrainLib 1.16.11 ou mais novo | cérebro dos NPCs | sim |

O resto (Create Aeronautics, Dynamic Trees, Iron's Spells, Ice and Fire...) é opcional: o mod usa se estiver lá.
**Os jogadores também precisam do jar no cliente** (o launcher do pack pode distribuir junto).

**De onde vem o jar:** na pasta `mods/living-world-engine/` do repositório, rode `./gradlew :lwe-neoforge:build`.
O arquivo sai em `lwe-neoforge/build/libs/`.

## 2. Primeira vez ligando

1. Ligue o servidor. Na primeira vez aparece o arquivo de configuração
   **`config/livingworld-server.toml`** (na pasta do servidor, não na pasta do mundo).
2. Os valores padrão já servem para até 10 jogadores. Os mais importantes:

| Seção · opção | Padrão | O que faz |
|---|---|---|
| `founding.enabled` | true | povoados surgem sozinhos perto dos jogadores |
| `founding.intervalMinutes` | 15 | minutos entre tentativas de povoado novo |
| `founding.maxSettlements` | 24 | máximo de povoados no mundo |
| `founding.maxPerRegion` | 4 | máximo de povoados numa região de 1024×1024 blocos |
| `embodiment.maxBodiesPerPlayer` | 20 | NPCs com corpo em volta de cada jogador |
| `war.enabled` | true | vilas inimigas atacam umas às outras |
| `ships.cannonBreaksBlocks` | false | bala de canhão não quebra construções |
| `debug.testPlayers` | false | **deixe false** no servidor de verdade (só para teste) |

3. Mudou a configuração? Desligue, edite o arquivo e ligue de novo.

## 3. Comandos de administrador (precisa ser operador)

| Comando | O que faz |
|---|---|
| `/lwe diag` | saúde do mod: tempo gasto por tick, NPCs, vilas |
| `/lwe diag idle` | moradores parados sem motivo ou boiando (deve ficar perto de zero) |
| `/lwe settlement info` | a vila mais perto: moradores, obras, comida, família, o que falta |
| `/lwe found near <facção>` | cria um povoado num lugar bom perto de você (`livingworld:merchant_guild` = Villagers, `livingworld:mossfang_clan` = Goblins, `livingworld:pillager_legion` = Pillagers) |
| `/lwe found now` | força uma tentativa de povoado surgir sozinho |
| `/lwe mine list` | grupos de mineração |

## 4. O que é normal

- Os NPCs só têm corpo perto de jogadores. Longe, a vila continua "no papel" (em números) e as casas aparecem quando
  alguém chega perto.
- O mod nunca força pedaços do mapa a carregar.
- Ao reiniciar, vilas, NPCs, obras, famílias e túmulos voltam como estavam (`<mundo>/data/livingworld.dat`).

## 5. Problemas conhecidos no pack (fora do Living World)

- **aetherfall_expeditions 0.1.4 travou o servidor** no teste (2026-12-14): pediu um pedaço do mapa que não estava
  carregado e o servidor ficou esperando para sempre (`ExpeditionService.prepareOrigin`). O código desse mod não está
  no repositório; vale olhar antes de pôr no servidor de verdade. No teste ele foi tirado.
- Mods só de cliente que derrubam o servidor dedicado e devem ficar **só no cliente**: Sodium (e Reese's Sodium
  Options, Sodium Dynamic Lights), Iris, Entity Model/Texture Features, Entity Culling, ImmediatelyFast, Cloudy
  Clouds, Colorwheel, Sound Physics, Mouse Tweaks, Shoulder Surfing, Simply Tooltips, Enhanced Boss Bars, Overloaded
  Armor Bar, Fast IP Ping, Particular, Essential, Konkrete, Melody e Punchy.

## 6. Tirar o mod

As construções ficam (são blocos normais). Os NPCs do mod somem e o `livingworld.dat` deixa de ser lido. Por isso,
teste primeiro num mundo separado.
