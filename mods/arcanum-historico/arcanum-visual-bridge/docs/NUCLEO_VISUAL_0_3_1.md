# Núcleo visual 0.3.1

O bridge interpreta os glifos do Ars e compõe uma apresentação de fogo, gelo, natureza, sagrado, vazio ou temporal. A forma Projétil recebe modelo, rastro e impacto apropriados; efeitos mistos preservam as categorias na máscara visual. Os efeitos, a mana, a trajetória, as colisões e o tempo de expiração continuam a ser calculados pelo Ars.

## Recursos e limites

`VisualProfiles` lê a receita sincronizada, `GlyphSemantics` identifica os elementos e `ElementalProjectileRule` produz um `VisualProfile`. `ElementalStyle` usa uma máscara com FIRE=1, ICE=2, NATURE=4, HOLY=8, VOID=16 e TIME=32. O dispatcher mantém o renderer original do Ars para receitas sem regra compatível e para o bridge desligado.

O fogo reutiliza o `FireballRenderer` do Iron's. O gelo utiliza a layer pública `IcicleRenderer.MODEL_LAYER_LOCATION`, seu filho `model` e a textura `irons_spellbooks:textures/entity/icicle_projectile.png`. Natureza e sagrado têm geometria criada pelo bridge; vazio reutiliza a textura `irons_spellbooks:textures/entity/black_hole/black_hole.png` numa apresentação adaptada. As partículas usam os tipos e providers já registrados pelo Iron's. Temporal compõe um anel e ponteiro próprios, consultando em runtime a textura da agulha e partículas do Chronomancy quando disponível. Nenhum recurso dos mods originais é copiado ou incluído no JAR do addon.

As layers `acid_orb_model#main`, `guiding_bolt_model#main`, `ray_of_frost_model#main`, `eldritch_blast_model#main` e `ice_spike#main` também existem no Iron's 3.16.3. A esfera de ácido tem onze quadros, oscilando a cada dois ticks; Guiding Bolt tem sete quadros. Esses recursos oferecem alternativas futuras, mas sua presença não significa que todos estejam usados nesta implementação.

Os modelos GeckoLib de raiz, wisp, bloco de gelo e tentáculo possuem animações reaproveitáveis. Seus renderizadores originais dependem de entidades e estados próprios: raiz lê passageiro, tentáculo combina controllers com animação procedural de ossos e wisp tem IA. Uma adaptação futura deverá fornecer estado exclusivamente visual. Criar entidades de magia do Iron's para decorar uma magia do Ars poderia introduzir mecânicas extras.

O orçamento de rastro é global por tick do cliente, assim como o de impacto; adicionar elementos ou Split não concede um orçamento separado por camada. Distância e culling limitam o trabalho. Orçamento de rastro zero deve interromper as novas partículas e preservar o modelo. `EnderSlashParticle` cria partículas secundárias internamente e exige contabilização própria se for usado no futuro; `BlastwaveParticle` desenha um anel horizontal, sem orientar pela normal do impacto.

## Suíte preparada

O teste de desenvolvimento está em `src/smoke/java/dev/arcanum/visualbridge/smoke/VisualBridgeSmoke.java`. Ele só é ativado com `arcanum.smoke=true`, aceita exclusivamente o diretório `runs/visual-smoke` e cria um mundo plano com UUID novo. O source set smoke não entra no JAR de produção.

Foram preparados dezenove casos:

| Caso | Bridge | Resultado mecânico observado |
|---|---|---|
| baseline_fire / fire | desligado / ligado | Ignite num husk, mesma duração e dano de queimadura |
| split_fire | ligado | Split e Extend Time originais, duas entidades |
| fallback_harm | ligado | Harm usa a apresentação original e o dano do Ars |
| fire_harm | ligado | Ignite + Harm + Amplify; inclui gesto com braço esquerdo |
| fire_block | ligado | resolução em parede |
| baseline_ice_freeze / ice_freeze | desligado / ligado | lentidão aplicada por Freeze |
| baseline_nature_grow / nature_grow | desligado / ligado | trigo passa de age5 para age7 pelo Grow |
| baseline_holy_heal / holy_heal | desligado / ligado | vaca viva ferida recebe a cura original |
| baseline_void_wither / void_wither | desligado / ligado | debuff Wither original |
| baseline_hybrid_fire_freeze / hybrid_fire_freeze | desligado / ligado | Projectile + Split + Ignite + Freeze + Amplify |
| baseline_temporal_stasis / temporal_stasis | desligado / ligado | estase nativa do Chronomancy pelo novo glifo Ars |
| ice_zero_trail | ligado, rastro zero | modelo continua desenhado e Freeze continua funcionando |

