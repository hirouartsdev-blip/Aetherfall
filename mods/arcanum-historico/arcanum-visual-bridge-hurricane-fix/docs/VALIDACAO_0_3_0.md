# Validação da etapa 0.3.0

Os testes usam Minecraft 1.21.1, NeoForge 21.1.257 e mundos novos no diretório isolado `runs/visual-smoke`. Nenhum teste abre saves do Minezinho. Os JARs do perfil foram comparados ao staging; 123 arquivos estavam presentes no perfil antes desta instalação, sem dependências ausentes ou alteradas no teste.

## Mana e árvores nativas

`progression-final/report.json` e suas capturas verificam a integração real com Ars e Passive Skill Tree: identidade por UUID, SavedData, reserva grande, multiplicador nativo, origem sem mana, conjuração bloqueada, compra de ponto com XP, pontos/caminhos/duplicatas/requisitos, atributos reais de mana/regeneração/custo/vento e morte/respawn reais. Os 81 nós são carregados por `SkillsReloader` e `SkillTreesReloader` nativos. Os talentos físicos permanecem acessíveis para a origem sem mana; os mágicos são recusados inclusive no Criativo.

A reserva de 250.000 e o multiplicador que produz 312.500 são fixtures administrativas, não valores padrão para a categoria deus. O teste confirma que recalcular repetidamente não infla a reserva. Os 28 testes unitários incluem um milhão de sorteios e verificam raridade, variação, identidade permanente, descontos e escala limitada.

O Allay é renderizado sem criar uma entidade no servidor. As imagens mostram a cor individual, olhos, um único par de membranas animadas e o tamanho normal reduzido para 66%. A rotação é comparada à direção do proprietário após ele girar. A revelação temporária se encerra e recupera a preferência anterior de ocultação. A configuração do port privado não lança a exceção de descarregamento ao fechar o mundo.

## Vento e furacão

`wind-final/report.json` cobre o botão de uso normal, grimório Ars, consumo real, criaturas e o backend Sable. A bordo, o convés inicialmente inclinado em 15° conserva sua inclinação e não ganha velocidade angular da reação. Fora do convés, uma força excêntrica pode girar o casco. O esgotamento debita 100 de mana em 400 ticks, encerra servidor/cliente e exige soltar o botão antes de tentar reiniciar. A fixture cancela apenas a gravidade dos pequenos conveses para isolar propulsão; não impõe sua orientação ou velocidade horizontal.

`tornado-final/report.json` cobre lançamentos Ars pagos por Projétil e Toque, modificadores, maestria e recusa de receita bloqueada antes da cobrança. Criaturas orbitam e sobem; no topo são lançadas enquanto o campo ainda está ativo. Placas soltas sobem, o golem pesado não recebe a mesma sustentação e uma estrutura Sable sobe sob sua gravidade/massa reais. Esse teste não aplica suporte ou propulsão artificial ao corpo Sable. A apresentação é feita de partículas brancas.

Após esses testes, os ajustes solicitados do tamanho, asas e olhos mudaram somente `ManaSpiritVisuals`, sua classe interna de estado, `ManaSpiritWings` e `ManaSpiritTexture`. A comparação binária dos JARs fica no manifesto. Todo código de mana, rede, vento, furacão, Sable e dados de talentos permaneceu idêntico; o teste de progressão/renderização foi repetido com o JAR final. Os hashes dos artefatos usados em cada teste ficam junto aos relatórios.

## Atalhos no Minezinho

A barra de mana do Iron's foi ocultada pela opção nativa `UI.ManaBar.manaBarDisplay = "Never"` no perfil, mantendo a barra do Ars. Somente essa opção mudou; o backup e os hashes estão em `MANA_HUD_INSTALLATION.json`. O código nativo do Iron's retorna falso para a exibição nesse modo. Essa alteração de configuração foi conferida no arquivo, sem uma nova captura da interface no jogo.

H, P e O já são usados por outros menus nesse perfil. Remapeie os controles Arcanum e `Open Skill Tree` em Controles para evitar sobreposição. Para o espírito, os comandos `/arcanum spirit toggle` e `/arcanum spirit reveal` funcionam sem depender dos atalhos. `/arcanum profile` mostra a origem e reserva reais. A árvore mantém a interface do Passive Skill Tree; seu botão de seleção permite escolher as duas árvores Arcanum.

## Limites da evidência

Os testes usam um servidor integrado e um cliente real. Não são prova de multiplayer dedicado, compatibilidade universal de mods ou ganho percentual de desempenho. Capturas e relatórios anteriores a uma correção são preservados em diretórios identificados. A versão ampla de 150/250 nós, o editor avançado, outras maestrias, novos grimórios e furacões elementais continuam etapas seguintes.
