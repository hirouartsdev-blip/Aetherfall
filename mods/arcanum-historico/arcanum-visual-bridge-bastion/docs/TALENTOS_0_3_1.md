# Talentos de Arcanum 0.3.1

O menu nativo de talentos agora separa vida, movimento, armas, mana, controle do vento e cada elemento. São **19 árvores e 301 talentos**, com progressões curtas e bônus pequenos. Os 81 talentos anteriores continuam com os mesmos identificadores e bônus, para preservar os aprendizados dos mundos existentes.

Abra a seleção de árvores do Passive Skill Tree. Cada árvore de Arcanum aparece como um quadrado com um item e uma cor próprios; passe o cursor para ler o nome. A seleção usa uma grade de até seis colunas. Ícones de outros mods continuam usando o seletor original. Os itens são renderizados a partir dos registros já instalados, sem copiar texturas.

## O que cada árvore oferece

| Árvore | Talentos | Bônus reais |
| --- | ---: | --- |
| Vida e defesa | 26 | Vida máxima fixa e percentual, armadura e resistência naturais, recuperação periódica de vida |
| Agilidade | 16 | Velocidade, altura do salto e redução do dano de queda |
| Armas | 26 | Força física e ramos condicionais para espadas, machados, tridentes e arcos |
| Mana e conjuração | 16 | Reserva e regeneração de mana do Ars Nouveau, eficiência de mana do Arcanum |
| Controle do vento | 21 | Força e duração nos serviços de vento do Arcanum |
| Cada uma das 14 escolas | 14 | Um início, dez níveis de eficiência e três descobertas de glifos |

As escolas independentes são Fogo, Gelo, Natureza, Vento, Água, Sagrado, Vazio, Eletricidade, Terra, Gravidade, Invocação, Necromancia, Arcano e Temporal.

Todos os talentos mágicos, inclusive seus inícios e descobertas, exigem `mana_access ≥ 1`. O port privado aplica essa exigência também no Criativo. Os talentos físicos continuam disponíveis a quem nasceu sem mana; nenhum deles muda a categoria de nascimento.

## Bônus e limites

Os novos talentos de vida percentual acrescentam 1% por nó; os de armadura acrescentam 0,25 e os de resistência acrescentam 0,10. Cada nó de recuperação restaura 0,05 de vida a cada 40 ticks, usando o bônus nativo `skilltree:healing` e sua exaustão alimentar normal quando o jogador está ferido. Os cinco somam 0,25 de vida a cada dois segundos. Não foi criado um atributo sem efeito para simular regeneração.

Os novos nós de salto acrescentam 1% por nó. A redução de queda é 2% por nó, condicionada ao dano de queda. Os ramos de armas acrescentam 2% de dano por nó, com condições nativas de tipo de equipamento e de dano corpo a corpo ou projétil. A condição nativa verifica **uma das mãos**, e pode somar tipos diferentes se houver uma arma em cada mão. Ela não identifica qual mão realizou o ataque e não acrescenta ataques de mão secundária ou combate de duas mãos. Espadas e machados reconhecem as classes e tags aceitas pelo port; tridentes e arcos usam seu reconhecimento nativo.

Os 81 bônus existentes foram preservados: os primeiros níveis das 13 escolas anteriores continuam acrescentando 2%, 3% e 5%. Os novos níveis 4 a 10 acrescentam 0,5% cada, o início acrescenta 0,5% e cada descoberta acrescenta 1%. Cada uma dessas árvores completas representa 17 pontos percentuais de eficiência elemental, sujeitos ao cálculo e aos limites do serviço de mana do Arcanum. Na nova árvore Temporal, todos os dez níveis acrescentam 0,5%; com início e descobertas, ela soma 8,5 pontos percentuais. Os novos níveis 6 a 10 de força e duração do vento acrescentam 1% cada; os primeiros cinco mantêm seus 5% anteriores.

## Descobertas de glifos

A descoberta ocupa um nó próprio, fora da linha de bônus percentuais. O primeiro fica depois do nível 3 da escola, o segundo depois do nível 6 e o terceiro depois do nível 9. Os níveis numéricos continuam pela sua sequência, sem conceder glifos por si mesmos. Cada descoberta tem um bônus real de 1% de eficiência e o mesmo requisito de mana inata.

Contrato usado pelo módulo de progressão de glifos no servidor:

| Nó | Conexão anterior | Tag | Tier do Ars |
| --- | --- | --- | ---: |
| `school_<element>_discovery_1` | `school_<element>_3` | `arcanum_glyph_discovery_1` | 1 |
| `school_<element>_discovery_2` | `school_<element>_6` | `arcanum_glyph_discovery_2` | 2 |
| `school_<element>_discovery_3` | `school_<element>_9` | `arcanum_glyph_discovery_3` | 3 |

O namespace é `arcanum_visual_bridge`. Os valores de `<element>` são `fire`, `ice`, `nature`, `wind`, `water`, `holy`, `void`, `lightning`, `earth`, `gravity`, `summoning`, `necromancy`, `arcane` e `time`. A implementação do desbloqueio consulta os tiers reais do Ars; a validação em Minecraft do conjunto desta versão ainda está pendente. Furacão tem progressão própria e não deve ser concedido automaticamente por esses nós.

