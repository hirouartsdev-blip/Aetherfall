# Auditoria do altar e das fontes de mana

Perfil lido: `C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0`. Nenhum arquivo do perfil, mundo ou dependência foi alterado por esta auditoria. A integração deve ser distribuída em um mod separado. O relatório JSON ao lado contém os hashes e detalhes estruturados.

## Arcane Ward 0.4.0

As fontes em `arcane-ward-restrictions-release` correspondem ao JAR instalado: o build e a instalação têm SHA-256 `117c93f7e3fe1a941a10cb58c1eb4f3ac109252ca831e4ac9f17c5a0b0898d93`.

Configuração instalada, a preservar:

| Parâmetro | Valor existente |
|---|---:|
| Capacidade da barreira | 1.600 mana |
| Raio inicial de referência | 96 blocos |
| Raio máximo | 256 blocos |
| Consumo de referência | 200 mana em 8 horas reais |
| Consumo por hora no raio inicial | 25 mana |
| Limite por dono e dimensão | 4 totens |

`WardEconomy.rate` calcula `referenceMana / (referenceHours * 3600) * (radius / defaultRadius)^2` para uma esfera. Barreiras deformadas usam a razão entre a área da casca e a esfera de referência. `WardRecord.settle` usa milissegundos reais, preserva frações `double`, desconta tempo desconectado e não desconta uma barreira desativada. A capacidade cheia dura 64 horas no raio de referência. Nenhum desses valores deve ser alterado para compensar a nova regeneração pessoal.

`arcane_ward:mana_transfer` tem custo nativo **zero**. A mana transferida é o pagamento: 20 mana por pulso de dez ticks, até 40 mana/s em 20 TPS. Uma taxa menor em TPS baixo apenas desacelera a doação; não cria saldo. O feitiço sobrepõe `getManaCost` e `castSpell`: um `SpellOnCastEvent` com custo alterado para diferente de zero impede a doação. Portanto a tabela de custos e qualquer modificador genérico devem excluir este identificador.

`WardMana.deposit` e `WardMana.transfer` são transações no servidor, protegidas contra reentrada. São verificados doador vivo, dimensão, distância, linha de visão e capacidade. Os eventos nativos precisam aprovar exatamente os valores propostos. O débito arredonda conservadoramente o saldo restante para cima; o crédito ao outro jogador arredonda para baixo. A barreira recebe no máximo o débito representável, sem multiplicador. Recipiente cheio não gasta mana do doador. Uma capacidade que muda durante aprovação resulta em nova verificação e, se necessário, restituição conservadora.

**Ponto de integração obrigatório:** `WardMana.rawSet` escreve diretamente por `ManaDataAccessor.arcaneWard$setMana`, sem passar por `MagicData.setMana`. Um livro-caixa que observe somente `ChangeManaEvent` ou `MagicData.setMana` perderá débitos e poderá restaurar mana doada. A integração usa `@WrapMethod`: liquida a regeneração antes de `deposit`/`transfer`, congela as leituras durante toda a transação nativa e adota os saldos comprometidos no `finally`. Para transferência entre jogadores, isso acontece nos dois lados, com o débito do doador persistido antes do crédito do destinatário; uma falha ao persistir o débito interrompe antes da persistência do crédito. Não creditar a proposta de `ChangeManaEvent` antes de a transação ter sido aprovada e finalizada.

O código existente assegura conservação na execução e persistência normal do mundo; ele não contém um diário transacional durável único abrangendo arquivo de jogador e arquivo da barreira para quedas abruptas. Não prometer atomicidade universal a falha de energia com base apenas no guarda de reentrada.

## Poções: proposta aprovada

Iron's Spells instalado: `1.21.1-3.16.3`. As fontes disponíveis em `references/irons-spells-n-spellbooks-1.21` e o bytecode instalado foram conferidos para `InstantManaEffect`, `GluttonyEffect` e `PotionRegistry`.

Todas as quatro poções usam o efeito `irons_spellbooks:instant_mana`. São instantâneas, com amplificadores de zero a três. A fórmula existente é:

`int((amplificador + 1) * 25 + int(manaMáxima) * ((amplificador + 1) * 0,05))`.

