# Catálogo visual por ação — Arcanum Visual Bridge

Auditoria para Minecraft 1.21.1, Ars Nouveau 5.13.3, Iron’s Spells ’n Spellbooks 1.21.1-3.16.3 e Chronomancy 1.0.3. O inventário de caminhos/IDs de recursos fica em [`catalogs/visual-assets-1.21.1.json`](catalogs/visual-assets-1.21.1.json); ele lista nomes, não copia artes, modelos, animações ou definições dos JARs.

## Como interpretar uma receita Ars

O Ars tem cinco formas oficiais nesta fonte. A forma decide onde e como os efeitos são resolvidos; cada efeito decide a intenção; elementos só mudam a aparência/qualidade dessa intenção. Modificadores consecutivos pertencem ao glifo imediatamente anterior. Isso impede que `Dividir` ligado a Projétil, por exemplo, seja interpretado como aumento do impacto de Incendiar.

| Forma Ars | Entrega observada na fonte | Consequência visual apropriada |
| --- | --- | --- |
| `ars_nouveau:glyph_projectile` / `MethodProjectile` | Cria uma ou mais entidades Ars que avançam e resolvem ao atingir bloco/alvo. `Split`, `Pierce`, `Accelerate`, `Decelerate` e `Sensitive` modificam essa entrega. | Só aqui um projétil é a silhueta principal. Fogo com `Ignite` pode ser uma bola de fogo; ações fortes como Hurricane/Crush substituem a silhueta. |
| `ars_nouveau:glyph_touch` / `MethodTouch` | Resolve imediatamente no bloco/entidade mirado; não cria uma viagem de projétil. `Sensitive` pode mirar ar/fluidos. | Contato, feixe curto, marca, golpe ou impacto no próprio alvo. Sem modelo voador atravessando a cena. |
| `ars_nouveau:glyph_self` / `MethodSelf` | Resolve no conjurador, inclusive nos caminhos de uso sobre bloco/alvo. | Aura, proteção, pulsos centrados no corpo ou mudança de estado visual. |
| `ars_nouveau:glyph_underfoot` / `MethodUnderfoot` | Resolve sob o conjurador ou no veículo/entidade imediatamente abaixo. | Marca no chão, círculo de área ou onda rente ao solo. |
| `ars_nouveau:glyph_pantomime` / `MethodPantomime` | Resolve em ponto curto à frente, a cerca de 2–3 blocos, com deslocamento influenciado por `Amplify`/`Dampen`. | Selo ou pequena área colocada à frente; não é um projétil de alcance longo. |

O bridge usa IDs de registro exatos e fecha a interpretação quando a associação não é conhecida. O conjunto de metadados abaixo documenta as escolas cobertas por `GlyphSemantics`; ele não afirma que cada magia Ars tenha já um renderizador dedicado.

| Escola visual | Glifos Ars com metadados atuais | Direção de cor/partículas |
| --- | --- | --- |
| Fogo | `ignite`, `flare`, `smelt`, `firework` | Faísca, chama e fumaça; `Ignite` em Projétil é a associação de Fireball implementada. |
| Gelo | `freeze`, `cold_snap` | Cristal, neve e estilhaço; uma rajada/estaca deve seguir o método, não a escola isolada. |
| Natureza | `grow`, `harvest`, `fell`, `animate` | Pólen/folha/raiz e crescimento localizado. |
| Vento | `gust`, `wind_shear`, `wind_burst`, `windburst`, `launch`, `glide`, `slowfall`, `leap`, `knockback`, `toss`, `bounce` | Nuvens, faixas orientadas e deslocamento no sentido da mira. |
| Água | `conjure_water`, `bubble`, `evaporate` | Bolhas, respingos e névoa; não um globo genérico brilhante. |
| Sagrado | `heal`, `dispel`, `light` | Luz difusa, pulso restaurador e partículas de limpeza. |
| Vazio | `wither`, `hex`, `blink`, `invisibility`, `intangible`, `exchange` | Fenda, rastro e distorção; `wither`/`hex` também carregam Necromancia nos metadados. |
| Raio | `lightning` | Arco fino e ligação entre alvos quando uma regra explícita pedir; não esfera permanente. |
| Terra | `earthshake`, `crush`, `break`, `place_block`, `wall` | Rocha, fissura, massa e poeira; `crush` é ação de esmagar. |
| Gravidade | `gravity`, `pull`, `orbit`, `pickup` | Órbita, convergência, poeira e suspensão em torno do foco. |
| Invocação | `summon_vex`, `summon_wolves`, `summon_steed`, `summon_decoy`, `summon_undead`, `fangs`, `animate_block` | Aparição/portal no ponto de invocação; o corpo é a criatura real Ars, não um projétil decorativo. `summon_undead` também recebe Necromancia. |
| Tempo | `delay`, `rewind`, `reset` | Marca, eco, rastro reverso e anel temporal. |
| Neutros conhecidos | `harm`, `explosion`, `cut`, `phantom_block`, `ender_chest`, `interact`, `snare`, `redstone`, `craft`, `name`, `sense_magic`, `infuse`, `rotate`, `linger`, `prestidigitation` | Arcano discreto apenas quando não há outro elemento. Não tornam uma ação de fogo uma esfera arcana. |

