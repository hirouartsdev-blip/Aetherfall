# Arcanum Visual Bridge — roadmap visual

## Estado e ordem de trabalho

**Implementado no código:** voo e impacto de Projétil + Incendiar no projétil comum do Ars, usando o renderizador e os providers do Iron's. A versão **0.1.1** acrescenta gesto curto de braço estendido para essa combinação e origem visual no ombro, convergindo para a trajetória original. **Validação de execução:** consulte as evidências no [README](../README.md); este roadmap não certifica carregamento, aparência ou desempenho. **Planejado:** as expansões descritas nas etapas seguintes.

O avanço para novas categorias deve ocorrer após uma prova de conceito validada no Minecraft 1.21.1 NeoForge: conjuração real, modelo orientado corretamente, rastro contínuo, impacto em blocos e entidades, fallback e comparação mecânica com o bridge desativado. Os passos abaixo organizam a evolução, sem prazo assumido e sem prometer cobertura já existente.

## Formas de conjuração

| Forma/contexto | Estado | Adaptação visual pretendida |
| --- | --- | --- |
| Projétil comum | POC implementada para Incendiar; gesto e ombro em 0.1.1 | Modelo, núcleo, casca animada, rastro, impacto e gesto curto; ampliar para outras famílias |
| Dividir | POC reconhece modificador da forma | Um visual para cada projétil realmente criado pelo Ars; repartir densidade do rastro |
| Perfuração | Informação disponível no perfil | Efeito de passagem distinto do impacto terminal, sem retirar perfurações |
| Projéteis com perseguição ou subclasses de addons | Planejado; fallback atual | Orientação contínua, curvas de rastro e regras específicas por identificador/tipo |
| Toque | Planejado | Conjuração curta na mão e marca no alvo, sem criar projétil mecânico |
| Próprio | Planejado | Aura, pulso, escudo ou camada no conjurador |
| Sob os pés | Planejado | Marca no chão e ascensão de partículas, respeitando o alvo real do Ars |
| Pantomima e outras origens/casters | Planejado | Sinais de origem e destino alinhados ao evento real de conjuração |
| Raios, cones, paredes, órbitas ou canais trazidos por addons | Planejado, conforme modpack | Renderização a partir de distância, trajetória, área e lifecycle fornecidos pela integração |

Projétil, Toque, Próprio, Sob os pés e Pantomima são formas encontradas nas [fontes do Ars](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/method). As formas adicionais da última linha são extensões de arquitetura; não se presume que existam como glifos nativos nesta versão.

## Etapa 1 — fogo e fundamento do bridge

Concluir a validação da POC e usar seu resultado como base das próximas categorias. O comportamento mecânico deve permanecer o observado no Ars original: mana, dano, velocidade, expiração, quantidade de projéteis, colisões, blocos afetados e resolução dos modificadores.

Planejar a evolução do fogo em três apresentações: projétil volumoso, fogo de contato e aura/área. O primeiro já tem código; os outros exigem sinais de lifecycle apropriados. Intensidade pode controlar volume e densidade; Área de Efeito pode controlar dispersão; duração pode controlar a persistência de uma camada visual. Esses parâmetros descrevem o visual, sem recalcular ou executar a magia.

O recurso principal é o [FireballRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/fireball/FireballRenderer.java), com núcleo e quatro quadros de chamas. As partículas vêm do [ParticleRegistry](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/registries/ParticleRegistry.java). O [estudo de integração](ESTUDO_DE_INTEGRACAO.md) documenta o reuso direto e a exclusão de `MagicFireball` como entidade substituta.

Na 0.1.1, [CastGesture](../src/main/java/dev/arcanum/visualbridge/client/CastGesture.java) reutiliza o clip `irons_spellbooks:continuous_thrust_one_handed` do JAR instalado em uma camada própria de Player Animator. O braço dominante acompanha a mira, com espelhamento para canhotos e transições breves. O clip original também move torso e pernas; esses canais são mascarados para conservar sua apresentação anterior. O gesto é cosmético: não adiciona atraso de conjuração, carregamento, custo ou cooldown. [ProjectilePresentation](../src/main/java/dev/arcanum/visualbridge/client/ProjectilePresentation.java) desloca somente modelo e partículas da origem no ombro para a trajetória original; a entidade e sua colisão continuam no fluxo do Ars.