Grow usa Sensitive na forma Projétil, pois a colisão normal do Ars atravessa plantas. O trigo começa em age5; até o menor crescimento de bonemeal o leva a age7, evitando um resultado dependente de sorte. Random ticks ficam zerados nesse mundo isolado. Heal recebe uma vaca ferida, pois o Ars causa dano ao curar mortos-vivos. A identidade administrativa do jogador tem mana positiva 2500 e afinidade arcana, eliminando a chance de nascimento sem mana da progressão.

Cada caso registra custo calculado pelo Ars e débito real, número de projéteis sincronizados, velocidade inicial, amostras de movimento, largura/altura da hitbox, `getExpirationTime()` e efeitos reais na resolução. Os pares comparam esses valores e os resultados. A velocidade de lançamento tem a imprecisão gaussiana original do Ars, portanto o teste verifica sua faixa esperada e que o movimento de cada projétil permaneça igual ao seu próprio lançamento. Não exige vetores aleatórios idênticos entre conjurações distintas. O tempo registrado é o parâmetro de expiração da entidade, não uma prova de expiração efetiva numa trajetória sem colisão.

Os contadores de voo e impacto por máscara, o contador de render do modelo, a supressão/restauração dos efeitos de resolução, a convergência da origem no ombro e a execução/liberação do gesto também são verificados. Capturas de voo e impacto têm prefixo único com modo e UUID. O caso de fogo preserva a captura lateral do gesto.

`VisualProfile.durationTicks` é um parâmetro de apresentação. A estimativa de vazio não é a duração real do Wither: o teste registra o debuff do Ars separadamente e compara os pares. Nenhuma estimativa visual deve servir para alterar o efeito real.

## Execuções com e sem shader

Os runs preparados são `runElementalSmokePlain` e `runElementalSmokeShader`. Ambos executam a mesma suíte em mundos novos; as dependências continuam originais. Para o perfil completo, use os JARs já preparados em `build/profile-test-mods` através de `-PprofileMods`, conforme os outros testes do projeto.

```powershell
./gradlew.bat runElementalSmokePlain -PprofileMods=build/profile-test-mods
./gradlew.bat runElementalSmokeShader -PprofileMods=build/profile-test-mods
```

O run shader passa `arcanum.visualShader=true`. Por reflexão nas APIs existentes do Iris, escolhe `BSL_v10.1.1 + Clrwl_1.0.5.zip`, recarrega e exige shader ativo, ausência de fallback/erro e compatibilidade confirmada pelo Colorwheel. O arquivo já deve estar em `runs/visual-smoke/shaderpacks`; o teste não baixa ou copia recursos. O run plain desliga shaders e exige que nenhum pack esteja ativo. Ao concluir, restaura as preferências originais de shader e os valores de enabled/rastro/impacto do diretório isolado.

Relatórios distintos ficam em `runs/visual-smoke/elemental-smoke-plain-report.json` e `elemental-smoke-shader-report.json`. `smoke-report.json` mantém compatibilidade com os procedimentos existentes e contém a execução mais recente. As imagens ficam em `runs/visual-smoke/screenshots` com nomes `elements-{modo}-{UUID}-{caso}-{fase}.png`.

## Estado da validação

Fonte e procedimentos preparados nesta etapa. Compilação e execuções desta suíte ainda aguardam o fechamento das alterações coordenadas. Não há declaração de PASS para 0.3.1 neste documento.

Contadores positivos comprovam que callbacks de modelo/partícula foram alcançados; eles não comprovam que o shader desenhou pixels visíveis. Após cada execução, é necessário examinar as capturas off/on e o caso zero-trail. A aprovação visual deve confirmar corpo, cor, transparência e impacto legíveis sob BSL e sem shader. Uma falha de invisibilidade exige correção do renderer; o contador sozinho não autoriza marcar o teste visual como aprovado.

Árvores, formas adicionais de conjuração, grimórios próprios, Sopro da Vida e Concentração de Mana são trabalhos separados. O núcleo fornece regras e apresentação extensíveis, sem alegar que esses pedidos já estejam concluídos.