| Identificador da poção | Atual, máximo 50 | Atual, máximo 100 | Atual, máximo 400 | Proposta fixa |
|---|---:|---:|---:|---:|
| `irons_spellbooks:instant_mana_one` | 27 | 30 | 45 | 2 |
| `irons_spellbooks:instant_mana_two` | 55 | 60 | 90 | 4 |
| `irons_spellbooks:instant_mana_three` | 82 | 90 | 135 | 6 |
| `irons_spellbooks:instant_mana_four` | 110 | 120 | 180 | 8 |

Os valores fixos **2, 4, 6 e 8 foram aprovados pelo usuário**. Retirar a porcentagem evita que equipamento amplifique a eficiência do consumível. O ganho deve parar na mana faltante e preservar a fração existente. Com custo simples de dois a cinco, uma poção oferece uma ajuda pequena em combate. Para um máximo 400, oito pontos equivalem a 9 minutos e 36 segundos da taxa natural, e não a uma fração grande das oito horas. Para máximo 50, a mesma poção representa 16% da reserva e 76 minutos e 48 segundos naturais: isso deve ser exposto na revisão de balanceamento, pois mana fixa favorece reservas pequenas.

Receitas existentes: poção estranha + essência arcana cria I; pó de pedra luminosa cria II; fragmento de ametista cria III; agregado de ametista cria IV. Manter receitas e disponibilidade; a tarefa atual não inclui loot.

`InstantManaEffect.applyInstantenousEffect(Entity, Entity, LivingEntity, int, double)` ignora no código original o parâmetro de intensidade usado para poções arremessáveis/persistentes. A integração deve decidir e documentar explicitamente o tratamento dessas formas, em vez de transformar silenciosamente o ganho de qualquer fonte. A integração substitui somente a chamada interna `MagicData.setMana(F)V` com `@WrapOperation`, mantendo o corpo e os ganchos de início/fim `InstantRestoration` do Chronomancy. Isso evita vazar o contexto da restauração quando o tempo está parado. NPCs continuam no caminho original.

`applyEffectTick` do mesmo efeito também chama a recuperação instantânea. Isso cobre poções personalizadas, flechas e efeitos concedidos por comando que referenciem `instant_mana`; testes devem evitar deixar uma variante persistente recuperar o valor completo por tick sem limite.

## Outras rotas de ganho e gasto

| Rota | Comportamento instalado | Tratamento recomendado |
|---|---|---|
| Regeneração Iron's | `MagicManager.regenPlayerMana`: a cada dez ticks, 1% da mana máxima × atributo de regeneração × configuração | Substituir apenas regeneração natural pela taxa real; não somar as duas |
| Glutonaria | `GluttonyEffect.finishEating`: nutrição × `(4 + amplificador) × 0,5` mana ao terminar comida | Suprimir especificamente o ganho adicional por comer; fome e saturação continuam normais |
| Ampulheta de foco | `ChronoCurioEvents.onPlayerTick`: com `chronomancy:hourglass_of_focus`, ficar parado e no chão durante cem ticks enche a mana; mover/atacar/conjurar permite repetir | Redirecionar somente a chamada `MagicData.setMana` desta rota; não cancelar o método inteiro, que antes paga dívidas de vida do Chronomancy |
| Anel geminado | `GeminatedRingEvents.onSpellOnCast`: magia instantânea armazenada custa três vezes o custo do evento; eco em dez ticks usa `onCast` direto com `CastSource.NONE` | Preservar multiplicador e não descontar de novo pelo eco já pago |
| Livro atemporal | `TimelessBookCasting.onSpellCast`: custo de magia canalizada ×2; `onServerTick` processa quatro ticks extras da canalização; telecinese excluída | Preservar pulsos pagos e multiplicador; não cobrar um segundo custo genérico por segundo |
| Anel prismático | `PrismaticSchoolRing.swapSchool`: debita cinquenta mana para trocar escola | Manter custo utilitário existente, contabilizar o débito |
| Simply Swords | `ForgeHelperMethods.spendMana`: desconta o valor especificado, limita saldo a zero, sincroniza | Manter gasto de habilidade e golpes físicos disponíveis |
| RedEchoEntity | Construtor enche a mana do próprio NPC | Não alterar mana de criaturas |
| Comando administrativo | `ManaCommand`: define ou soma o valor explícito | Manter comando, não classificar como regeneração natural |
| Respawn Iron's | `ServerPlayerEvents.onPlayerRespawn`: `maxMana × manaSpawnPercent`, instalado `0,0` | Manter morte/respawn; não restaurar saldo antigo pelo livro-caixa |
| Pergaminho nativo | `CastSource.SCROLL.consumesMana()` é falso; pergaminho é consumido | Documentar a exceção existente; não cobrar um segundo custo sem decisão explícita |
| Arma imbuída | `CastSource.SWORD` consome mana porque `swordsConsumeMana=true` no perfil | Aplicar novo custo à magia, sem retirar ataque físico |

