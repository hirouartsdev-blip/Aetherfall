# Bastião de Estratos — entrega mecânica delimitada

## Estado e receita

Implementação na cópia exclusiva `arcanum-visual-bridge-bastion`, branch `gameplay-bastion`, sobre o snapshot `3c35774d9b2527f566844c17d4e2535bf0b46fdf`. O design seguido é `design-arcanum/SET04_REVISADO.md`.

**Sob os Pés → Fundação → Erguimento → Bastião → Estender Tempo** produz uma meia-lua de placas temporárias à frente do conjurador. O servidor controla posição, dimensões, fases e resistência. Bastião exige Sob os Pés; Projétil/Toque/Si Mesmo com essa ação são rejeitados. Caudas elementais ou efeitos adicionais ainda não têm contrato e são rejeitados antes da cobrança.

O trecho compilado é consumido uma vez por Fundação. O Ars cobra sua receita normalmente; o controller não conjura outra magia, não cobra mana própria e não repete o efeito seguinte em cada placa. Erguimento lê Área no seu índice para altura; Bastião lê Área para largura, Amplificar/Atenuar para resistência e Estender Tempo para duração. Fundação, Erguimento e Bastião desativados na configuração impedem a execução antes da mana, e a resolução direta também verifica esses glifos.

Nenhum arquivo de mana, progressão ou classe foi alterado. O novo glifo usa o fluxo configurável do Ars e o custo padrão do rascunho (35), sem impor limite de mana ao jogador. A integração continua responsável pela disponibilização do glifo na progressão existente.

## Colisão, desgaste e encerramento

- Entidades `arcanum_visual_bridge:bastion_plate`, registradas com `noSave`/`noSummon`, fornecem a colisão. Não são colocados/removidos blocos do mundo e não há criação de itens ou drops.
- O aviso é não sólido; GROWING e HOLD são sólidos. AABB de cada placa usa exatamente sua largura e altura sincronizadas. As placas não se movem nem empurram por simulação própria.
- Placas sobrepostas da mesma ação não impedem sua própria subida. A passagem de criaturas continua colidindo com as placas sólidas. Outras barreiras/entidades físicas são obstáculos.
- Antes da conjuração e após o aviso, todo o volume final precisa estar carregado, livre de criaturas, colisões, fluidos e entidades de bloco. A borda/altura do mundo e permissões são verificadas. Novos obstáculos durante a subida fazem a placa afetada esfarelar antes de ampliar a colisão.
- As permissões usam `mayInteract`, o veto de proteção Ars `BlockUtil.destroyRespectsClaim` e um evento NeoForge de colocação proposto. Nenhum bloco é colocado para consultar essa permissão.
- Impactos reais de projéteis vanilla/Ars passam por `ProjectileImpactEvent`: desgastam a placa uma vez e descartam o projétil, incluindo Pierce Ars. Ataques corpo a corpo usam `hurt` da entidade. Projéteis desconhecidos que publicam o evento causam o desgaste mínimo configurado.
- Ao perder resistência, uma placa perde imediatamente a colisão e desaparece após seu próprio prazo de esfarelamento. Destruir uma placa preserva as outras. Repetir a fase CRUMBLE não renova esse prazo.
- As durações são capturadas no início da ação. Expiração, morte/remoção do conjurador, logout, troca de dimensão, parada do servidor ou descarregamento de qualquer parte da caixa das placas encerram a ação. Não há carregamento forçado de chunks.

## Parâmetros físicos

Configuração nova: `arcanum-bastion-server.toml`. Padrões: aviso 8 ticks, subida 10, esfarelamento 8, sustentação 160, +80 por Estender Tempo, sustentação máxima 600, máximo 2 ações por conjurador. Resistência por placa: 12, +4 por Amplificar, máximo 40; desgaste mínimo por projétil 1. São parâmetros físicos configuráveis, separados do custo Ars.

Geometria desta fatia: 7–11 placas quadradas de largura 1,1, arco de 140°, raio 2,25–3,5 e altura 2,2–3,5. Os limites mantêm sobreposição entre placas. Infusões, ancoragem em aeronaves móveis e outras geometrias ficam para uma entrega posterior.

## Contrato sincronizado para o visual

Classe: `dev.arcanum.visualbridge.common.entity.BastionPlateEntity`; registro `BridgeEntities.BASTION_PLATE`.

Getters preservados: `collisionWidth()`, `collisionHeight()`, `targetHeight()`, `solid()`, `phase()`, `healthFraction()`, `health()`, `actionId()`. Fases: WARNING=0, GROWING=1, HOLD=2, CRUMBLE=3. Largura, altura atual/alvo, resistência atual/máxima, fase e identidade da ação são dados sincronizados da entidade. A sobrecarga antiga de `configure` permanece; o servidor usa a nova sobrecarga com prazo de esfarelamento capturado da configuração.

