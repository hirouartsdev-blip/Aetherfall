# Auditoria Arcanum, árvore, equipamentos e rotas auxiliares de mana

Inspeção somente leitura do perfil `C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0`, em 18/10/2026. Nenhuma configuração, JAR ou mundo desse perfil foi modificado. Este documento registra o comportamento instalado, não afirma que todos os pontos abaixo já foram corrigidos no novo mod.

## Versões e fontes exatas

| Componente instalado | Fonte local correspondente | Verificação |
| --- | --- | --- |
| Arcanum 1.21.1-0.4.18 | `D:\ALTERAÇÕES DE MODS\mine magic\arcanum-irons-next-integration\src\main` e `build\libs\arcanum-1.21.1-0.4.18-sources.jar` | O JAR compilado nessa pasta é byte a byte igual ao instalado: SHA-256 `4abc2175bf206f3d17e406da583a6bd44c276f79ccb1b1208a8d190057d862a8`. |
| Passive Skill Tree 1.21.1-1.0.3-arcanum.6 | `D:\ALTERAÇÕES DE MODS\mine magic\passive-skill-tree-runtime\src\main` | O JAR compilado nessa pasta é byte a byte igual ao instalado: SHA-256 `fcfa91850eabaf1207a77e8d4ab631189042d63d8f48459faeb108340c5d9d9a`. |
| Iron's Spells 1.21.1-3.16.3 | `references\irons-spells-n-spellbooks-1.21` (referência; exigir conferência por classe/versão antes de usar) | Assinaturas usadas na inspeção também conferidas diretamente no JAR instalado. |

As pastas `arcanum-irons-core` (0.4.0), `arcanum-mana-review` (0.3.3/Ars Nouveau) e `arcanum-irons-mana-color` são etapas anteriores. Não são o código autoritativo para este perfil. Não integrar novamente o antigo sistema Ars/CapabilityRegistry/ManaRegenCalcEvent: ele criaria outra reserva ou regeneração fora do Iron instalado.