O metadata do bridge acrescenta IDs Arcanum explícitos para `glyph_hurricane` (vento/funil), `glyph_wind_ward` (vento/proteção), `glyph_temporal_stasis` (tempo/estase), `glyph_blood_magic` e `glyph_poison_magic`. A lista vive em [`GlyphSemantics.java`](../src/main/java/dev/arcanum/visualbridge/visual/GlyphSemantics.java). Um ID sem metadados continua no renderer Ars; não é deduzido pelo nome.

## Associações implementadas nesta fatia

`SpellActionRegistry` associa IDs exatos de efeito a uma ação antes de aplicar a paleta. Adições podem registrar outro ID para `HURRICANE` ou `CRUSH` por `VisualProfiles.actionRegistry().register(id, action)`. Uma receita com duas ações conflitantes falha fechada. Uma receita sem ação usa somente uma associação elemental reconhecida; Fogo sem o efeito `Ignite` implementado não herda o Fireball.

| Receita/intenção | Forma | Silhueta principal | Elemento secundário | Recursos em runtime |
| --- | --- | --- | --- | --- |
| `Projectile → Ignite` | Projétil | Núcleo e casca animada de bola de fogo Iron’s, voo e impacto. | Fogo é a própria ação que justifica a bola. | `FireballRenderer`, quatro quadros originais, `dragon_fire`, `fiery_smoke`, `embers`, faíscas e onda de impacto. |
| `Projectile → Hurricane` | Projétil | Um campo de furacão: pequeno no lançamento, desloca-se e cresce. O renderer suprime o corpo/partículas de projétil que o contradiriam. | Wind fornece a nuvem espiral. FIRE colore 65% dos novos puffs em laranja/vermelho e acrescenta faíscas no mesmo campo. | `VortexCloudParticle` próprio com os 12 sprites `big_smoke_0…11` do Iron’s em runtime e provider `spark`. Raio/altura seguem o estado do servidor, sem crescimento geométrico extra no cliente. |
| `Projectile → Crush` | Projétil | Círculo de carga no alvo; massa/bigorna sólida caindo; pose de contato e anel de impacto no ponto resolvido. | Fogo acrescenta brasas e choque quente ao mesmo esmagamento. | `CrushMarkPayload` (MARK/FALL/CANCEL/IMPACT), `CrushVisualRenderer` próprio, modelo/material vanilla de bigorna, `shockwave`, `blastwave`, fog e fragmentos em runtime. |
| Canalização `Touch → Gust` / escudo sustentado | Toque sustentado | Faixas seguindo a mira / bandas de vento esféricas ao redor do alvo. | Vento permanece translúcido e reconhecível. | Malha de faixas própria em `RenderType.entityTranslucent`, nuvem vanilla e provider `cleanse` quando adequado. |