## Etapa 2 — categorias elementais

| Categoria | Pontos de partida no Ars | Recursos Iron's | Próximo resultado visual |
| --- | --- | --- | --- |
| Fogo | Incendiar e combinações com Área de Efeito/duração | FireballRenderer, dragon_fire, fiery_smoke, embers, blastwave | Consolidar voo/impacto e depois contato/áreas |
| Gelo | Freeze, Cold Snap e combinações compatíveis | snowflake, snow_dust, névoa gelada, modelo/textura de Icicle | Projétil cristalino, rastro frio e ruptura de gelo |
| Eletricidade | Lightning e combinações compatíveis | electricity, faíscas, ZapParticleOption, TraceParticleOptions, recursos Ball Lightning | Núcleo elétrico, arcos de trajeto e clarão no impacto |
| Força, vento e terra | Efeitos existentes na receita/modpack | ondas, névoa, recursos Gust e partículas de bloco | Ondas de pressão, trilhas direcionais e fragmentos contextuais |
| Veneno e corrosão | Somente glifos efetivamente registrados por Ars/addons | acid, acid_bubble, névoa colorida, recursos Acid Orb | Bolhas, nuvem e impacto viscoso |

Gelo e eletricidade entram depois do fogo validado. Para modelos, priorizar layers e texturas do JAR original. Renderizadores tipados em entidades próprias recebem adaptadores; partículas parametrizadas podem ser usadas diretamente. Os pontos de partida do Ars são verificáveis em [EffectFreeze](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectFreeze.java), [EffectColdSnap](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectColdSnap.java) e [EffectLightning](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectLightning.java).

## Etapa 3 — natureza e vida

Planejar cura, crescimento, proteção vital e invocações com partículas luminosas, folhas, névoa suave e raízes. `wisp`, `firefly`, `cleanse` e `FogParticleOptions` são candidatos diretos. Modelos como raízes e criaturas precisam de adaptadores de animação; criar uma entidade mecânica do Iron's seria inadequado para uma camada exclusivamente visual.

**Sopro da Vida** é um conceito solicitado para expansão futura, não um glifo cuja existência esteja confirmada nesta fonte. Reservar uma regra visual para o identificador que a implementação mecânica realmente registrar. Se uma futura magia Ars/addon oferecer cura em cone ou sopro, a apresentação pode usar fluxo verde/dourado, partículas de vitalidade e resposta no alvo. Até esse contrato existir, a regra permanece planejada e não simula cura, revive entidades ou escolhe alvos por conta própria.

Fontes relevantes: [EffectHeal do Ars](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectHeal.java), [RootModel](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/root/RootModel.java), [WispModel](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/wisp/WispModel.java).

## Etapa 4 — mana e arcano

Planejar projéteis arcanos, dispersão, proteção e sinais de acumulação de energia usando faíscas coloridas, traços e névoa. Recursos de Magic Missile e Guiding Bolt podem fornecer textura e geometria, com renderizadores adaptados às entidades Ars.

**Concentração de Mana** também é um conceito futuro solicitado, não uma mecânica implementada pelo bridge. A apresentação pode oferecer um núcleo crescente, órbitas e aumento de brilho somente quando receber estados reais como início, progresso, término e cancelamento de uma magia Ars ou addon. A camada visual não adiciona mana, reduz custos, introduz carregamento mecânico nem mantém a conjuração ativa. Enquanto o estado mecânico necessário não estiver disponível, a integração permanece planejada.

Uma futura sincronização de progresso deve transmitir apenas o estado cosmético necessário, evitando calcular atributos do conjurador no cliente a partir do contexto reduzido da receita. Fontes: [MagicMissileRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/magic_missile/MagicMissileRenderer.java), [GuidingBoltRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/guiding_bolt/GuidingBoltRenderer.java), [SpellContext do Ars](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/api/spell/SpellContext.java).

## Etapa 5 — espaço, tempo e cronômancia

Planejar portais, teleporte, deslocamento e transições com o helper estático `PortalRenderer.renderPortal(...)`, sprites de portal e partículas ender do Iron's. O helper desenha um portal sem exigir a entidade original. O Ars ou uma integração do modpack continua decidindo destino, sucesso e duração da ação.