As configurações efetivamente encontradas estão em `config\`; não foram encontrados arquivos relevantes em `saves\*\serverconfig`. As opções Iron observadas são `manaRegenMultiplier=1.0`, `manaSpawnPercent=0.0`, `swordsConsumeMana=true`, `creativeMana=false`, `creativeCooldowns=false`. A pasta `config\somakespells\balance\armors.toml` possui substituições de reserva por peça (entre elas 125 e 200). A nova economia deve ler o atributo resolvido, não supor 100 ou 400 fixos.

## Reserva de nascimento e personagens sem mana

`dev.arcanum.irons.manabirth.ManaBirthController` é o proprietário do potencial de nascimento. `profileFor(ServerPlayer)` recupera `ManaBirthProfiles`, persistido por mundo/UUID em `data/arcanum_mana_birth.dat`; migra o legado `arcanum_mana_origins.dat` e não sorteia novamente a cada sessão. `hasMana(ServerPlayer)` é a consulta pública compatível.

`apply(ServerPlayer,ManaBirthProfile)` fixa o **valor base** de `AttributeRegistry.MAX_MANA` no potencial salvo. Modificadores de equipamentos/árvore continuam somando à base. Para perfis permanentemente sem mana, aplica `arcanum:no_mana_empty_reserve` com multiplicador total -1, mantém reserva zero e preserva compensações de dano, velocidade e progressão física. Não substituir o atributo base nem preencher automaticamente esses perfis.

Eventos registrados: `PlayerLoggedInEvent`, `PlayerEvent.Clone`, `PlayerRespawnEvent`, `PlayerChangedDimensionEvent`, e `PlayerTickEvent.Post` a cada 20 ticks, todos na prioridade HIGHEST; `SpellPreCastEvent` HIGHEST cancela magias inclusive pergaminhos para quem não nasceu com mana; `ChangeManaEvent` LOWEST força zero para esse mesmo caso. A economia deve ficar depois da atribuição de nascimento no login, e respeitar o zero também em poções, sono e crédito offline. Não alterar nem sortear de novo o perfil ao morrer/reviver.

`ManaFamiliarController` e o sistema de cores apenas leem a reserva e sincronizam aparência. Não concedem mana. `NativeBookRuntimeProbe` e `PortalRuntimeProbe` contêm `setMana`, mas ficam atrás de propriedades de teste explicitamente ativadas; não são regeneração normal.

## Custos e proteção de pagamento do Arcanum

O Arcanum mantém cotações congeladas por grimório. Isto interfere diretamente em qualquer rebalanceamento:

1. `TuningService.prepareCast(...)` obtém o custo nativo e chama `TuningCatalog.quote(ResourceLocation,int,SpellParameters)`; o resultado fica em `TuningCastSnapshot.manaCost`.
2. `NativeSpellLifecycleMixin` trata fireball nativo; `NativeTuningLifecycleMixin`/`NativeTuningDispatcherMixin` tratam os demais controles suportados. Eles substituem as consultas de custo em `AbstractSpell.canBeCastedBy` e `castSpell` pelo snapshot.
3. `NativeFireballPayment.approveEvent/beforePayment/afterPayment` e `NativeTuningPayment.approve/beforeDebit/afterDebit` exigem exatamente o mesmo custo, saldo anterior e débito. Se um listener alterar apenas `SpellOnCastEvent.manaCost`, a magia do grimório será rejeitada. Se outro listener inserir regeneração entre captura do saldo e débito, também pode rejeitar.
4. `TuningService.executeNativeCast` conserva um adaptador de piloto com uma cobrança/evento; não é autorização para cobrar novamente no novo mod. Recasts nativos podem ser gratuitos e pergaminhos usam `CastSource` que não consome mana.

Integração recomendada: alterar o custo nativo configurado por magia e a cotação Arcanum antes de congelar o snapshot, preservando multiplicadores por parâmetros de poder/área/duração. O método `TuningCatalog.quote` é um ponto estreito para ajustar a **cotação**, não o saldo. Não aplicar desconto apenas no evento, nem corrigir o saldo após a magia. Não retirar as guardas de pagamento. Testar livro nativo, grimório com parâmetros, pergaminho e canalização separadamente.

Foi identificado um conflito anterior à economia: Iron's Apothic `AffixEventHandler.onChangeMana` dá desconto de até 90% na queda do saldo durante uma magia, depois de Arcanum congelar a cotação. As guardas de Arcanum rejeitam o resultado diferente do preço aprovado. A integração fornece `ManaPaymentContext.frozen(ServerPlayer)`, que consulta somente as APIs públicas `NativeFireballPayment.current(player)` e `NativeTuningPayment.current(player)`, sem alterar estado. Durante essa transação específica, o preço congelado do grimório prevalece sobre o desconto tardio do affix. O desconto normal Iron continua fora desse contexto. Essa escolha impede falha de efeito por pagamento divergente e deve constar das instruções; não significa suporte ao desconto do affix dentro da cotação do grimório. Nenhum validador de Arcanum deve ser afrouxado para aceitar saldo arbitrário.

## Árvore e equipamentos

No JAR Arcanum foram identificados **131 recursos de habilidades** que modificam `irons_spellbooks:max_mana`, **131** que modificam `irons_spellbooks:mana_regen`, e cinco de `arcanum_visual_bridge:mana_efficiency`. Esses números contam arquivos, não habilidades simultaneamente adquiridas. Inventário completo: `mana-resources.json`.

- `core_mana_1..5`: +15 de mana máxima cada; os ramos expandidos têm adições de 2, 4 ou 8.
- `core_regeneration_1..5`: +0,3 no atributo de regeneração cada; ramos expandidos usam +0,005, +0,01 ou +0,02.
- `core_efficiency_1..5`: +0,02 em `arcanum_visual_bridge:mana_efficiency`. `LegacyTreeAttributes` registra esse atributo (limites 0 a 0,5), mas nenhum consumidor Java foi encontrado nesta versão Iron. Portanto o bônus legado de eficiência não deve ser descrito como desconto já ativo sem teste de execução. O mesmo cuidado vale aos atributos legados de eficiência elemental.
- O código de compatibilidade `daripher.skilltree.compat.ironsspellbooks.IronsSpellbooksCompat` concede seleção de magia e modifica nível; `ManaLevelFunction` só consulta o saldo/percentual. Não há outro `setMana/addMana` direto no Skill Tree instalado.

A varredura de referências de atributos encontrou reservas/regeneração em: Iron (armaduras, grimórios, anéis, cajados e upgrade orbs); Chronomancy (ClocksmithArmor, TimeManagementSpellBook); Crystal Chronicles (AnimatedSpellArmor, CCStaffTiers e CCWeaponTiers); SomakeSpells (armaduras, livros, cajados, EnderCorruptionEffect e AttributeHandler); Wind Spellbooks (ModItemsRegistry). `mana-callsites.json` enumera classes e campos exatos.

Dados de Iron's Apothic 2.2.6 também afetam a reserva: affix `magic_weapons/attribute/capacity`, affix `restorative`, gemas lunar/ballast/solar/blood_lord e outros bônus condicionais. Joalheria do Iron usa material `arcane` (+50 máxima) e `rune_arcane` (+25). Upgrade orb de mana dá +50. Só dados de Tetra ou de mods ausentes não provam compatibilidade ativa; verificar condição/mod instalado.

A regeneração nova de oito horas deve substituir a **rota natural** do Iron, em vez de se somar a `MANA_REGEN`, suas skills, affixes, gemas, efeitos e equipamentos. Mantendo a regra exata pedida, esses bônus antigos de regeneração deixam de acelerar essa rota; atributos de reserva máxima continuam válidos. Isso precisa ser explicado ao jogador, pois descrições legadas podem continuar anunciando bônus de regeneração que a nova economia deliberadamente não usa.

Mudança de capacidade: liquidar tempo pela capacidade histórica anterior; não recalcular passado com a capacidade recém-equipada; preservar saldo absoluto, limitado ao novo máximo; aumento de capacidade nunca preenche a diferença. Para offline, usar a capacidade persistida e taxa normal, sem fome, conforme confirmação do usuário. Uma estratégia conservadora para mudança não observada é limitar a base do ganho à menor entre capacidade salva e atual.

## Rotas auxiliares observadas diretamente no bytecode

| Rota | Comportamento instalado | Tratamento recomendado |
| --- | --- | --- |
| `com.chronomancy.item.ChronoCurioEvents.onPlayerTick(PlayerTickEvent.Post)` | Com `HOURGLASS_OF_FOCUS` equipado, permanecer imóvel e no chão por 100 ticks executa `MagicData.setMana(MAX_MANA)`. Mover reseta o contador e permite encher novamente. É uma recuperação total em ~5 segundos a 20 TPS. | Interceptação estreita apenas desse `setMana`, preservando dano adiado, cooldowns e todo o restante do método. Desativar esse preenchimento para não anular as oito horas; não reduzir qualquer ganho genérico. Evidência: `chronomancy-curios.javap.txt`. |
| `crystal_chronicles...PrismaticSchoolRing.swapSchool(ItemStack,Player)` | Exige e debita 50 pontos para mudar a escola do anel. | Consumo utilitário, não regeneração; preservar ou listar para decisão de custo, sem capturá-lo como poção. |
| `net.sweenus.simplyswords.neoforge.ForgeHelperMethods.spendMana(LivingEntity,float)` | Débito direto, clamp zero e sincronização; `hasEnoughMana` faz checagem. Configuração enumera 49 habilidades com custos próprios (incluindo 0, 3 e até 150). | Preservar golpe físico básico. Caso sejam rebalanceadas habilidades de arma, modificar conjuntamente consulta, checagem e débito com tabela individual; não supor que passam por AbstractSpell. Evidência: `simplyswords-forgehelper.javap.txt`. |
| `somakespells...RedEchoEntity` construtor | Enche o MagicData do próprio NPC usando o máximo do NPC. | Não interferir; não é ganho do jogador. Evidência: `somake-red-echo.javap.txt`. |

Outras duas rotas Chronomancy foram comunicadas pela auditoria paralela e devem ser conferidas no relatório correspondente: Geminated Ring multiplica o custo inicial por três e executa eco direto posteriormente; Timeless Book multiplica custos canalizados por dois e acelera pulsos. Não sobrescrever o evento depois desses multiplicadores sem integrá-los à cotação.

Inspeção adicional: `PersonalTimeMana.onMagicTick` repete `MagicManager.regenPlayerMana` para simular o tempo pessoal acelerado; a substituição da rota natural precisa cobrir também essas chamadas, sem repetir a recuperação real por pulso. `WorldStopEvents.onChangeMana` cancela aumentos do conjurador durante a parada do tempo, exceto quando `InstantRestoration.applying()` está ativo ou o conjurador está dentro de uma TimeIsland. Essa é uma regra de magia temporal, não uma segunda regeneração. Preservar a decisão de cancelamento mantém a pausa de recuperação durante WorldStop; qualquer mudança deve ser deliberada e limitada ao contexto, sem desativar os eventos globais de mana. Evidências: `chronomancy-personaltime.javap.txt` e `chronomancy-worldstop.javap.txt`.

## Licenças e limites da inspeção

Metadados do JAR instalado: Arcanum `Private personal addon` (autor Alan); Iron's Spells `All Rights Reserved`; Skill Tree `MIT`. Não copiar classes, recursos ou trechos de implementação Iron para o novo JAR. As chamadas públicas e os pontos de mixin podem ser usados para interoperabilidade, mantendo as dependências externas intactas e sem redistribuir seus JARs. O novo código deve ser original. Arcanum já inclui avisos separados LGPL de uma textura de bestiário IceAndFire; essa textura não é necessária para economia de mana e não deve ser copiada.

Inventários estáticos não provam ausência universal de alterações por reflexão, recursos fornecidos por datapacks externos ou futuras versões. A enumeração `mana-callsites.json` cobre chamadas diretas no constant pool dos JARs instalados; mixins que apontam para chamadas por strings precisam de inspeção complementar. `mana-resources.json` contém os recursos localizados nesta instalação, inclusive conteúdo condicional de mods que podem não estar ativos. O teste em execução deve confirmar eventos finais e dependências efetivamente carregadas.