O contrato `CrushMarkPayload` vem do adapter de jogo. Este ramo contém o codec, receptor e apresentação; depende do emissor autoritativo da revisão de gameplay para a sequência durante casts reais. `ImpactVisualPayload` não inicia outra sequência de Esmagar. A marca segue o centro enviado pelo servidor; a massa acompanha o alvo enquanto cai; o contato usa a posição do pacote IMPACT. O anel final dura dez ticks e a massa conserva a pose de contato por dois ticks cosméticos. Os efeitos são client-side, com distância/frustum e orçamento; não criam entidade, bloco, dano ou mana e não emitem áudio local.

## Inventário do Iron’s 3.16.3

O JAR local auditado é `irons_spellbooks-1.21.1-3.16.3.jar` (SHA-256 `13D644474DDBA4F8478B4CE68294687FD509C994B3F344A224142B102DBE6F73`). O manifesto-curadoria registra 496 caminhos entre JSON de partículas, sprites, modelos Geo, animações, texturas de entidade e GUI. O bridge não empacota nenhum desses arquivos.

| Família disponível | Exemplos conferidos no JAR | Ação compatível / estado de adaptação |
| --- | --- | --- |
| Projétil/chama | `fireball/fireball_core.png`, `fire_0.png`–`fire_3.png`; `dragon_fire`, `fire`, `embers`, `fiery_smoke`, `spark`, `blastwave` | `FireballRenderer` é reutilizado diretamente só para `Projectile + Ignite`; providers e renderização ficam sob orçamento. |
| Gelo/raio | `icicle_projectile.png`, `ice_block.png`, `ice_spike.png`; `snowflake`, `snow_dust`, `electricity`, `zap`, `trace` | Bom para estaca/projétil/feixe. `IcicleRenderer`, `BallLightningRenderer` e `RayOfFrostRenderer` estão tipados em suas próprias entidades, então a próxima adaptação deve manter a forma e usar um renderer próprio; a composição atual usa seus providers, não seus projéteis. |
| Ácido/natureza | `acid`, `acid_bubble`, `firefly`, `cleanse`, `root.geo.json`/`root.png` | Nuvem localizada, aura ou raiz que emerge do chão. O modelo Root pede lifecycle/colisão próprios; não é apropriado para toda magia natural. |
| Invocação/vida | `wisp`, `firefly`, `spectral_steed.png`, `wisp.animation.json` | Aparição/aura; entidade/GeoModel exige alvo, dono e duração reais antes de reuse. |
| Impacto/área | `blastwave`, `shockwave`, `fog`, `portal_frame`, `unstable_ender` | Onda radial e névoa apropriadas ao impacto/área; não convertem sozinhas uma ação em explosão. |
| Martelo | `geo/spectral_hammer.geo.json`, `textures/entity/shield/shield_overlay.png`, `animations/spectral_hammer.animation.json` | Avaliado com carrier não-spawnado em cliente real, mas a camada emissiva e a orientação produziram silhueta ilegível. Não usado como massa final. `CrushVisualRenderer` adapta a intenção com uma bigorna sólida vanilla e conserva o acabamento de partículas Iron’s. Nenhuma entidade SpectralHammer é criada pela implementação final. |
| Conjuração do jogador | `continuous_thrust_one_handed`, `SpellAnimations`, `AnimationHelper` | Clip é consultado pelo gesto do vento; os demais clips dependem do lifecycle/animação de mãos do Iron’s e ainda não são aplicados aos métodos Ars. |

`FireboltRenderer` foi conferido e seu método de renderização não desenha o modelo no código-fonte examinado; não é uma alternativa implícita para combinações sem arte. A lista completa dos caminhos presentes na build auditada está em [`visual-assets-1.21.1.json`](catalogs/visual-assets-1.21.1.json). Uma atualização de versão exige nova auditoria de IDs, layers e providers.

## Inventário do Chronomancy 1.0.3

O JAR `chronomancy-1.0.3.jar` foi lido diretamente do perfil Minezinho, em modo somente leitura (SHA-256 `11D564FC31B287DA20F8C1775B8FE312CFF27514EDAF1E7DE7C6C6614EE8D1F6`). O bridge não depende da classe Chronomancy em compile-time. `IronVisualResources.temporalMote()` procura `chronomancy:temporal_mote` no registry durante o runtime e usa uma faísca lilás se o tipo não existir. O restante do mod pode faltar sem `NoClassDefFoundError`.

