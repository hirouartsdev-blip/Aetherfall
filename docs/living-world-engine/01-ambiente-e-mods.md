# 01 — Ambiente Aetherfall e mods relevantes (verificado)

## Método

Toda informação marcada como **verificada** veio da leitura direta dos jars que o pack distribui.

- Os jars foram obtidos pelas fontes do `launcher-go/manifest.json` (CDN do Modrinth ou leitura por faixa do zip do Drive), com o SHA-1 de cada um conferido contra o manifest.
- As classes foram inspecionadas com `javap`, e as licenças foram lidas no `neoforge.mods.toml` e no `LICENSE` de cada jar.
- Informações vindas da web estão marcadas como **(web)** e trazem a fonte.

## Base

| Item | Valor | Origem |
|---|---|---|
| Minecraft | 1.21.1 | manifest |
| Loader | NeoForge | manifest |
| Versão do NeoForge no servidor | **21.1.268** | `launcher-go/mcprofile.go` e notas do projeto |
| Versão na especificação | 21.1.259 | sua especificação |
| Última 21.1.x no Maven oficial | 21.1.268 | maven.neoforged.net |
| Java | 21 | exigido pelo 1.21.1 e disponível no ambiente de testes |
| ModDevGradle (build) | 2.0.150 (mais recente) | maven.neoforged.net |
| Mods no pack | 248 | manifest |

**Restrições mínimas impostas pelos mods:** o Sable exige NeoForge ≥ 21.1.228 e o Aeronautics exige ≥ 21.1.247. As duas versões (259 e 268) atendem.

## Mods que importam para o projeto

### Física e aeronaves

| Mod | Versão | Licença (verificada) | O que importa |
|---|---|---|---|
| Sable | 2.0.6 (a mais recente) | **PolyForm Shield 1.0.0** | Motor de física. Podemos depender dele, desde que não façamos um produto concorrente. |
| Create Aeronautics (bundled) | 1.3.3 (a mais recente) | Código **MIT**, assets **All Rights Reserved** | Três módulos: `aeronautics`, `simulated` e `offroad`. Podemos usar os blocos dele no jogo, mas **não** copiar modelos ou texturas. |
| Create | 6.0.10 | MIT (código) | O Sable exige `[6.0.10, 6.1.0)`. |
| Distant Horizons | 3.3.4-cubic.27 | LGPL | Tem a API de render customizado (ver o doc 07). |

Os blocos do Aeronautics e do Simulated foram verificados pelos arquivos de idioma de cada jar:

- **Sustentação e propulsão:** Propeller Bearing, Gyroscopic Propeller Bearing, Wooden/Andesite/Smart Propeller, Hot Air Burner, Hot Air Envelope (16 cores), Steam Vent, Levitite, Portable Engine.
- **Controle:** Steering Wheel, Throttle Lever, Navigation Table, Altitude Sensor, Velocity Sensor, Gimbal Sensor, Optical/Laser Sensor, Linked Typewriter.
- **Estrutura:** Physics Assembler, Docking Connector, Rope Winch/Connector, Swivel Bearing, Spring, Merging Glue, Redstone Magnet.
- **Armas:** **apenas o Mounted Potato Cannon.**

### Magia

| Mod | Versão | Licença | O que importa |
|---|---|---|---|
| Iron's Spells 'n Spellbooks | 3.16.3 | **All Rights Reserved** | Tem uma API para mobs conjuradores: `AbstractSpellCastingMob` (`PathfinderMob` + `GeoEntity` + `IMagicEntity`) com `initiateCastSpell(spell, nível)`, `getMagicData()`, `cancelCast()` e `WizardAttackGoal`. Dá para usar pela API, mas não copiar código. |
| aetherfall-mana-economy | 0.1.0 (seu) | ARR Aetherfall | "Economia de mana em tempo real e offline", candidata natural a integrar com o Arcane System. |
| arcane-ward, arcanum | — | — | Dependências da economia de mana. |

### Criaturas que já existem no pack

| Mod | Licença | Entidades relevantes | Observação |
|---|---|---|---|
| Kings and Monsters 2.1.0 | **All Rights Reserved** | Ogre Grunt, Brute, Archer, Spear, Guard, Mage, Merchant, Trapper, King, Plague Ogre | Já tem **sistema próprio** de tributos, escalada de patrulhas e postos de Ogros. Pode conflitar com a nossa simulação. |
| Goblin Traders 1.11.2 | **MIT** | Goblin Trader, Vein Goblin Trader | Só comerciantes, sem sociedade. |
| Ice and Fire CE | — | Troll, Cyclops, Dread Knight | Ameaças. |
| Iron's Spells | ARR | Magehunter Vindicator, Ancient Knight | — |

### IA, modelos e outras bases presentes

| Mod | Licença | Uso possível |
|---|---|---|
| SmartBrainLib 1.16.11 | MPL-2.0 | IA baseada em Brain, com sensores de frequência configurável. Recomendado. |
| GeckoLib 4.9.3 | MIT | Modelos e animações das nossas entidades. |
| Player Animation Lib, Pehkui | — | Opcionais. |
| CTOV 3.6.3 | **CC BY-NC-ND 4.0** | Gera vilas e postos Pillager. **Não copiar estruturas.** Podemos *adotar* essas vilas no jogo como assentamentos. |
| Sky Villages, Create Sky Village | ARR | Vilas no céu, que também podem ser adotadas. |
| Smarter Farmers | Supplementaries Team License | Aldeões fazendeiros mais inteligentes. Verificar a interação com as nossas rotinas. |

