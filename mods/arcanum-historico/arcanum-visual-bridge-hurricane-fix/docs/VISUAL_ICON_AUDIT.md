# Auditoria visual de glifos e escolas do Arcanum

Data: 11/10/2026  
Projeto: Minecraft 1.21.1 NeoForge, arcanum-visual-bridge.

## Resultado resumido

- A seleção de árvores tem 19 ícones conectados a itens reais do Ars Nouveau. O renderizador usa esses itens em 19×19 px; os 19 modelos e sprites correspondentes existem no JAR local do Ars 5.13.3. Não redesenhei essas artes.
- Os dois PNGs antigos de árvore são faixas 19×57 com três estados. A tela atual desenha os itens do Ars através de SkillTreeSelectionButtonMixin, então essas faixas não são o motivo dos ícones que aparecem nessa tela.
- Há 301 talentos. Seus iconTexture apontam para 28 sprites existentes do Minecraft, reutilizados entre nós. Não há uma arte individual de Arcanum para cada talento.
- Os três glifos próprios realmente registrados — Furacão, Esfera de Vento e Estase Temporal — tinham modelos que apontavam para pena, carga de vento e relógio vanilla. Foram criados sprites próprios de 16×16 px e os modelos agora apontam para esses arquivos.
- Não encontrei modelo ou textura de grimório próprio do Arcanum. O projeto continua usando os itens e artes de grimório que o Ars fornece.
- Marca de Colapso, Furacão de Brasa e Escudo de Geada têm artes de conceito em docs/art. As duas primeiras não têm um ícone de magia registrado na cópia principal auditada; a última continua sendo proposta e não foi registrada como glifo.

## Ícones presentes e evidência

### Escolas e categorias

SkillTreeIconRenderer.java mapeia cinco categorias gerais e 14 escolas para itens de glifos Ars. SkillTreeSelectionButtonMixin.java desenha o ItemStack do registro Ars dentro do botão de 19×19 px. Conferi no JAR local-mods/ars_nouveau-1.21.1-5.13.3.jar: cada um dos 19 IDs tem modelo e PNG de textura.

| Árvore / escola | Glifo Ars usado | Cor de identidade já definida |
|---|---|---|
| Núcleo / Vida e defesa | self | violeta #B78CFF |
| Agilidade | leap | verde-água #74D8B3 |
| Armas | harm | bronze #D7B477 |
| Mana e escolas | amplify | violeta #AC83F2 |
| Controle do vento | wind_shear | ciano #91E4E9 |
| Arcano | projectile | violeta #B78CFF |
| Terra | crush | ocre #B18A5A |
| Fogo | ignite | coral #FF7048 |
| Gravidade | gravity | lavanda #8B78C8 |
| Sagrado | heal | dourado #FFE27A |
| Gelo | freeze | ciano-gelo #76D9F4 |
| Eletricidade | lightning | amarelo #FFE34F |
| Natureza | grow | verde #78D46E |
| Necromancia | summon_undead | malva #9D83C4 |
| Invocação | summon_vex | jade #6FB8A2 |
| Temporal | delay | âmbar #D6B06A |
| Vazio | wither | violeta #9674C8 |
| Água | conjure_water | azul #579EED |
| Vento | gust | menta #9FE6D1 |

O catálogo confirma presença de sprites, mas esta auditoria não fez uma captura da tela dentro do Minecraft. Portanto, não registro validação visual em jogo.

### Talentos e grimórios

Os 301 arquivos em data/arcanum_visual_bridge/skills apontam para 28 texturas vanilla, como livro encantado para descobertas, pena para vento, gelo azul para gelo, itens de combate e ingredientes para as demais linhas. Os fundos de raridade vêm da árvore original do Passive Skill Tree. É uma identidade visual funcional e legível, mas repetida; não substituí imagens que já carregam significado mecânico.

Em assets/arcanum_visual_bridge, antes desta entrega, só havia os dois PNGs de árvore e textures/item/debug_compass.png. Não havia arte de livro/grimório pertencente ao Arcanum.

### Glifos próprios do Arcanum

| ID registrado | Nome ao jogador | Escola / sentido | Situação anterior |
|---|---|---|---|
| arcanum_visual_bridge:glyph_hurricane | Furacão | Vento giratório sustentado | Modelo usava minecraft:item/feather |
| arcanum_visual_bridge:glyph_wind_ward | Esfera de Vento | Barreira esférica de vento | Modelo usava minecraft:item/wind_charge |
| arcanum_visual_bridge:glyph_temporal_stasis | Estase Temporal | Cristal suspenso no tempo | Modelo usava minecraft:item/clock_00 |