| ID de magia auditado | Silhueta/intenção a preservar | Recursos Chronomancy observados | Status no bridge |
| --- | --- | --- | --- |
| `temporal_stasis_beam` | Feixe marcado que trava um alvo; risco visual estroboscópico deve ser evitado. | `stasis_white.png`, `temporal_boundary_glyphs.png`, partículas temporais e shader `stasis_dial`. | Catálogo; efeito dedicado ainda não mapeado. |
| `time_dilation_field`, `accelerated_zone` | Área circular contínua com fronteira e deformação temporal, não projétil. | `time_dilation_orb.png`, `accelerated_zone_orb.png`, partículas de areia/mote. | Catálogo; partículas/recurso consultados em runtime com fallback. |
| `rewind`, `backtrack` | Marca que retrocede / trajetória do objeto que volta. | `backtrack_bolt.png`, afterimage e `needle_wake`. | Catálogo; sem substituição do resolver Chronomancy. |
| `the_world_stop` | Efeito global de parada; relógio/runa de fronteira e pós-processamento controlado. | `stasis_white.png`, atlas temporal, `stasis_dial` e `stasis_echo`. | Catálogo; shader requer pipeline e estado global do mod, não reaproveitado como efeito local. |
| `borrowed_future` | Aura curta de aceleração/tempo emprestado. | `temporal_mote`, `temporal_wisp_gold`. | Catálogo; não adicionar esfera de projétil. |
| `time_piercing_needle` | Agulha direcional estreita. | `temporal_needle.png`, `temporal_needle_tip.png`, `needle_wake`. | Catálogo; modelo/entity renderer próprio, não genérico. |
| `chrono_double` | Eco/duplicata seguindo o conjurador. | `PlayerEchoRenderer`, `chrono_double` e estados de afterimage. | Catálogo; tied ao entity/lifecycle original. |
| `rift` | Fenda/portal de área. | `time_rift.png`, `rift_maker.png`, glyph boundary. | Catálogo; precisa de centro/duração/ownership do efeito antes de renderizar. |
| `time_walk` | Deslocamento com rastro/afterimages. | `temporal_trail`, `temporal_crack`, sprites de fase. | Catálogo; shape é movimento do conjurador, não projétil. |
| `sands_of_time` | Cone/varredura de areia. | classe `SandsCone`, `SandsConeRendering`, `temporal_sand_grain`. | Catálogo; preservar cone e alvo. |

O catálogo por caminhos inclui os ícones de magia (`textures/gui/spell_icons/*.png`), 38 classes observadas de spell/render e os arquivos de textura. Reuse de `textures/` é viável via `ResourceLocation` sem embutir PNG; renderers e shaders do Chronomancy frequentemente dependem de entidades/estado próprios, então ainda requerem um adapter compatível ou uma forma original.

## Interface da árvore de glifos

Os 19 botões da árvore usam itens/glifos reais do Ars Nouveau resolvidos por `GlyphRegistry`; os IDs de árvore são distribuídos em dois anéis. O fundo agora é desenhado como medalhão circular pixelado com aro por afinidade. Se um item glifo não resolver, aparece um selo geométrico Arcanum desenhado por código em vez de textura magenta/preta. Nenhum PNG dos outros mods é salvo no addon.

## Fora desta fatia

Não há ainda associação dedicada para todos os efeitos oficiais do Ars, todas as magias Iron’s ou todas as do Chronomancy. Especialmente, Touch/Self/Underfoot/Pantomime têm entregas diferentes da entidade Projétil, então não são interceptados pelo renderer de projétil como se fossem bolas. A matriz e o manifesto indicam os recursos que devem ser testados antes de acrescentar cada adapter. Onde a forma, a identidade do alvo ou a fase não for sincronizada, conservar o renderer nativo é melhor que inventar uma silhueta.
