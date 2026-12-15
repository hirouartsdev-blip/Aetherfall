# Port privado usado no Minezinho

Esta cópia deriva do `Passive-Skill-Tree-1.21.1-port.zip` fornecido. O ZIP e a cópia original em `../references/Passive-Skill-Tree-1.21.1-port` permanecem preservados. O artefato desta cópia é `skilltree-1.21.1-1.0.3-arcanum.3.jar`, para Minecraft 1.21.1, NeoForge 21.1.257 e Java 21.

O build usa ModDevGradle 2.0.141 e dependências locais das versões instaladas de Curios, Iron's e Apothic Attributes. Os recursos e a tela do próprio Passive Skill Tree continuam nativos. Os dados das árvores Arcanum pertencem ao addon, em seu namespace; o port não importa classes Arcanum.

Correções específicas desta cópia:

- O servidor valida pontos, duplicatas, requisitos, pertencimento à árvore, conexões diretas/longas/unidirecionais e limites de tags antes de aprender um talento.
- A tag de dados `arcanum_mana_required` impede que o Criativo ignore os requisitos de mana dos talentos Arcanum. A tela nativa aplica a mesma regra.
- O carregador de configuração ignora o evento de descarregamento. Fechar um mundo deixa de tentar ler valores de uma configuração já removida.

O requisito usa o atributo sincronizado `arcanum_visual_bridge:mana_access`, não uma carteira ou categoria duplicada neste mod. Talentos físicos não possuem esse requisito. Os pontos, troca de XP, compra, aplicação/remoção de bônus, armazenamento e cópia após morte continuam pertencendo ao Passive Skill Tree.

A integração real é verificada por `runProgressionSmoke` no projeto Arcanum. O teste usa seus pacotes nativos, compra um ponto com XP, recusa escolhas inválidas, aplica atributos reais e provoca morte/respawn reais. Também verifica que um personagem sem mana não aprende talentos mágicos nem no Criativo, mantendo acesso aos físicos.
