# Esmagar próprio — próxima fatia Iron

## Entrega e isolamento

Base: snapshot do core 0.4.0 em `docs/CRUSH_BASELINE_0_4_0.json`.
Branch privada: `port-irons-crush`, diretório `arcanum-irons-crush-review`.
Nenhuma alteração no core compartilhado, no perfil Minezinho, no piloto Fireball congelado ou nos fontes/JARs originais Ars/Iron.

Esta entrega deve conter **10 fontes novos `spells/crush/**`, dois hunks de registro, um guard focal da Fireball própria e um ícone original Arcanum**. O backend compilado é entrega independente NEXT 1.2.1, não código de propriedade desta fatia.

## Conjuração e reação

`arcanum:crush` adquire uma criatura pela mira, com raycast/linha de visão e distância inicial de 16 blocos × alcance. Evita aliados, alvos inválidos, PvP desativado e ausência de espaço para a massa cair.

O preparo LONG padrão de 12 ticks já é a fase MARK. Um círculo em torno da posição inicial indica o raio real de fuga e a carga. Após o término e o único pagamento, o martelo desce durante 8 ticks. Não existe outro preparo de 12 ticks depois do pagamento.

A posição X/Y/Z da marca e a altura do contato ficam congeladas por conjuração. O martelo não segue o alvo. Sair da marca no preparo recusa o lançamento sem cobrança; fuga durante a queda é um erro já pago, sem dano ou som. A fuga durante a queda é irreversível: voltar ao círculo não restaura aquele golpe.

A única tentativa de dano ocorre contra o alvo marcado, se ele ainda ocupa o círculo e a altura de contato. O sistema Iron aplica suas proteções e resistências. Som `ANVIL_LAND`, categoria BLOCKS, volume 1 e tom 0.9, somente uma vez após dano positivo confirmado por `LivingDamageEvent.Post`. Veto, dano zero, alvo escapado ou cancelamento permanecem silenciosos.

A conclusão normal da conjuração limpa seu snapshot e mantém a queda paga independente de `MagicData.isCasting`. Cancelamento anterior ao lançamento encerra apenas a marca. Morte, remoção, dimensão, chunks descarregados e descida obstruída são revalidados pelo servidor. O backend autoriza o efeito somente no callback depois da cobrança; invocação antes dessa fase não consome a ação, e callback pago repetido não rejeita o efeito legítimo.

## Parâmetros e defaults aprovados

| Parâmetro | Default / regra |
|---|---|
| Escola / raridade | EVOCATION / UNCOMMON |
| Nível máximo | 1 neste lote |
| Mana básica | 40; custo por nível 0 |
| Recarga | 2 segundos, configuração nativa Iron |
| Preparo / queda / resultado | 12 / 8 / 6 ticks |
| Dano básico | 3 × fatores nativos Iron |
| Aquisição | 16 blocos × alcance |
| Tamanho | 0.5–2×; corpo e raio, sem aumentar dano |
| Alcance | 0.5–3×; aquisição inicial |
| Passos / padrão | 0.1 / 1× |
| Raio | 0.85 × tamanho, limitado pelo máximo configurado 5 |
| Cotação | backend: ceil(baseIronMana × (0.5 + 0.5 × tamanho² × alcance)) |

Zero de mana nativo permanece zero. A spell lê os parâmetros configurados pelo sistema `SpellConfigManager`; não cria outra conta de mana.

Os defaults 40/16/2s/nivel1 são decisões explícitas do designer: 40 corresponde ao total da receita antiga Projétil10 + Crush30, alcance/recarga seguem referências nativas; não se afirma que esses valores pertenciam ao controller antigo ou à mineração SpectralHammer. Dano 3 e tempos/raios foram identificados no trabalho anterior.

Os parâmetros adicionais são registrados em `RegisterConfigParametersEvent`: `arcanum:crush_preparation_ticks`, `crush_fall_ticks`, `crush_result_ticks`, `crush_mark_radius`, `crush_maximum_radius`, `crush_acquisition_range`, `crush_base_damage`, `crush_base_mana`. O raio básico conserva os limites 0.25–4 e o máximo conserva 0.5–12.

## Registros e pontos de integração

Aplicar os hunks no estado corrente dos registros, sem substituir os arquivos completos quando outra fatia já acrescentou Furacão.