### Mods da casa (Aetherfall)

`aethergolems` (que já usa o Sable), `aetherfall-expeditions`, `aetherfall-mana-economy`, `aetherfall-fairy-remaster`, `aetherfall-impact-balance`, `aetherfall-pack-fixes` e `minezinhodragons`.

O padrão observado neles é: pacote `dev.aetherfall.*`, licença "All rights reserved (Aetherfall)", dependências opcionais declaradas no `neoforge.mods.toml` e textos em `pt_br` e `en_us`. **Vamos seguir o mesmo padrão.**

## Uso real da API do Sable em produção (mod `aethergolems`)

Chamadas extraídas do bytecode do mod da casa. Isso prova que esses métodos existem e funcionam na versão do pack:

- `ServerSubLevelContainer.allocateNewSubLevel`, `getSubLevel`, `getAllSubLevels`, `removeSubLevel` e `physicsSystem`.
- `ServerSubLevel.logicalPose`, `getPlot`, `getMassTracker`, `markRemoved`, `isRemoved` e `getUniqueId`.
- `LevelPlot.getEmbeddedLevelAccessor` e `EmbeddedPlotLevelAccessor.setBlock`, para colocar blocos dentro da nave.
- `RigidBodyHandle.addLinearAndAngularVelocity`, `getLinearVelocity` e `getAngularVelocity`.
- `PhysicsPipeline.addConstraint` e `teleport`, mais `FreeConstraintHandle.setContactsEnabled`.
- O evento `ForgeSablePrePhysicsTickEvent`.

A API pública completa do Sable 2.0.6 está detalhada no [doc 05](05-aeronaves-sable.md).

## Millénaire

**(web)**

- O Millénaire não está no pack.
- Para 1.21.1 existem:
  - um [porte comunitário (gblfxt/Millenaire-rewrite-1.21.1)](https://github.com/gblfxt/Millenaire-rewrite-1.21.1), em 0.3.0-alpha, com o sistema de construção marcado como 15% concluído;
  - menção de um porte do autor original, Kinniken, em beta dentro do modpack [Millenaire Magics](https://www.curseforge.com/minecraft/modpacks/millenaire-magics), sem página de lançamento estável encontrada.
- **Não há uma API estável para controle externo.** Depender dele travaria o projeto num porte instável.

O que vale como referência de design:
- Cada aldeão é um registro persistente, separado da entidade.
- Projetos de construção por cultura, com evolução em níveis.
- Comércio entre vilas.
- Reputação por vila.

**Recomendação:** referência de design apenas. Não instalar e não integrar.

## MineColonies

**(web)**

- Tem linha ativa para 1.21.1 NeoForge, por exemplo `minecolonies-1.1.1269-1.21.1` (fev/2026) e builds 1.1.13xx com javadoc publicado.
- A licença é **GPL-3.0** ([Modrinth](https://modrinth.com/mod/minecolonies) e [CurseForge](https://www.curseforge.com/minecraft/mc-mods/minecolonies)).
- Já existe um addon que integra o Iron's Spells ([MineColonies Mages](https://www.curseforge.com/minecraft/mc-mods/minecolonies-mages-ironspells-integration)).

Benefícios:
- É um sistema maduro de colônias controladas pelo jogador (trabalhadores, profissões, construções por schematic, defesa e requisições de recursos).

Limitações e riscos:
- É pesado (centenas de construções e IA própria).
- Tem a sua própria noção de colônia, que **não** combina com civilizações independentes do jogador.
- Copiar qualquer código obriga o nosso mod a ser GPL.
- Teria que entrar no pack, com mais carga para o servidor.

**Recomendação:** não depender dele.
- A mecânica "estilo Terraria" (preparar casas para receber moradores) é simples de implementar no nosso núcleo e fica coerente com a memória e a economia.
- Uma compatibilidade opcional ("colônia do jogador vista como um assentamento") pode ser avaliada depois, se você quiser instalar o MineColonies.

## Guard Villagers e Create Big Cannons (fora do pack)

| Mod | 1.21.1 NeoForge | Licença | Observação |
|---|---|---|---|
| Guard Villagers | 2.4.13 (dez/2026) | Customizada | Prefiro implementar os guardas no nosso mod (D7). |
| Create Big Cannons | 5.11.7 | Licença própria do CBC | **(web)** Suporta Sable e Aeronautics desde a 5.11.4, que corrigiu os canhões se soltando da montagem em objetos físicos ([changelog no Modrinth](https://modrinth.com/mod/create-big-cannons/version/5.11.4?dep=1)). Os addons [Aero Cannons](https://www.curseforge.com/minecraft/mc-mods/aero-cannons) e [Colossal Cannons](https://www.curseforge.com/minecraft/mc-mods/create-colossal-cannons) focam em combate naval aéreo. |
