# Arcanum Visual Bridge — estudo de integração

## Escopo e estado

O Ars Nouveau continua autoridade sobre receita, glifos, mana e resolução. O Iron’s e Chronomancy contribuem recursos por IDs/runtime quando compatíveis; a forma do Ars e a ação associada escolhem a silhueta visual. Veja a [matriz por ação e inventário de recursos](CATALOGO_VISUAL_ACAO_0_3_1.md) e o [manifesto dos recursos auditados](catalogs/visual-assets-1.21.1.json).

As regras ativas incluem `Projectile + Ignite`, `Projectile + Hurricane`, `Projectile + Crush` e composições elementais reconhecidas. Uma regra presente em fonte não prova que seu visual foi visto no jogo: compilação, testes automatizados, carregamento e validação visual no Minecraft são evidências distintas. Consulte o [README](../README.md) para o estado efetivamente verificado.

As fontes fornecidas em ZIP registram Ars Nouveau **5.13.3** e Iron's **1.21.1-3.16.3**, ambos para Minecraft **1.21.1**. O projeto do bridge seleciona NeoForge **21.1.257**; as fontes originais registram, respectivamente, NeoForge 21.1.228 e 21.1.200. Os números vêm dos [metadados do Ars](../../references/Ars-Nouveau-main/gradle.properties), dos [metadados do Iron's](../../references/irons-spells-n-spellbooks-1.21/gradle.properties) e do [projeto local](../gradle.properties).

Os links upstream abaixo indicam as classes nos repositórios originais. As conclusões deste estudo se baseiam nas cópias locais recebidas; os branches remotos podem avançar, e os ZIPs não fornecem um commit Git verificado.

## Fronteira com o Ars Nouveau

`EntityProjectileSpell` herda de `ColoredProjectile`, que herda de `Projectile`. A entidade continua sendo a entidade original do Ars: nenhum projétil do Iron's é criado pelo bridge. Seu `SPELL_RESOLVER` usa dados sincronizados, e `resolver().spell.recipe()` permite ler a receita ordenada no cliente. Referências: [entidade local](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/entity/EntityProjectileSpell.java), [upstream](https://github.com/baileyholl/Ars-Nouveau/blob/main/src/main/java/com/hollingsworth/arsnouveau/common/entity/EntityProjectileSpell.java), [serializadores locais](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/setup/registry/DataSerializers.java).