Os registros estão em common/spell/BridgeSpells.java. glyph_blood_magic e glyph_poison_magic aparecem apenas como pontos de extensão semânticos em GlyphSemantics.java; não são registros de glifos e não receberam arte.

## Referências visuais inspecionadas

As fontes foram consultadas nas pastas extraídas e os oito ZIPs fornecidos foram conferidos sem extrair por cima de diretórios existentes. As artes serviram como estudo de silhueta e ação; nenhuma textura original foi copiada para o Arcanum.

| Família | Fonte verificada | Uso como referência |
|---|---|---|
| Marca, peso e impacto descendente | Ars EffectCrush.java e textures/item/crush.png; Iron’s SpectralHammer.java, SpectralHammerModel.java, SpectralHammerRenderer.java e textures/gui/spell_icons/spectral_hammer.png | Peso suspenso, eixo vertical e alvo no chão; sustenta a ficha de Marca de Colapso sem transformar a magia em chama. |
| Feixe | Iron’s LightningLanceSpell.java, SunbeamSpell.java e textures/entity/electric_beams/solid.png | Traço estreito e direcional; ajuda a diferenciar feixe de projétil. |
| Escudo e campo sustentado | Iron’s ShieldSpell.java, AbstractShieldEntity.java e ClientShieldHelper.java; Arcanum EffectWindWard.java | Contorno contínuo e centro protegido, sem uma esfera luminosa genérica. |
| Vórtice e vento | Arcanum EffectHurricane.java, TornadoController.java e assets/arcanum_visual_bridge/particles/vortex_cloud.json; ZIP de Simulated Project com GustParticle.java e HotAirEmberParticle.java | Uma única espiral de vento; fogo funciona como detalhe integrado ao mesmo corpo. |
| Gelo | Ars EffectFreeze.java e EffectColdSnap.java; Iron’s BlizzardAoe.java; Ice and Fire textures/particle/dragon_frost_0.png e dragon_frost_1.png | Silhueta cristalina, partículas frias e rachaduras legíveis. |
| Invocação e criatura | Iron’s WispModel.java e FireflySwarmSpell.java; Ice and Fire PixieModel.java | Forma da criatura deve aparecer no símbolo quando a magia invoca uma criatura. |
| Tempo | Ars EffectDelay.java e EffectRewind.java; IDs opcionais consultados pelo Arcanum em EffectTemporalStasis.java | A linguagem local usa âmbar e cristal suspenso. Não achei código-fonte ou JAR separado de Chronomancy nas referências e arquivos fornecidos, então não atribuo aparência a uma textura Chronomancy não verificada. |

A busca local confirma os caminhos de Chronomancy que o bridge consulta quando o mod está carregado, mas não confirma que esses recursos estejam instalados no perfil. As referências disponíveis não incluem o código-fonte de Chronomancy.

## Arquivos criados e integração

| Arquivo | ID / nome | Significado | Status |
|---|---|---|---|
| src/main/resources/assets/arcanum_visual_bridge/textures/item/glyph_hurricane.png | arcanum_visual_bridge:glyph_hurricane · Furacão · vento | Espiral de vento branco, ciano e azul-ardósia | Glifo registrado; 16×16 RGBA |
| src/main/resources/assets/arcanum_visual_bridge/textures/item/glyph_wind_ward.png | arcanum_visual_bridge:glyph_wind_ward · Esfera de Vento · vento | Anel de correntes que envolve um centro aberto | Glifo registrado; 16×16 RGBA |
| src/main/resources/assets/arcanum_visual_bridge/textures/item/glyph_temporal_stasis.png | arcanum_visual_bridge:glyph_temporal_stasis · Estase Temporal · temporal | Ampulheta de bronze com cristal imóvel | Glifo registrado; 16×16 RGBA |
| docs/art/concepts/spell_crush_action.png | Marca de Colapso · Projétil + Esmagar; a chave spell_crush_<mask> está em desenvolvimento na conversa de mecânicas, mas não no catálogo da cópia principal | Massa de ferro descendo até uma marca violeta | Conceito de ação, não substitui o ícone do glifo Ars |
| docs/art/concepts/spell_hurricane_fire.png | Furacão de Brasa · Furacão + Incendiar; a chave spell_hurricane_<mask> está em desenvolvimento na conversa de visuais, mas não no catálogo da cópia principal | A mesma espiral de vento, com brasas incrustadas nas faixas | Conceito de ação, sem bola de fogo separada |
| docs/art/proposals/proposal_ice_ward.png | Proposta Escudo de Geada · Si Mesmo + núcleo de Proteção + Congelar | Quatro placas cristalinas em órbita com rachaduras | Proposta visual aguardando aprovação; não cria glifo nem magia |