- `ArcanumSpellRegistry.CRUSH`: `ArcanumCrushSpell`, ID `arcanum:crush`.
- `ArcanumEntities.CRUSH`: `ArcanumCrushEntity`, ID `arcanum:crush_mark`, noSave/noSummon, tracking 8 e update 1.
- NeoForge.EVENT_BUS: `CrushCastController.class` e **`CrushImpact.class`** uma vez. Sem o segundo, o golpe não confirma dano/som.
- `CrushSpellClient` registra o renderer automaticamente no bus MOD somente em Dist.CLIENT.
- `CrushSpellConfig` registra parâmetros no bus de jogo automaticamente.
- Ícone: `assets/arcanum/textures/gui/spell_icons/crush.png`, PNG original de 16 pixels já existente, hash F5D4ED430D2D27340D5A8580D13BD0C06ABBC84BA7B9CBC26968BB9C3D78980E. Não exige alias/mixin do ícone Fireball.
- Integrador acrescenta traduções `spell.arcanum.crush` = `Esmagar` / `Crush` e comando `/arcanum testar crush`; proposta de slot 1, nível 1.

Texturas do corpo são materiais vanilla; a runa usa a textura SpectralHammer instalada por referência. Não instancia a spell ou entidade nativa de mineração, não copia recursos Iron e não modifica o terreno.

## Arquivos próprios

1. `crush/ArcanumCrushSpell.java`
2. `crush/CrushCastController.java`
3. `crush/CrushTargeting.java`
4. `crush/CrushSpellConfig.java`
5. `crush/ArcanumCrushEntity.java`
6. `crush/CrushImpact.java`
7. `crush/CrushRules.java`
8. `crush/client/ArcanumCrushRenderer.java`
9. `crush/client/CrushHammerMesh.java`
10. `crush/client/CrushSpellClient.java`

Dois arquivos de registro recebem hunks: `spells/ArcanumSpellRegistry.java` e `spells/ArcanumEntities.java`. `spells/ArcanumFireballSpell.java` recebe somente o guard da fase paga e a proteção de callback repetido, aprovado pelo designer para todas as spells próprias. Mais o PNG citado. Manifesto da entrega registra hashes exatos e o backend requerido.

## Verificação e limites

- Primeiro `assemble --offline`: PASSOU em 34 segundos.
- Revisão de espaço e contato vertical: `assemble --offline` PASSOU em 17 segundos.
- Revisão final da autorização pós-pagamento: `assemble --offline` PASSOU em 21 segundos.
- Java 21, NeoForge 21.1.257, Iron 1.21.1-3.16.3; classpath sem Ars/Sable/Aeronautics.
- Nenhum teste automatizado, Minecraft, servidor dedicado, multiplayer ou captura executado nesta rodada, conforme a ficha do lote.
- Dois avisos de API de assinatura do bus MOD deprecada apareceram, sem erro de compilação.
- Dano nativo Iron aplica armadura/resistência/proteções, diferente do antigo dano Ars que ignorava armadura. A antiga amplificação e multiplicação submersa não entram neste nível único aprovado.
- Som e aparência ainda precisam de validação dentro do jogo. A marca é um círculo plano; terreno desnivelado pode afetar sua legibilidade.
- A ação afeta somente o alvo adquirido, não criaturas que entrarem depois no círculo.
- Alterações de outro mod entre a validação final, o débito e o lançamento podem recusar o efeito depois de pagamento; não há reembolso artificial.

## Roteiro manual depois da integração

1. Equipar grimório com `arcanum:crush`, mirar criatura a menos de 16 blocos e conjurar: marca 12 ticks, queda 8, dano e bigorna uma vez.
2. Repetir tecla durante carga: cancelar sem massa, dano ou som.
3. Alvo sai do círculo durante carga: não lançar nem cobrar. Durante queda: martelo cai no lugar inicial e erra sem som.
4. Testar fuga vertical, alvo morto, troca de dimensão, grimório removido e mana insuficiente antes do fim: nenhuma confirmação indevida.
5. Testar alvo sob teto e colocar bloco no caminho durante carga/queda: recusa ou erro silencioso, sem quebrar blocos.
6. Alterar tamanho e alcance separadamente no editor: corpo/círculo e aquisição mudam; dano básico fica igual. Conferir cotação/mana nativa.
7. Testar aliado, PvP desativado, dano vetado por evento e alvo resistente: respeitar proteções e som apenas após dano positivo.

Este roteiro é proposto. Nenhum desses passos foi executado dentro do Minecraft nesta entrega.