O chat visual fornece separadamente `BastionPlateRenderer`, `BastionVisuals` e os hunks mínimos de registro do cliente. **Esta cópia mecânica não registra um renderer para a entidade e seu JAR não deve ser instalado como pacote final.** A integração deve incluir esses arquivos e registros antes de liberar a magia ao jogador.

## Arquivos exatos

Novos:

- `src/main/java/dev/arcanum/visualbridge/common/BridgeEntities.java`
- `src/main/java/dev/arcanum/visualbridge/common/entity/BastionPlateEntity.java`
- `src/main/java/dev/arcanum/visualbridge/server/BastionConfig.java`
- `src/main/java/dev/arcanum/visualbridge/server/BastionController.java`
- `src/main/resources/assets/arcanum_visual_bridge/models/item/glyph_bastion.json`
- `src/main/resources/assets/arcanum_visual_bridge/textures/item/glyph_bastion.png` (ícone original pronto do Set04)
- `src/main/resources/data/arcanum_visual_bridge/recipe/glyph_bastion.json`

Alterados por hunks:

- `src/main/java/dev/arcanum/visualbridge/ArcanumVisualBridge.java` (registro de entidades/controller/config)
- `src/main/java/dev/arcanum/visualbridge/common/spell/BridgeSpells.java` (registro do glifo)
- `src/main/java/dev/arcanum/visualbridge/common/spell/EffectGeomancy.java` (ação BASTION e dispatch)
- `src/main/java/dev/arcanum/visualbridge/common/spell/GeomancyRecipe.java` (par compatível e âncora Sob os Pés)
- `src/main/java/dev/arcanum/visualbridge/sustained/WardProjectileThreat.java` (consulta reutilizável pública e contexto por índice)
- `src/main/java/dev/arcanum/visualbridge/visual/GlyphSemantics.java` (metadado terra)
- `src/main/resources/assets/arcanum_visual_bridge/lang/en_us.json`
- `src/main/resources/assets/arcanum_visual_bridge/lang/pt_br.json`

`BASTIAO_HANDOFF.json` registra hashes destes 15 arquivos e o blob da baseline quando existente. Aplicar somente o patch sobre os fontes 0.3.4. Preservar versão, Furacão, martelo, configurações, progresso e ícones já integrados; não copiar a árvore antiga inteira. O patch não altera `gradle.properties`, o perfil Minezinho nem a next-integration.

## Validação e limites

`assemble --offline` passou em 19 segundos: `compileJava`, `processResources`, JAR e sources JAR concluídos. O compilador sinaliza uso de API depreciada pelo controller. **Nenhum teste, cliente Minecraft ou captura novo foi executado nesta rodada.** A revisão focal de fontes cobriu propriedade de augments, colisão entre placas, volume de crescimento e encerramento; isso não é evidência de execução no jogo.

Não existe suporte a chão móvel Sable/Aeronautics nesta fatia. As classes mecânicas não referenciam esses mods opcionais. Projetéis de mods que ignoram `ProjectileImpactEvent` exigem adaptação própria. Proteções que inspecionam o mundo já modificado ou usam APIs particulares, em vez de cancelar os eventos consultados, precisam de validação/adaptador; não há prova de compatibilidade universal com regiões protegidas.

## Roteiro de conferência após integrar o visual

1. Em terreno plano e livre, conjure a receita principal. O aviso deve mostrar a futura caixa; depois, tente andar através da frente e contornar as bordas. O corpo desenhado deve coincidir com a colisão.
2. Compare a receita sem e com Estender Tempo, Área após Erguimento/Bastião e Amplificar/Atenuar. Observe somente as dimensões, duração ou resistência de seu glifo proprietário; confira uma cobrança Ars por conjuração.
3. Lance flecha e um projétil Ars com Pierce contra a placa, depois ataque-a corpo a corpo. A placa deve desgastar/quebrar; as sobreviventes devem continuar, e projéteis atingidos não devem atravessar para executar a cauda.
4. Posicione criatura, inventário, água ou obstáculo no volume planejado. A conjuração inválida deve ser recusada antes da mana. Entre no volume durante o aviso; a subida deve cancelar. Introduza um obstáculo durante a subida e confira a remoção da placa afetada.
5. Repita em uma área protegida pelo mod efetivamente usado no servidor. Desative o glifo Bastião na configuração e confira que um livro existente também é impedido.
6. Confira expiração, logout, morte, troca de dimensão e fronteira de chunk. Após reabrir o mundo, não devem existir placas, blocos ou itens restantes.

As verificações acima são pendentes; não foram executadas por esta entrega.