Os três modelos dos itens próprios agora usam as texturas do namespace Arcanum: models/item/glyph_hurricane.json, glyph_wind_ward.json e glyph_temporal_stasis.json. Isso não altera mecânica, registro, mana ou dano. Nenhum arquivo original de Ars, Iron’s, Ice and Fire, Sable ou outro mod foi modificado.

## Linguagem visual e paleta

As árvores existentes mantêm os sprites reais do Ars e a paleta já aplicada por SkillTreeIconRenderer; não receberam substitutos.

- **Vento / Furacão:** marfim e ciano sobre sombra azul-ardósia; faixas curvas e ponta estreita para preservar a leitura de vórtice.
- **Vento / Esfera de Vento:** jade e ciano claro com contorno teal; círculo incompleto em movimento, com o centro vazio visível.
- **Temporal / Estase Temporal:** bronze e âmbar contrastados com cristal azul; a ampulheta e a pedra imóvel indicam suspensão, não velocidade.
- **Marca de Colapso:** ferro carvão, aço claro e marca violeta; a composição é vertical e sem fogo.
- **Furacão de Brasa:** vento cinza-azulado com partículas vermelho-alaranjadas dentro das mesmas faixas.
- **Escudo de Geada (proposta):** placas ciano e brancas, sombra azul-aço e fraturas; arte isolada para revisão.

## Direção usada para gerar e finalizar

Conjunto de prompts: ícone único e quadrado, pixel art de fantasia sombria, fundo transparente, formas de alto contraste reconhecíveis a 16–19 px, sem texto, sem borda, sem fotografia, sem halo, sem desfoque ou gradiente. As variações pediram (1) um vórtice branco-ciano, (2) uma barreira de vento em anel, (3) ampulheta de bronze com cristal suspenso, (4) massa pesada caindo sobre marca, (5) o mesmo furacão com brasas integradas e (6) placas de gelo rachadas em órbita como proposta. As imagens foram reduzidas e finalizadas em pixel art 16×16; os conceitos de magia e a proposta ficam fora de assets.

A folha ampliada de revisão está em docs/art/arcanum_icon_contact_sheet.png. A proposta do Escudo de Geada permanece separada e não deve ser interpretada como aprovação mecânica.

## Limites desta auditoria

A auditoria confirmou modelos, IDs, texturas e o caminho de renderização em código/JAR local. Não executou Minecraft nem testes automatizados, não alterou o perfil Minezinho e não valida a aparência dos novos sprites em jogo.

## Fechamento da integração dos ícones — 11/10/2026

Conferi novamente o projeto principal e o checkout isolado `D:\ALTERAÇÕES DE MODS\mine magic\arcanum-visual-bridge-visual-review`. Os três PNGs estão nas duas cópias e seus hashes SHA-256 coincidem. Os modelos do checkout isolado agora apontam aos sprites próprios; a pendência anterior de referências vanilla foi resolvida.

| Modelo | `textures.layer0` confirmado nas duas cópias |
|---|---|
| `models/item/glyph_hurricane.json` | `arcanum_visual_bridge:item/glyph_hurricane` |
| `models/item/glyph_wind_ward.json` | `arcanum_visual_bridge:item/glyph_wind_ward` |
| `models/item/glyph_temporal_stasis.json` | `arcanum_visual_bridge:item/glyph_temporal_stasis` |

Os seis arquivos PNG conferidos (três por checkout) são 16×16, RGBA de 8 bits por canal, com os quatro cantos transparentes e alpha limitado a 0/255. A contagem de pixels transparentes/opacos é 151/105 para Furacão, 106/150 para Esfera de Vento e 124/132 para Estase Temporal. Não foram encontrados problemas de formato, transparência ou referência nesta conferência.

Este fechamento confirma a integração nos arquivos-fonte. Não confirma que um JAR já compilado ou o perfil Minezinho contenha as novas artes, nem representa validação visual dentro do Minecraft.

O Set04 de Geomancia de Fratura permanece em fila. Consultei a ficha revisada `D:\ALTERAÇÕES DE MODS\mine magic\design-arcanum\SET04_REVISADO.md`, que substitui o briefing de três ícones por seis: Fundação / Grounding (`glyph_grounding`), Fratura / Fault (`glyph_fault`), Erguimento / Uplift (`glyph_uplift`), Ruptura / Fracture (`glyph_fracture`), Espinhos de Pedra / Stone Spires (`glyph_stone_spires`) e Bastião / Bastion (`glyph_bastion`). Todos os IDs são propostas. A produção depende do fechamento do Set01 e da liberação explícita do pacote pelo chat de design; nenhuma arte do Set04 foi criada nesta auditoria.

