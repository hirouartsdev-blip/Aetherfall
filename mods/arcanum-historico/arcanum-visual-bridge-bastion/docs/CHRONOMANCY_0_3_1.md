# Chronomancy: auditoria e primeiro glifo temporal — 0.3.1

## Identificação do binário

Auditoria do `chronomancy-1.0.3.jar` instalado no Minezinho e da cópia em `runs/visual-smoke/mods`. SHA-256: `11D564FC31B287DA20F8C1775B8FE312CFF27514EDAF1E7DE7C6C6614EE8D1F6`. O nome do arquivo é 1.0.3, mas `META-INF/neoforge.mods.toml` declara versão interna **1.0.0** e mod ID `chronomancy`. Portanto, a compatibilidade desta etapa é com esse binário, não apenas com o texto da versão.

O manifesto exige Minecraft 1.21.1, NeoForge ≥21.1.238, Iron’s Spellbooks ≥1.21.1-3.16.3 e Curios ≥9.5.1+1.21.1. Chronomancy continua opcional para o Arcanum. Suas próprias dependências são necessárias quando ele está instalado.

Os métodos abaixo foram conferidos no bytecode do JAR. A [fonte oficial no commit 21b0a54](https://github.com/adesanyua/chronomancy/tree/21b0a54e2b9c1718a47c7b81fa7554c661259baf) também foi consultada; isso não presume que qualquer atualização futura preserve a API.

## Contrato nativo reutilizado

| Registro/classe real | API ou função |
| --- | --- |
| `ChronoMobEffectRegistry.TEMPORAL_STASIS` | `Holder<MobEffect>` para `chronomancy:temporal_stasis` |
| `com.chronomancy.effect.TemporalStasisEvents` | `initializeStasis(LivingEntity,int,float,long) -> long` |
| `com.chronomancy.temporal.TimeMagicImmunity` | `isImmune(Entity) -> boolean` |
| `TemporalStasisEvents` | `getAccumulatedDamage(LivingEntity)`, `getDamageCap(LivingEntity)` e `expireStasisIfNeeded(Entity,long)` |
| `com.chronomancy.temporal.ChronoClock` | `now() -> long`; relógio externo aos ticks da entidade |
| `com.chronomancy.effect.TemporalStasisSyncEvents` | Eventos Added/Remove/StartTracking/Login sincronizam a estase, incluindo jogadores |

O quarto argumento de `initializeStasis` é **duração**, em ticks. O retorno é a duração efetiva após resistência temporal, Borrowed Future Ward e fadiga; zero representa rejeição. A sequência nativa é adicionar o efeito e, se ele estiver presente, inicializar a estase. O addon segue esse contrato sem criar feitiço Iron’s. Veja [TemporalStasisEvents](https://github.com/adesanyua/chronomancy/blob/21b0a54e2b9c1718a47c7b81fa7554c661259baf/src/main/java/com/chronomancy/effect/TemporalStasisEvents.java#L227).

Estase nativa congela ticks de criaturas, jogadores e passageiros. Seu prazo usa relógios externos; o [mixin do servidor verifica expiração antes de cancelar o tick](https://github.com/adesanyua/chronomancy/blob/21b0a54e2b9c1718a47c7b81fa7554c661259baf/src/main/java/com/chronomancy/mixin/TemporalStasisServerLevelMixin.java). O [ChronoClock](https://github.com/adesanyua/chronomancy/blob/21b0a54e2b9c1718a47c7b81fa7554c661259baf/src/main/java/com/chronomancy/temporal/ChronoClock.java) avança em ServerTick.Pre. O Arcanum não escreve posição, rotação, gravidade ou relógio diretamente.

O dano recebido fica acumulado e é liberado ao terminar ou atingir a capacidade nativa. Isso é uma nova mecânica de combate, além da adaptação visual. Reinicializar uma estase zera seu acumulador: o glifo **não reaplica nem estende uma estase ativa**, evitando apagar dano pendente ou reiniciar fadiga. A mana de uma nova conjuração continua sob as regras normais do Ars.

As [imunidades temporais](https://github.com/adesanyua/chronomancy/blob/21b0a54e2b9c1718a47c7b81fa7554c661259baf/src/main/java/com/chronomancy/temporal/TimeMagicImmunity.java) incluem Rift Maker, Chronomaly, entidades Chronomal e ecos do chefe. A consulta prévia e o evento de aplicação nativo são preservados. Jogadores comuns podem receber estase; o glifo ignora espectadores.

## Glifo preparado

Fonte: [EffectTemporalStasis.java](../src/main/java/dev/arcanum/visualbridge/common/spell/EffectTemporalStasis.java).

| Propriedade | Valor inicial |
| --- | --- |
| ID | `arcanum_visual_bridge:glyph_temporal_stasis` |
| Ars | Efeito Tier TWO, escola Manipulation; afinidade TIME na camada de progressão |
| Mana base | 60, debitada pelo resolver Ars; forma e modificadores acrescentam seus custos normais |
| Duração pedida | 60 ticks; limite absoluto 20–120 antes das defesas temporais |
| Amplify | Até dois; níveis nativos 1–3 e capacidade padrão 8/12/16 de dano |
| Extend Time | Até três; +20 ticks por unidade de estatística Ars com a configuração padrão |
| Duration Down | Usa a estatística assinada de duração do Ars; mínimo pedido de 20 ticks |
| Configuração Ars | `potion_time=3`, `extend_time=1`, `stasis_capacity=8`, `amplify=4`; capacidade limitada a 1–32 |

O efeito resolve somente alvos vivos no servidor, nas formas Ars que produzam EntityHitResult. Não cria área ou controlador de dano próprios. Amplificação e duração são calculadas de SpellStats, incluindo os ajustes que o Ars já aplicou à receita. Registro, árvore, ícone, tradução e roteamento visual TIME são pontos de integração separados.

Sem Chronomancy, o mesmo glifo aplica **Slowness III–V** por duração limitada. Esse fallback reduz velocidade; não congela ticks nem acumula dano. Se Chronomancy estiver instalado com uma API incompatível, a aplicação é cancelada com diagnóstico, para não contornar suas imunidades através do fallback. Não se invocam GlobalTimeStopManager, mana Iron’s, provas, cooldowns Iron’s ou campos temporais de dano.

## Recursos visuais em runtime

[ChronoParticleRegistry](https://github.com/adesanyua/chronomancy/blob/21b0a54e2b9c1718a47c7b81fa7554c661259baf/src/main/java/com/chronomancy/registry/ChronoParticleRegistry.java) registra SimpleParticleType para `temporal_mote`, `temporal_trail`, `temporal_spark`, `temporal_rune`, `temporal_sand_grain`, `temporal_crack`, `temporal_wisp`, `temporal_wisp_gold`, `temporal_cloud`, `temporal_copper` e `needle_wake`, todos sob `chronomancy`.

Os [providers de ChronoParticles](https://github.com/adesanyua/chronomancy/blob/21b0a54e2b9c1718a47c7b81fa7554c661259baf/src/main/java/com/chronomancy/client/particle/ChronoParticles.java#L128) são `registerSpecial`, com partículas PhaseParticle e atlas próprio. O glifo consulta `temporal_rune` e emite seis partículas na aplicação; se esse tipo não existir, usa ENCHANT vanilla. Não registra provider duplicado nem copia atlas, shader ou textura.

O JAR contém `chronomancy:textures/particle/chrono_atlas.png`, `textures/stasis_white.png`, `textures/temporal_boundary_glyphs.png`, shaders `stasis_dial` e `stasis_echo`. Texturas e shaders isolados não reproduzem suas animações: estas dependem de estado de estase sincronizado e dos renderizadores nativos. A aplicação do efeito permite que os eventos nativos mantenham esse estado. Nada dos demais feitiços Chronomancy foi anunciado como implementado.

O orçamento nativo de efeitos cliente é 64 partículas por tick, com seleção próxima de 24 blocos. Os seis onset particles enviados pelo Arcanum são adicionais: os providers diretos não passam automaticamente pelo contador de emissões programáticas de ChronoParticles. A camada geral de voo TIME deve manter seu próprio orçamento global. Aparência com Iris/BSL exige validação real; registro existente ou chamada de renderização não prova visibilidade.

## Estado e validação pendente

Fonte do glifo e auditoria preparadas; este documento não declara aprovação em Minecraft. O teste dedicado deve conferir conjuração e débito Ars reais, efeito nativo e sincronização cliente, pausa/retorno dos ticks, prazo efetivo, capacidade e liberação de dano, reaplicação sem zerar acumulador, formas compatíveis e rejeição por imunidade. O fallback precisa de execução separada sem Chronomancy; não pode ser alegado aprovado num ambiente que só executou o caminho nativo.

Atualizações do Chronomancy devem repetir o inventário de métodos, comportamento de expiração/dano e revisão dos providers. O hash acima identifica a compatibilidade efetivamente auditada.
