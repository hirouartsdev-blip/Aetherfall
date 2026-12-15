# Mana de nascimento e talentos — Arcanum 0.3.0

A origem é sorteada uma única vez por jogador e mundo. O servidor salva UUID, reserva de nascimento, categoria, cor, afinidade e preferência de visibilidade em `data/arcanum_mana_origins.dat`. Morrer, trocar de dimensão, voltar ao servidor ou atualizar o addon não sorteia outra origem. A quantidade atual, a reserva utilizável e a barra continuam pertencendo ao Ars Nouveau.

As cinco categorias são **sem mana**, **normal**, **acima da maioria**, **muita mana** e **deus**. Nenhuma categoria recebe uma quantidade fixa ou um pacote de valores predeterminados. Uma distribuição contínua, relativa à reserva inicial configurada no Ars, produz diferenças individuais; sua cauda permite diferenças enormes. A categoria de nascimento permanece a mesma quando talentos ou equipamentos aumentam a reserva utilizável.

O sorteio se concentra nos níveis comuns. A configuração inicial usa 1% de ausência permanente de mana. Entre quem tem mana, aproximadamente 90% ficam em normal, 9,9% acima da maioria, 0,099% em muita mana e 0,001% em deus. Essas são probabilidades de sorteio, não quantidades de mana por categoria. São ajustáveis em `serverconfig/arcanum-mana-server.toml` e só afetam novos jogadores. Nenhuma entrada ou morte fornece uma nova tentativa.

Quem nasce **sem mana permanece sem mana**: máximo, quantidade atual e regeneração do Ars ficam zerados; equipamentos, grimórios, glifos e talentos não concedem uma reserva. O servidor também recusa conjuração Ars e revelação do espírito. Os talentos físicos continuam disponíveis. Até os comandos de alterar reserva ou ressorteio recusam essa origem. Alterações manuais de arquivos por um administrador ficam fora da progressão normal.

O cálculo de reserva usa os eventos públicos do Ars. Mantém bônus de glifos, grimórios, equipamentos, talentos, multiplicadores e reservas de familiares, mas substitui a reserva inicial comum pela reserva individual. Uma correção anterior ao limite do atributo permite reservas acima de 10.000 sem mudar o JAR do Ars. Um limite técnico de um bilhão evita estouro aritmético; ele não é uma quantidade padrão de categoria. Recalcular repetidamente não acumula o bônus de nascimento.

`/arcanum profile` mostra nascimento, reserva atual/máxima, categoria, afinidade, cor e regeneração reais. Afinidade fornece um pequeno desconto inicial na escola correspondente, sem impedir aprender outras escolas. Descontos genéricos e elementais têm limite conjunto de 50%; custos positivos permanecem positivos. Híbridos usam o maior desconto elemental aplicável, sem somar descontos de todas as escolas. Glifos desconhecidos não recebem uma classificação elemental presumida. A prévia detalhada no futuro editor ainda depende de sincronização específica; o desconto atual é calculado e aplicado no servidor.

## Espírito de mana

O espírito usa a geometria animada do Allay e recursos vanilla carregados em tempo de execução, com a cor individual da origem. A textura carregada gera uma máscara de corpo e outra de olhos somente na memória do cliente; a cor azul original não apaga a assinatura de mana. As asas têm uma membrana translúcida de contorno afilado e nervuras luminosas, mantendo a animação dos ossos vanilla. O corpo gira suavemente para olhar para seu jogador. É apenas um modelo no cliente: não cria criatura, IA, colisão, dano ou uma segunda reserva de mana.

O tamanho normal é 66% do Allay vanilla. A revelação temporária mantém a escala calculada a partir do potencial. Um modelo vanilla privado e sua textura vanilla correspondente fornecem corpo, olhos e ossos; as asas vanilla ficam ocultas, e somente o mesmo par de membranas Arcanum é desenhado. Substituições de geometria e de UVs de resource packs não acrescentam outro estilo de asa nem deslocam os olhos desse espírito. Os Allays comuns do mundo continuam usando seus modelos e texturas habituais.

**H** mostra/oculta o espírito, guardando a preferência. **P** revela temporariamente o potencial baseado na reserva máxima real, com crescimento e recolhimento suaves. A escala e as partículas têm limites de renderização; uma reserva enorme não produz milhões de partículas ou um modelo de tamanho ilimitado. A revelação volta à preferência anterior, inclusive quando estava oculto.

Se H ou P já pertencem a outro mod, o Arcanum deixa seu próprio atalho sem tecla e preserva o atalho existente. Remapeie em Controles ou use `/arcanum spirit toggle` e `/arcanum spirit reveal`. Ausência de mana não possui espírito visível.

## Passive Skill Tree nativo

O port fornecido foi compilado para NeoForge 21.1.257 em uma cópia separada, `passive-skill-tree-runtime`; a fonte e o ZIP recebidos permanecem preservados. A cópia privada acrescenta validação dos caminhos, pontos, requisitos, duplicatas e limites no servidor e corrige a leitura de configurações já descarregadas ao fechar um mundo. Requisitos de mana dos talentos Arcanum também se aplicam no Criativo; ausência de mana bloqueia os ramos mágicos, preservando vida, força e mobilidade. Não há uma segunda carteira de pontos, tela de árvore ou armazenamento paralelo.

A primeira etapa contém **81 nós funcionais**:

- **Arcanum — Atributos e controle:** 41 nós, com reserva de mana, regeneração, eficiência, vida, força física, mobilidade, força e duração do vento.
- **Arcanum — Escolas elementais:** 40 nós, com estudos iniciais e eficiência para as 13 escolas reconhecidas pelos metadados atuais.

Abra a interface nativa do Passive Skill Tree com **O**, ou seu atalho remapeado, e selecione a árvore Arcanum. Os pontos são comprados com experiência pela interface nativa. O ganho máximo, custo e ritmo seguem a configuração do próprio port. Não há pontos concedidos automaticamente pelo Arcanum.

Os bônus usam os atributos reais do Ars, Minecraft e Arcanum. Força do vento altera a repulsão sobre criaturas e forças Sable; força e duração também participam dos parâmetros reais do Furacão. Talentos continuam sujeitos aos limites da maestria e não nivelam aeronaves. A redução de custo do vento contínuo respeita seu consumo mínimo de 5 de mana por segundo.

Não existem nós de sangue, veneno ou ilusão com efeitos fictícios nesta etapa. A versão ampla de 150 nós, expansão além de 250, passivas condicionais, especializações de dano/cura e demais escolas permanecem entregas posteriores. Os dados usam o formato nativo `data/arcanum_visual_bridge/skills` e `skill_trees`, permitindo novos caminhos sem refazer a persistência.

## Validação

Os testes unitários exercitam um milhão de sorteios, raridade, variação contínua, origem sem mana, descontos e escala limitada. O teste `runProgressionSmoke` cria um mundo separado e verifica eventos reais do Ars, reservas grandes e zero, multiplicadores, compra de pontos com XP, aprendizagem por pacotes nativos, recusa de caminho desconectado/sem pontos/duplicado, persistência, morte e respawn reais, revelação e desenho do espírito. Seus relatórios ficam em `docs/validation/0.3.0`; o instalador exige o relatório final aprovado e os hashes dos JARs correspondentes.

Essa etapa não conclui o editor avançado, todas as combinações visuais, grimórios personalizados, Sopro da Vida, Concentração de Mana ou furacões elementais. A arquitetura e o roteiro preservam esses pedidos.
