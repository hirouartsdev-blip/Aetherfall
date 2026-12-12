# 06 — Estruturas prontas e naves do Create Aeronautics (para aprovação)

**Nada aqui foi integrado.** Isto é um catálogo para você escolher. As prévias foram renderizadas por mim a partir dos arquivos `.nbt` que **já estão dentro do seu pack** ou do próprio Minecraft. Nenhum arquivo externo foi baixado sem autorização.

## Direção definida por você

- As construções das civilizações são **estruturas prontas feitas de blocos** (`.nbt`, `.schem` ou `.litematic`), e **não** modelos 3D.
- Os NPCs **constroem coletando recursos de verdade**, com inventário individual e o estoque da sociedade (doc 02, seção 5.0). A lista de materiais de cada estrutura já é extraída automaticamente: veja a coluna "Principais materiais" e o `catalog.json`.
- As **naves são construções do Create Aeronautics.** Os dois barcos decorativos do Create Structures Arise foram **descartados**, como você pediu.
- Os kits 3D CC0 (Kenney, Quaternius, KayKit) ficam, no máximo, como **referência de estilo**.

## Fontes e licenças

| Fonte | Autor | Licença | Uso comercial | Modificação | Situação |
|---|---|---|---|---|---|
| [Create: Structures Arise](https://modrinth.com/mod/create-structures-arise) | SmartStreamLabs | **MIT** (no jar) | Sim | Sim, mantendo o aviso | Já no pack |
| [Moog's Voyager Structures](https://modrinth.com/mod/moogs-voyager-structures) | FinnDog (construções: Phantax) | **LGPL-3.0** no jar e **MIT** no Modrinth (divergência) | Sim | Sim, mas alterações nos arquivos ficam LGPL | Já no pack |
| Estruturas vanilla (vilas, posto Pillager) | Mojang | Parte do jogo | Uso no jogo | Referenciamos o arquivo do próprio jogo, sem redistribuir | No Minecraft |
| [Creat Aeronautics Structures](https://modrinth.com/mod/creat-aeronautics-structures) (**naves do Create Aeronautics**) | Pael1as | **MIT** | Sim | Sim | Fora do pack. Baixado para análise depois da sua aprovação da aeronave azul |
| [Create Aeronautics Discovery](https://modrinth.com/mod/create-aeronautics-discovery) | Corvinoo | All Rights Reserved (código público no GitHub) | — | Não | Só referência técnica |
| [createmod.com](https://createmod.com/mods/aeronautics) (naves de jogadores) | Vários | Conteúdo de usuários, **sem licença aberta** | Pedir ao autor | Pedir ao autor | O site bloqueia acesso automatizado (Cloudflare). Você pode navegar e escolher, e aí pedimos permissão a cada autor. |
| Planet Minecraft | Vários | Por criador; sem licença declarada = sem permissão | Pedir ao autor | Pedir ao autor | Idem |
| CTOV, Towns and Towers | ChoiceTheorem, Towns&Towers | **CC BY-NC-ND 4.0** | — | **Não** (sem derivadas) | Só podem ser "adotadas" no mundo, nunca copiadas |
| Dungeons Arise, Farmer's Structures, Create Sky Village | Vários | All Rights Reserved | — | Não | Só referência |

## Naves do Create Aeronautics: Creat Aeronautics Structures (MIT)

- Versão 1.1.0-Beta-3.1 (`cr_aero_structures.jar`), para NeoForge 1.21.1. Declara Create `[6.0.9, 6.0.10]` e Aeronautics `[1.1.3,)`, compatíveis com o pack.
- **Todos os IDs de bloco das 12 estruturas existem no Aeronautics 1.3.3 do pack** (verificado contra os blockstates dos jars).

| Estrutura | Tamanho | Blocos | Uso proposto | Situação |
|---|---|---|---|---|
| `airship` | 27×19×12 | 1.018 | Batedor/Corsário Villager ou Humano | **Aprovada** |
| `pillager_airship` | 17×25×34 | 1.345 | Corsário Pillager | **Aprovada** |
| `airballoon` | 9×17×9 | 318 | Batedor e transporte leve | **Aprovada** |
| `pillager_airballoon` | 10×20×17 | 350 | Batedor Pillager | **Aprovada** |
| `plane` | 21×8×25 | 219 | Batedor rápido | Reprovada |
| `crash_airship`, `crash_pillager_airship`, `crash_airballoon`, `crash_plane` | — | 137–496 | Destroços após queda | **Aprovados** (o do avião fica sem uso) |
| `engineering_house` | 26×37×19 | 2.248 | Oficina e hangar de engenharia | Reprovada |
| `boat` | 4×5×9 | 27 | — | Fora do plano (barco simples, sem peças do Aeronautics) |

### Aeronave aprovada (`airship.nbt`)

- **Sustentação:** 550 blocos de envelope (light blue, cyan e blue) mais 1 queimador ajustável.
- **Propulsão:** 1 motor portátil e 1 hélice giroscópica, com eixos, engrenagens e caixas de câmbio do Create.
- **Controle:** timão (`simulated:steering_wheel`), alavanca de aceleração, câmbio direcional, swivel bearing e assento do piloto. Essas são as estações para a tripulação NPC (doc 05).
- **Principais materiais** (o que a civilização precisa coletar ou fabricar): 374 envelope azul-claro, 90 envelope ciano, 84 envelope azul, 98 tábuas e 84 escadas de abeto, 39 alçapões de abeto, 30 tábuas de bétula, 20 correntes, 17 eixos e 7 engrenagens do Create, 13 lanternas e 10 blocos de esmeralda.

## Estruturas em blocos (prévias renderizadas)

### Casas

Uso proposto: Moradia (conta para população e para o crescimento estilo Terraria).

| ID | Nome | Fonte | Tamanho (X×Y×Z) | Blocos | Principais materiais |
|---|---|---|---|---|---|
| `csa_house` | Create Arise House | Create: Structures Arise | 19×17×24 | 1381 | spruce planks 318, polished cut andesite 206, spruce log 150, spruce stairs 141 |
| `csa_smart_house` | Smart House | Create: Structures Arise | 19×19×23 | 1908 | spruce planks 318, dirt 220, grass block 217, polished cut andesite 209 |
| `csa_house_gp` | Create House GP | Create: Structures Arise | 22×17×19 | 1383 | spruce planks 318, polished cut andesite 209, spruce log 150, spruce stairs 141 |
| `csa_dead_lord` | Dead Lord's House | Create: Structures Arise | 13×12×13 | 647 | netherrack 168, polished blackstone bricks 84, basalt 82, copycat panel 45 |
| `mvs_house` | House | Moog's Voyager Structures | 20×17×20 | 1308 | spruce slab 250, oak planks 242, stripped spruce log 225, spruce stairs 186 |
| `mvs_tall_house` | Tall House | Moog's Voyager Structures | 19×21×26 | 1825 | dark oak stairs 300, stripped dark oak wood 223, calcite 204, dark oak slab 170 |
| `mvs_deepslate_house` | Deepslate House | Moog's Voyager Structures | 22×15×21 | 1529 | deepslate bricks 274, dark prismarine stairs 246, dark oak stairs 195, dark oak slab 162 |
| `mvs_swamp_house` | Small Swamp House | Moog's Voyager Structures | 10×11×9 | 418 | spruce slab 67, vine 55, oak leaves 48, grass block 47 |
| `mvs_desert_house` | Desert House | Moog's Voyager Structures | 10×8×12 | 362 | oak planks 59, hay block 40, spruce stairs 40, oak trapdoor 22 |
| `van_small_house` | Plains Small House 1 | Minecraft (Mojang) | 7×7×7 | 151 | oak stairs 49, cobblestone 43, oak planks 33, stripped oak log 16 |
| `van_medium_house` | Plains Medium House 1 | Minecraft (Mojang) | 13×8×11 | 527 | oak planks 156, oak stairs 121, cobblestone 93, dirt 90 |
| `van_big_house` | Plains Big House 1 | Minecraft (Mojang) | 7×11×11 | 335 | oak planks 148, cobblestone 74, oak log 57, dirt 23 |
| `van_taiga_house` | Taiga Medium House 1 | Minecraft (Mojang) | 8×11×7 | 282 | dirt 58, spruce log 57, spruce planks 37, grass block 36 |

### Produção

Uso proposto: Prédio de produção na economia (comida, ferramentas, animais, armas).

| ID | Nome | Fonte | Tamanho (X×Y×Z) | Blocos | Principais materiais |
|---|---|---|---|---|---|
| `csa_windmill` | Windmill Structure | Create: Structures Arise | 22×37×17 | 1671 | dark oak fence 330, dark oak planks 249, oak log 160, polished diorite 135 |
| `csa_windmill2` | Create Arise Windmill | Create: Structures Arise | 27×36×18 | 1680 | dark oak fence 334, dark oak planks 249, oak log 160, polished diorite 135 |
| `csa_crane` | Create Arise Crane | Create: Structures Arise | 28×9×12 | 263 | stripped spruce log 41, spruce stairs 38, spruce trapdoor 30, tuff 26 |
| `csa_station` | Train Station | Create: Structures Arise | 20×10×17 | 1026 | polished cut tuff 255, polished cut tuff slab 209, polished cut tuff stairs 164, metal girder 134 |
| `mvs_barn` | Barn | Moog's Voyager Structures | 15×10×18 | 891 | spruce slab 178, oak planks 109, spruce trapdoor 99, spruce stairs 96 |
| `van_weaponsmith` | Plains Weaponsmith | Minecraft (Mojang) | 9×8×11 | 349 | cobblestone 160, oak stairs 64, oak planks 43, oak log 38 |
| `van_armorer` | Taiga Armorer House | Minecraft (Mojang) | 10×7×7 | 184 | spruce log 69, cobblestone 61, dirt 25, spruce planks 10 |
| `van_stable` | Plains Stable | Minecraft (Mojang) | 9×7×16 | 335 | cobblestone 86, oak stairs 80, grass block 65, dirt 31 |
| `van_farm` | Plains Large Farm | Minecraft (Mojang) | 13×6×9 | 172 | farmland 54, wheat 54, oak log 46, water 14 |
| `van_fisher` | Plains Fisher Cottage | Minecraft (Mojang) | 11×9×10 | 321 | dirt 103, cobblestone 51, oak stairs 51, oak log 32 |

### Comércio e caravanas

Uso proposto: Mercado e decoração de caravanas e acampamentos de comerciantes.

| ID | Nome | Fonte | Tamanho (X×Y×Z) | Blocos | Principais materiais |
|---|---|---|---|---|---|
| `mvs_stall` | Red Stall | Moog's Voyager Structures | 7×9×7 | 159 | oak fence 22, stripped oak wood 18, oak stairs 18, red wool 12 |
| `mvs_large_cart` | Large Cart 1 | Moog's Voyager Structures | 9×8×11 | 192 | white wool 44, spruce trapdoor 26, spruce fence 22, quartz slab 18 |
| `mvs_large_cart2` | Large Cart 2 | Moog's Voyager Structures | 9×8×7 | 170 | white wool 44, oak trapdoor 26, oak fence 22, quartz slab 16 |

### Torres e castelos

Uso proposto: Vigia, defesa e sede de governo; as versões em ruína servem de estado "destruído".

| ID | Nome | Fonte | Tamanho (X×Y×Z) | Blocos | Principais materiais |
|---|---|---|---|---|---|
| `csa_crimsite_tower` | Crimsite Tower | Create: Structures Arise | 18×25×15 | 1671 | polished cut asurine 342, waxed copper tiles 279, polished cut crimsite 202, asurine pillar 163 |
| `csa_castle` | Darkest Castle | Create: Structures Arise | 45×26×51 | 11854 | polished blackstone bricks 3509, netherrack 1106, copycat panel 1082, polished blackstone brick slab 974 |
| `csa_ruined_castle` | Ruined Castle (destruído) | Create: Structures Arise | 22×17×21 | 897 | grass block 260, cobblestone 52, coarse dirt 51, dirt 50 |
| `csa_ochrum` | Tower of Ochrum | Create: Structures Arise | 25×175×26 | 70925 | cut ochrum bricks 34739, ochrum 15963, layered ochrum 15859, stone brick wall 1148 |
| `csa_sky_village` | Mini Sky Village | Create: Structures Arise | 28×35×49 | 3063 | stone 1143, polished cut tuff 436, deepslate pillar 238, cut andesite bricks 202 |
| `mvs_diorite_tower` | Diorite Tower | Moog's Voyager Structures | 19×24×19 | 2088 | calcite 328, spruce slab 310, cobblestone 305, stripped spruce wood 207 |
| `mvs_cartographer` | Cartographer Tower (base) | Moog's Voyager Structures | 22×48×21 | 2544 | oak log 640, stone bricks 596, cobblestone 168, blue concrete 160 |

### Infraestrutura

Uso proposto: Água, conhecimento e religião (requisitos de evolução do assentamento).

| ID | Nome | Fonte | Tamanho (X×Y×Z) | Blocos | Principais materiais |
|---|---|---|---|---|---|
| `mvs_well` | Oak Well | Moog's Voyager Structures | 5×7×5 | 51 | oak wood 8, oak button 8, cobblestone wall 5, oak planks 4 |
| `mvs_spruce_well` | Spruce Well | Moog's Voyager Structures | 5×7×5 | 51 | spruce wood 8, spruce button 8, coarse dirt 4, spruce planks 4 |
| `van_library` | Plains Library | Minecraft (Mojang) | 11×10×17 | 630 | oak planks 212, oak stairs 160, cobblestone 126, oak log 88 |
| `van_temple` | Plains Temple | Minecraft (Mojang) | 11×7×7 | 258 | oak stairs 78, white terracotta 57, oak planks 44, oak log 40 |

### Militar Pillager

Uso proposto: Fortaleza Pillager: vigia, alojamento e prisão.

| ID | Nome | Fonte | Tamanho (X×Y×Z) | Blocos | Principais materiais |
|---|---|---|---|---|---|
| `van_watchtower` | Pillager Watchtower | Minecraft (Mojang) | 15×21×15 | 1155 | dark oak planks 347, birch planks 290, cobblestone 207, dark oak log 144 |
| `van_tent` | Pillager Tent | Minecraft (Mojang) | 6×4×7 | 31 | white wool 20, dark oak fence 10, crafting table 1 |
| `van_cage` | Pillager Cage | Minecraft (Mojang) | 7×4×7 | 48 | dark oak fence 24, dark oak log 12, dark oak stairs 8, dark oak slab 4 |

## Dificuldades gerais de integração

- **Escala e estilo:** as fontes têm estilos diferentes. O planejador urbano agrupa por "cultura" (Villager, Humano, Goblin/Ogro, Pillager) para a cidade não virar uma colcha de retalhos.
- **Blocos especiais:** jigsaw, marcadores de dados e baús com loot precisam ser removidos ou trocados na adaptação.
- **Terreno:** as estruturas precisam de fundação automática (preencher abaixo e limpar acima) aplicada pelo construtor.
- **Estados de dano:** para mostrar destruição, geramos versões "danificadas" removendo blocos por padrão de dano, ou usamos as versões em ruína que já existem (como o `csa_ruined_castle`).
- **Licenças com aviso:** o MIT e o LGPL exigem manter o aviso de licença. Os arquivos adaptados ficam numa pasta própria com o crédito ao autor.