Cronômancia exige primeiro identificar quais mods e glifos registrados fornecem atraso, suspensão, aceleração ou estados temporais. Um efeito chamado Delay no Ars não prova a existência de um sistema completo de controle do tempo. As regras devem usar perfis específicos por namespace e depender dos eventos efetivamente expostos. Visuais possíveis incluem anéis, ecos e distorção aparente; qualquer mudança do tempo do mundo, dos ticks ou da velocidade mecânica fica fora do bridge visual.

Fontes: [EffectBlink](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectBlink.java), [EffectDelay](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/common/spell/effect/EffectDelay.java), [PortalRenderer](../../references/irons-spells-n-spellbooks-1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/portal/PortalRenderer.java), [upstream](https://github.com/iron431/Irons-Spells-n-Spellbooks/blob/1.21/src/main/java/io/redspace/ironsspellbooks/entity/spells/portal/PortalRenderer.java).

## Etapa 6 — combinações, conjuração e grimórios

Expandir as regras por prioridade para reconhecer combinações completas. Efeitos híbridos precisam de uma decisão visual explícita: um efeito principal e detalhes secundários, uma composição contextual ou uma regra específica. A POC usa apresentação de fogo quando encontra Incendiar em um projétil comum; ainda não oferece um compositor para todas as combinações.

O catálogo futuro deve tratar tamanho, quantidade, duração e modificadores dentro do proprietário correto, conservar glifos de addons desconhecidos no descritor e usar fallback quando não conseguir interpretar o contexto. A mesma receita não garante os mesmos atributos reais em todos os conjuradores; quando a apresentação precisar dessa informação, usar dados fornecidos pelo Ars no servidor em vez de inventar `SpellStats` no cliente.

O gesto curto de Projétil + Incendiar já está implementado em 0.1.1, por camada própria e acesso ao clip em runtime, sem usar `ClientMagicData`. Animações específicas por categoria, canais contínuos, carregamento visual e lifecycle completo de início, progresso, fim e cancelamento permanecem planejados. Essa expansão deve conciliar prioridades das camadas do jogador e a mão efetivamente usada. O helper de animação original do Iron's depende de `ClientMagicData`; sua reutilização direta continua exigindo adaptação.

Para **grimórios personalizados**, preparar uma camada de aparência sobre os itens ou modelos Ars. Receitas, slots, seleção, componentes e serialização continuam usando `SpellCaster` e o registro original do Ars. Modelos/texturas Iron's, quando tecnicamente adequados, são referenciados em runtime; um grimório visual personalizado não deve migrar silenciosamente os dados para o sistema de spellbooks do Iron's. Fonte: [SpellCaster](../../references/Ars-Nouveau-main/src/main/java/com/hollingsworth/arsnouveau/api/spell/SpellCaster.java), [upstream](https://github.com/baileyholl/Ars-Nouveau/blob/main/src/main/java/com/hollingsworth/arsnouveau/api/spell/SpellCaster.java).

## Critérios para cada nova família

1. Identificar os glifos, estados e eventos reais da versão instalada, incluindo addons do modpack.
2. Procurar reuso direto de provider/helper; depois modelo ou textura com renderizador adaptado; por último recurso personalizado do bridge.
3. Implementar regra de apresentação e fallback, sem invocar spells, dano, mana ou entidades mecânicas do Iron's.
4. Compartilhar os orçamentos globais de partículas. Hoje os padrões são 96 emissões de voo e 160 de impacto por tick, somando todos os visuais do bridge; novas famílias não recebem uma cota integral separada por entidade.
5. Validar lifecycle, múltiplos projéteis, distância, câmera, impacto e cancelamento, com os recursos originais carregados em runtime.
6. Registrar versão e evidência de jogo. Repetir a validação quando mudarem APIs, mixins, layers, providers ou recursos dos mods.

As famílias planejadas reutilizam a arquitetura de [VisualRuleRegistry](../src/main/java/dev/arcanum/visualbridge/visual/VisualRuleRegistry.java), mas podem exigir contratos visuais adicionais para áreas, canais, portais ou invocações. O perfil atual é o primeiro contrato de projétil; ele não representa cobertura pronta de todos esses contextos.