O contexto sincronizado é reduzido. `SpellResolver.STREAM` transmite `SpellContext.STREAM`; este transmite a magia e cria `SpellContext.dehydrated(spell)`, com mundo e conjurador ausentes. Portanto o cliente não deve supor a existência de `getUnwrappedCaster()`, equipamento, descontos de mana ou `SpellStats` calculados no servidor. Fontes: [SpellResolver](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/api/spell/SpellResolver.java), [SpellContext](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/api/spell/SpellContext.java), [upstream do contexto](https://github.com/baileyholl/Ars-Nouveau/blob/main/src/main/java/com/hollingsworth/arsnouveau/api/spell/SpellContext.java).

O [parser do bridge](../src/main/java/dev/arcanum/visualbridge/visual/SpellVisualDescriptor.java) classifica cada entrada como forma, efeito ou modificador. Modificadores consecutivos pertencem ao glifo imediatamente anterior, como na receita do Ars. Assim `Projétil → Dividir → Incendiar → Área de Efeito` separa o modificador da forma e o modificador do fogo. Contar todos os modificadores da receita como se pertencessem ao fogo daria uma interpretação visual incorreta.

O fluxo implementado é:

1. [VisualProfiles](../src/main/java/dev/arcanum/visualbridge/visual/VisualProfiles.java) lê a receita sincronizada, os identificadores registrados, o tipo real da entidade e a velocidade observada.
2. [SpellVisualDescriptor](../src/main/java/dev/arcanum/visualbridge/visual/SpellVisualDescriptor.java) conserva a ordem e os modificadores por proprietário.
3. [VisualRuleRegistry](../src/main/java/dev/arcanum/visualbridge/visual/VisualRuleRegistry.java) escolhe a primeira regra aplicável, ordenada por prioridade.
4. [SpellActionRegistry](../src/main/java/dev/arcanum/visualbridge/visual/SpellActionRegistry.java) resolve IDs exatos como Hurricane/Crush antes de aplicar [GlyphSemantics](../src/main/java/dev/arcanum/visualbridge/visual/GlyphSemantics.java) para cor/camadas.
5. [VisualRuleRegistry](../src/main/java/dev/arcanum/visualbridge/visual/VisualRuleRegistry.java) produz um [VisualProfile](../src/main/java/dev/arcanum/visualbridge/visual/VisualProfile.java); o renderer escolhe modelo ou sequência visual sem modificar a resolução mecânica do Ars.

O perfil descreve intensidade, quantidade estimada de projéteis, duração visual estimada do efeito, raio visual, velocidade observada, perfuração, perseguição, Área de Efeito, ação e paleta. `Ignite`, `Hurricane` e `Crush` têm associação explícita no projétil; variantes registradas de projétil Ars recebem Hurricane/Crush pela regra de ação. Receita ainda não recebida, vazia, conflito de ações ou efeito desconhecido sem associação preservam o renderer Ars. O bridge não deduz ação pelo nome.

Na regra inicial, `Dividir` ligado à forma indica `1 + quantidade de Dividir`, e os projéteis efetivamente existentes continuam sendo criados pelo Ars. Área de Efeito e repetições de Incendiar aumentam o volume visual dentro de limites. Estender Tempo e Reduzir Duração ligados a Incendiar influenciam a estimativa visual; seus valores não substituem o resultado real do servidor. A estimativa usa os padrões de 3 segundos e 2 segundos por modificador observados na fonte. Configurações e extensões do modpack podem produzir duração mecânica diferente. Incendiar não aceita Amplificar/Enfraquecer nesta fonte, portanto esses modificadores não são inventados como aumento de dano ou tamanho de fogo. Veja [MethodProjectile](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/method/MethodProjectile.java) e [EffectIgnite](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectIgnite.java).

## Reutilização direta do fogo do Iron's

`FireballRenderer` é declarado como `EntityRenderer<Projectile>`, e não como um renderizador limitado a `MagicFireball`. Seu construtor público recebe `EntityRendererProvider.Context` e escala. A entidade do Ars satisfaz esse contrato. O [ArcanumProjectileRenderer](../src/main/java/dev/arcanum/visualbridge/client/ArcanumProjectileRenderer.java) compõe o renderizador original do Iron's, com escala base 1,8, sem copiar o desenho do modelo ou as texturas.

Na fonte examinada, as partes reutilizadas são:

| Recurso/API | Implementação original | Uso no bridge |
| --- | --- | --- |
| `FireballRenderer.MODEL_LAYER_LOCATION` | Layer `irons_spellbooks:fireball_model`, parte `main` | O construtor do renderizador faz o bake da layer registrada pelo Iron's |
| `FireballRenderer.BASE_TEXTURE` | `irons_spellbooks:textures/entity/fireball/fireball_core.png` | Núcleo com iluminação máxima |
| `FireballRenderer.FIRE_TEXTURES` | `fire_0.png` até `fire_3.png`, no mesmo diretório | Casca de chamas animada |
| `createBodyLayer()` | Núcleo 8 × 8 × 8 e contorno 8 × 8 × 16 em `ModelPart` | Reuso integral pelo renderizador original |
| `getFireTextureLocation(Projectile)` | `(tickCount / 2) % 4` | Quatro quadros, trocados a cada dois ticks |

O fogo desta entidade usa animação de texturas e transformações de modelo vanilla; não usa um arquivo de animação GeckoLib. Os cubos e as chamas produzem uma aparência volumosa, mas o modelo original não é uma esfera de alta resolução. O bridge acrescenta pulso de escala, adequação ao raio visual e orientação do rastro sem modificar a entidade. Fontes: [FireballRenderer local](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/fireball/FireballRenderer.java), [upstream](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/fireball/FireballRenderer.java), [registro da layer em ClientSetup](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/setup/ClientSetup.java).

Existe uma diferença de orientação: o renderizador do Iron's usa rotações distintas para suas entidades `AbstractMagicProjectile` e para projéteis vanilla. O Ars entra no segundo caso. O adaptador cancela essa rotação no `PoseStack` e orienta o contorno pela velocidade atual, inclusive após mudanças de direção. Ele não escreve em `xRot`, `yRot`, posição ou velocidade. O limite ampliado de visibilidade evita cortar a cauda na borda da câmera; a caixa mecânica de colisão permanece a do Ars.

## Partículas, rastro e impacto

O [IronVisualResources](../src/main/java/dev/arcanum/visualbridge/client/IronVisualResources.java) consulta os fornecedores registrados pelo Iron's no momento do uso. O bridge não registra versões duplicadas desses tipos nem seus providers.

| API original | Recursos e comportamento |
| --- | --- |
| `ParticleRegistry.DRAGON_FIRE_PARTICLE.get()` | Tipo `dragon_fire`, provider `DragonFireParticle.Provider`, oito sprites animados por idade, iluminação máxima |
| `ParticleRegistry.FIERY_SMOKE_PARTICLE.get()` | Tipo `fiery_smoke`, provider `FierySmokeParticle.Provider`, dez sprites, crescimento e transparência |
| `ParticleRegistry.EMBER_PARTICLE.get()` | Tipo `embers`, provider `EmberParticle.Provider` |
| `new SparkParticleOptions(1, .6f, .3f)` | Faíscas com cor parametrizada |
| `new BlastwaveParticleOptions(1, .6f, .3f, scale)` | Onda de impacto com escala e cor parametrizadas |

Os providers são instalados pelo próprio Iron's em `ClientSetup.registerParticles`. Seus JSONs apontam para sprites no namespace `irons_spellbooks`, carregados pelo gerenciador de recursos normal. Referências: [ParticleRegistry](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/registries/ParticleRegistry.java), [upstream](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/registries/ParticleRegistry.java), [DragonFireParticle](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/particle/DragonFireParticle.java), [FierySmokeParticle](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/particle/FierySmokeParticle.java), [definição fiery_smoke](../../references/irons-spells-n-spellbooks-1.21/src/main/resources/assets/irons_spellbooks/particles/fiery_smoke.json).

O [mixin cliente](../src/main/java/dev/arcanum/visualbridge/mixin/client/ProjectileParticlesMixin.java) intercepta somente `EntityProjectileSpell.playParticles()` para a combinação suportada. O [FlightVisuals](../src/main/java/dev/arcanum/visualbridge/client/FlightVisuals.java) substitui as partículas de voo do Ars por chamas, fumaça incandescente, brasas e pequena contribuição de fumaça vanilla. O modelo fica orientado ao movimento, e o rastro usa amostras ao longo do trecho percorrido. A quantidade de `Dividir` reduz a densidade individual do rastro sem criar projéteis adicionais.

Para impacto, o [ProjectileImpactBridge](../src/main/java/dev/arcanum/visualbridge/server/ProjectileImpactBridge.java) observa `SpellProjectileHitEvent`, sem cancelar o evento, e transmite um [payload cosmético](../src/main/java/dev/arcanum/visualbridge/network/ImpactVisualPayload.java) aos jogadores que acompanham a entidade. O pacote contém dimensão, posição, intensidade, raio, duração estimada e quantidade de projéteis. O cliente cria a onda, chamas, fumaça, faíscas e brasas. Não há canal cliente → servidor para alterar a magia. O observador filtra redirecionamentos, portais e alguns casos sem resolução para evitar explosões visuais falsas.

O Iron's também expõe `ClientSpellCastHelper.handleClientboundFieryExplosion(Vec3,float)`, que cria a explosão visual diretamente. Essa função não causa dano, mas sua densidade cresce com o raio. O bridge usa os mesmos providers com uma composição própria limitada por orçamento, em vez de chamar o helper sem limite. Referências: [helper local](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/player/ClientSpellCastHelper.java), [upstream](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/player/ClientSpellCastHelper.java), [evento Ars](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/api/event/SpellProjectileHitEvent.java).

**Não criar `MagicFireball` como substituição visual.** Seu `onHit` aplica dano por fonte própria, considera raio de explosão, pode destruir terreno conforme a configuração do Iron's e descarta a entidade. Seu `AbstractMagicProjectile` também controla viagem, colisão, perseguição e expiração. Isso substituiria mecânicas do Ars. Reaproveitar o renderizador e os providers evita esse acoplamento. Fonte: [MagicFireball](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/fireball/MagicFireball.java), [upstream](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/fireball/MagicFireball.java).

## Orçamento global e limites atuais

Os limites de [BridgeConfig](../src/main/java/dev/arcanum/visualbridge/client/BridgeConfig.java) valem para todas as emissões do bridge no mesmo cliente, mundo e tick, somando todos os projéteis ou impactos. Não são uma cota completa por entidade.

| Configuração | Padrão | Limite permitido | Efeito |
| --- | ---: | ---: | --- |
| `enabled` | `true` | booleano | Liga a substituição; desativado, usa o fallback do Ars |
| `sizeMultiplier` | 1,0 | 0,5–2,0 | Modelo, dispersão do rastro e escala do impacto; nunca hitbox |
| `trailParticlesPerTick` | 96 | 0–512 | Máximo global de tentativas de emissão de voo por tick |
| `impactParticlesPerTick` | 160 | 0–512 | Máximo global de tentativas de emissão de impacto por tick |
| `particleDistance` | 64 blocos | 8–128 | Distância da câmera para emitir partículas |

Os contadores são reiniciados quando muda o mundo ou o tick. Ao esgotar a cota, a composição para de emitir partículas adicionais. Modelos não consomem essa cota e mantêm a verificação normal de distância da entidade, com frustum visual ampliado. As opções de partículas do Minecraft continuam podendo reduzir o que aparece. Esses limites não restringem partículas produzidas independentemente pelos mods originais nem prometem FPS específico.

Uma próxima etapa pode distribuir o orçamento entre projéteis próximos para evitar que os primeiros processados consumam toda a cota. Perfuração, perseguição e regras mais sofisticadas já têm campos de contexto, mas sua aparência dedicada ainda não está implementada. Recursos como iluminação dinâmica, bloom e shaders dependem do ambiente gráfico e não são garantidos por `FULL_BRIGHT`.

## Recursos reutilizáveis e acoplamento futuro

| Família | Reuso direto possível | Adaptação necessária |
| --- | --- | --- |
| Gelo | `snowflake`, `snow_dust`, `FogParticleOptions` | `IcicleRenderer` aceita `IcicleProjectile`; reutilizar layer, textura e modelo com adaptador |
| Eletricidade | `electricity`, `ZapParticleOption`, `TraceParticleOptions`, faíscas coloridas | `BallLightningRenderer` e `ElectrocuteRenderer` dependem de entidades específicas |
| Natureza e vida | `wisp`, `firefly`, `cleanse`, névoa colorida | Modelos de raízes e criaturas precisam de estado visual e controllers próprios |
| Mana e arcano | Faíscas, névoa e traços parametrizados | Renderizadores de `MagicMissile` e `GuidingBolt` são tipados em projéteis próprios |
| Espaço | `PortalRenderer.renderPortal(...)` público e estático | Posição, duração e estado do portal vêm do Ars ou de integração específica |
| Raios e áreas | Providers de onda e névoa | Ray of Frost usa distância/lifetime da entidade; Wall of Fire usa subentidades |
| Modelos GeckoLib | IDs de `geo`, textura e animação no JAR original | Bone names, controllers e lifecycle precisam corresponder ao estado do novo visual |

Referências concretas: [IcicleRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/icicle/IcicleRenderer.java), [BallLightningRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/ball_lightning/BallLightningRenderer.java), [RayOfFrostRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/ray_of_frost/RayOfFrostRenderer.java), [PortalRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/portal/PortalRenderer.java), [upstream dos portais](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/portal/PortalRenderer.java), [RootModel](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/root/RootModel.java), [VoidTentacleModel](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/void_tentacle/VoidTentacleModel.java).

O `FireboltRenderer` também é genérico para `Projectile`, mas sua implementação examinada retorna imediatamente em `render`, sem desenhar o modelo. Sua assinatura pública isoladamente não prova que seja um candidato funcional: é necessário um adaptador ou composição de partículas. Fonte: [FireboltRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/firebolt/FireboltRenderer.java).

Animações de conjuração do jogador usam `AnimationHelper.animatePlayerStart(Player,ResourceLocation)` e `SpellAnimations`. Elas estão disponíveis em `player_animations`, mas a camada de playeranimator incorpora ajustes e seleção de mão baseados em `ClientMagicData` do Iron's. Sua integração exige resolver prioridade entre animações, cancelamento e início/fim da magia Ars. O bridge atual não inicia essas animações. Fontes: [AnimationHelper](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/render/animation/AnimationHelper.java), [SpellAnimations](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/api/spells/SpellAnimations.java), [upstream](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/render/animation/AnimationHelper.java).

## Empacotamento e atualização

O addon não embute os JARs dos mods, PNGs, JSONs de partículas, modelos ou animações originais. O [build](../build.gradle) usa JARs locais como dependências; o gerenciador de recursos resolve `irons_spellbooks:...` a partir do mod original instalado. As classes adaptadoras pertencem ao bridge, e os JARs originais permanecem intactos. As condições das licenças originais continuam aplicáveis; a descrição técnica de acesso em runtime não representa uma autorização geral de uso de assets. Fontes: [README/licença do Iron's](../../references/irons-spells-n-spellbooks-1.21/README.MD), [LICENSE](../../references/irons-spells-n-spellbooks-1.21/LICENSE.md).

As faixas de dependência em [neoforge.mods.toml](../src/main/resources/META-INF/neoforge.mods.toml) restringem esta etapa à série Ars 5.13.x a partir de 5.13.3 e Iron's 1.21.1-3.16.x a partir de 3.16.3. O projeto compila contra os JARs concretos presentes em `local-mods`. Uma atualização exige conferir assinaturas, layers, providers, identificadores, sincronização da receita e o alvo do mixin, recompilar e repetir a validação do jogo. Não há compatibilidade automática prometida com futuras versões.