Temporal usa `time_efficiency`, ligada ao serviço de magia temporal. No catálogo previsto para esta etapa, Estase Temporal é tier 2: a descoberta 2 fica depois de seis níveis de estudo. As descobertas 1 e 3 continuam tendo seu bônus de eficiência, e suas descrições deixam claro que o catálogo atual não possui um novo glifo temporal desses níveis. Elas não prometem glifos inexistentes.

## Identificadores e preservação de mundos

| ID da árvore | Início | Primeiro ramo existente |
| --- | --- | --- |
| `arcanum_core` | `core_root` | `core_vitality_1` |
| `arcanum_agility` | `agility_root` | `core_agility_1` |
| `arcanum_weapons` | `weapons_root` | `core_strength_1` |
| `arcanum_schools` | `schools_root` | `core_mana_1`, `core_regeneration_1`, `core_efficiency_1` |
| `arcanum_wind_control` | `wind_control_root` | `core_wind_power_1`, `core_wind_duration_1` |
| `arcanum_element_<element>` | `school_<element>_root` | `school_<element>_1` |

Os dois IDs antigos de árvore foram reaproveitados para Vida e defesa e Mana e conjuração. Os IDs dos talentos aprendidos são globais no PST: movê-los para uma árvore separada preserva seu aprendizado e modificador. Nenhum atributo, valor, operação ou ID de modificador dos 81 nós antigos foi alterado. Novos inícios custam um ponto quando aprendidos; mundos antigos podem alcançar o novo início pela conexão de um primeiro nó já aprendido, conforme as regras nativas.

## Verificação desta alteração

O gerador `scripts/Generate-Talents.ps1` já passou pela validação estática: 19 árvores, 301 nós, 42 descobertas, preservação dos 81 IDs e bônus anteriores, arrays nativos, ausência de IDs ou associações duplicadas, um início por árvore, conexões locais, caminhos sem ciclos, posições dentro dos limites, ausência de sobreposição e requisitos de mana nos nós mágicos. Os JSONs também foram lidos novamente depois da gravação. As traduções de talentos são mescladas com os idiomas existentes, preservando as demais mensagens.

O build completo do port privado `.4` concluiu com sucesso. Seu JAR está preparado em `local-optional-mods`, com SHA-256 `9FE03F51714716492A7808F6336497322247649BFF71823FCCB9A9B1FC34ADF1`. A cópia de desenvolvimento `.3` foi guardada em `build/previous-local-optional`; os JARs originais de `build/libs` foram preservados. Essa preparação não instalou o mod no perfil pessoal.

O menu alterado pertence ao **port privado completo do Passive Skill Tree**, versão `1.21.1-1.0.3-arcanum.4`, e não a um JAR separado de interface. Os arquivos alterados nele são `SkillTreeSelectionButton.java`, `SkillTreeSelectionScreen.java` e `gradle.properties`. Não há alegação de PASS em Minecraft nesta documentação enquanto esse teste não for concluído.

## Casos preparados no teste de código

`ProgressionSmoke.java` recebeu fases adicionais depois das verificações anteriores, sem substituir o teste de nascimento, morte, espírito e ferramenta de diagnóstico. As fases novas estão implementadas, **ainda aguardando compilação e execução do conjunto**:

- Aprendizado por `LearnSkillMessage` nativo: tentativas de pular para a descoberta com zero, um ou dois estudos são negadas sem consumir pontos; três níveis percentuais isolados ainda não concedem glifos.
- Descobertas nativas de Fogo tier 1 depois do nível 3, Fogo tier 2 depois do nível 6 e Invocação tier 3 depois do nível 9, comparando o catálogo e os tiers reais instalados. Uma descoberta repetida não cobra outro ponto. Um glifo aprendido por outro caminho é preservado.
- Cem reconciliações consecutivas em cada descoberta, sem aumentar `knownGlyphs`, o bônus nativo de mana por glifos ou o contador de desbloqueios. As capacidades Ars e PST do cliente devem corresponder ao servidor, inclusive pontos e bônus de mana.
- Origem `NO_MANA` não recebe novos glifos ao reconciliar descobertas previamente aprendidas. No Criativo, os pedidos de talentos mágicos permanecem negados, enquanto vida e armadura continuam disponíveis. O reset nativo de talentos não apaga as descobertas permanentes do Ars.
- Vida máxima fixa e percentual, armadura e resistência são medidas nos atributos reais do jogador. O bônus de espada é medido em dano real sobre uma criatura, comparando espada, graveto e espada na mão secundária. A última comparação verifica precisamente a limitação documentada da condição nativa.
- Recuperação periódica medida na vida real durante 80 ticks de jogador, com a regeneração natural vanilla desativada apenas no mundo isolado. Um nó deve curar 0,10 de vida nesse intervalo.
- Seleção nativa deve expor 19 botões com `ItemStack` válido, dentro da área visível, e salvar a captura `arcanum-19-tree-selection.png`.

Os pontos e o estado inicial de glifos são fixtures administrativas somente do novo mundo de teste. A aprendizagem percorre os packets nativos; não há desbloqueios falsos no cliente ou alteração do perfil pessoal. A captura usa contagem de frames para fechar o menu mesmo se a tela nativa pausar o servidor integrado.