O anel e o livro do Chronomancy modificam o custo do evento. Um ouvinte final que sobrescreva indiscriminadamente o custo proposto apagaria esses modificadores. A integração deve definir o custo básico antes de os acessórios aplicarem os seus fatores, ou reconstruir esses fatores de maneira explícita e testada.

Os efeitos de equipamento/atributo são detalhados pela auditoria de Arcanum. O rastreamento adicional de todos os JARs, em `mana-gain-scan.json`, encontrou os gravadores diretos acima. O rastreamento por referência de bytecode não demonstra ausência de reflexão, scripts externos ou gravações por accessors desconhecidos; o inventário de configurações e o teste no perfil isolado complementam esse exame.

## Sincronização e frações

`MagicData.mana` é `float`; o novo cálculo acumulado pode manter precisão `double` no servidor e publicar somente o valor representável, sem descartar resíduos fracionários. O pacote nativo `SyncManaPacket` serializa um inteiro. Isso não destrói frações no servidor, mas o cliente nativo vê passos de uma unidade. Para exibir progresso fracionário da barra, usar um pacote adicional do novo mod e um ajuste do cliente; não alterar o formato do pacote de uma dependência distribuída separadamente.

## Fontes e licenças

- Arcane Ward: fontes locais e build idêntico ao JAR instalado, autoria Alan, metadado `All Rights Reserved`; usar como dependência do novo mod.
- Iron's Spells: fontes locais e métodos críticos conferidos contra 3.16.3. `LICENSE.md` local permite explicitamente addons que dependem do mod e restringe redistribuição de código modificado e de assets. O pacote do novo projeto deve conter somente código próprio, sem classes, texturas ou JARs copiados do Iron's.
- Iron's Jewelry 2.0.2 e Iron's Artifice 1.1.0: metadados instalados `All Rights Reserved`; dados e classes instalados podem ser examinados para compatibilidade, sem distribuir dependências dentro do novo JAR.
- Fontes Java completas não localizadas nesta auditoria: Chronomancy 1.0.3, Crystal Chronicles 0.1.4-alpha, Iron's Jewelry 2.0.2, Iron's Artifice 1.1.0, Simply Swords 1.70.2 e SomakeSpells 1.0.9-fix. As rotas de mana relevantes foram examinadas em bytecode/dados, mantendo os JARs intactos. Esses arquivos de dependências não fazem parte da entrega do mod de integração.

Não foram executados testes de servidor por esta subauditoria. Os resultados acima são inspeção de fonte, configuração, hashes e bytecode, e devem ser distinguidos dos testes executados pelo projeto principal.

## Limite das poções persistentes

Uma nuvem de poção persistente concede no máximo uma exposição a cada UUID de jogador. A intensidade original continua aplicada: a variante IV com intensidade 0,5 recupera quatro pontos uma única vez naquela nuvem. Reentrar na mesma nuvem não concede mais mana; outra nuvem consumida permite uma nova exposição. O marcador fica no NBT persistente da própria entidade, conservando o limite ao salvar e recarregar, sem manter jogadores ou chunks carregados. Uma primeira exposição com a reserva cheia também é consumida. O teste de runtime cobre a primeira exposição, a repetição negada e uma segunda nuvem independente.

## Compatibilidade dos descontos de equipamento

`IronsApothicManaMixin` protege somente duas transações cujo débito já foi fixado: a doação do Arcane Ward e o pagamento com cotação congelada pelo Arcanum. O ouvinte `AffixEventHandler.onChangeMana` do Iron's Apothic normalmente aplica descontos de afixos escolares ao débito, com teto original de 90%. Alterar uma doação violaria sua conservação ou faria o Arcane Ward rejeitar a aprovação; alterar uma cotação congelada faz o Arcanum rejeitar o lançamento pelo contrato exato. Nesses dois contextos, vale o débito fixado. Fora deles, o desconto original continua funcionando. O teste isolado usa um afixo real de custo de mana de Ender em uma espada mítica e o estado de canalização nativo para verificar ambos os caminhos.
