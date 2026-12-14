# Expansão do Arcanum — estado e próxima integração

Este documento incorpora o pedido de reformulação recebido em 10/10/2026, preservando o addon e a mecânica Ars existente. Cada etapa deve fornecer comportamento real, validação e um artefato instalável; nomes e ícones sozinhos não contam como funcionalidades concluídas.

## Próxima etapa implementada nesta versão

A interpretação de receitas agora tem um catálogo explícito de metadados por identificador de glifo, em `GlyphSemantics`, e uma classificação da receita inteira em `SpellSemantics`. O catálogo distingue fogo, gelo, natureza, vento, água, sagrado, vazio, raio, terra, gravidade, invocação, necromancia e arcano. Esses metadados descrevem elemento, forma, impacto e persistência. Efeitos neutros, como Dano, não tornam automaticamente uma receita de fogo um híbrido. Glifos desconhecidos permanecem no descritor e são informados, sem adivinhação pelo nome.

A composição usa todos os efeitos, mantém os modificadores ligados ao efeito que os possui e conserva a forma de conjuração separadamente. Addons podem registrar metadados adicionais. `/arcanum spell`, segurando um grimório Ars, permite inspecionar essa interpretação dentro do jogo. Cinco testes verificam híbridos independentes da ordem, Dano neutro, propriedade dos modificadores, fallback desconhecido e invocações híbridas. O catálogo é a base semântica: ele ainda não fornece um renderizador específico para cada família.

Fogo continua usando os recursos do Iron's carregados em tempo de execução. Vento contínuo e o novo glifo Furacão usam o grimório, os modificadores e a mana do Ars, com forças comuns sobre criaturas e adaptador opcional Sable. A propulsão a bordo aplica reação no centro de massa; o furacão aplica forças locais que podem produzir rotação. A ponte não nivela aeronaves nem escreve sua orientação.

## Passive Skill Tree: fonte real recebida

Fonte preservada em `references/Passive-Skill-Tree-1.21.1-port`, extraída do ZIP fornecido. O projeto declara Minecraft 1.21.1, Java 21 e NeoForge 21.1.250; o perfil usa 21.1.257. Nesta auditoria, o JAR do Skill Tree ainda não estava instalado no Minezinho.

A API desta porta usa anexos NeoForge, não as antigas capabilities Forge de 1.20. `PlayerSkillsProvider.PLAYER_SKILLS` é um `AttachmentType` serializável com `copyOnDeath()`. Os bônus têm um registro `skilltree:skill_bonuses` e serializadores próprios. `SkillsReloader` lê `data/<namespace>/skills/*.json`; `SkillTreesReloader` lê `data/<namespace>/skill_trees/*.json`. O servidor guarda os IDs aprendidos e sincroniza os dados; os exemplos KubeJS do repositório geram JSON e não constituem uma API Java para criar árvores.

A fonte tem integração opcional Iron's. A etapa 0.3.0 usa os bônus de atributos nativos do port para alterar a mana e regeneração reais do Ars e os atributos Arcanum de eficiência e controle de vento. Não precisou inventar um serializador nem um armazenamento paralelo para esses bônus. A cópia privada recebeu validação dos caminhos e requisitos também no servidor. São 81 nós iniciais, distribuídos entre atributos/controle e 13 escolas elementais; os 150 nós da versão ampla e a expansão a 250 continuam pendentes. Veja `MANA_E_TALENTOS.md` e os relatórios da versão 0.3.0.

## Distant Horizons: fonte recebida

O ZIP contém um projeto com múltiplas versões, inclusive propriedades para 1.21.1, mas o alvo padrão da fonte recebida é 26.3.0. Compilar e instalar o alvo padrão não seria compatível com o Minezinho. Não foi instalado um JAR desse ZIP. A futura seleção deve usar explicitamente 1.21.1/NeoForge e ser testada com Sodium, Iris e os shaders do perfil. Distant Horizons trata a apresentação do terreno distante; não substitui a otimização dos ticks de IA dos dragões.

## Etapas seguintes, com limites atuais

| Etapa | Entrega | Critério de conclusão |
| --- | --- | --- |
| Famílias visuais | Gelo, natureza/vida, sagrado, vazio e híbridos | Recursos reais em runtime, partículas limitadas, impacto e fallback visíveis no jogo |
| Editor Ars | Parâmetros condicionais da combinação | Dados persistentes, validação no servidor, velocidade/custo reais quando autorizados, sem segundo gerenciador de magia |
| Origem mágica | Cinco categorias, reserva individual variável, cor e afinidade | Sorteio único persistente; grande mana rara, ausência permanente; máximo e barra integrados ao Ars |
| Espírito de mana | Aparência Allay, ocultar com H e revelar com P | Estado persistente, escala limitada pelo máximo real de mana, sincronização sem entidade mecânica duplicada |
| Skill Tree | Bônus e 150 nós conectados | Nós com efeitos comprovados, mesma árvore e armazenamento da porta recebida, extensibilidade até 250 |
| Maestria | Progressão por resultados válidos | Proteção contra repetição vazia, limites de descontos, persistência e testes com vários jogadores |
| Conteúdo | Furacões elementais, grimórios, Sopro da Vida e Concentração de Mana | Contratos Ars reais, consumo e cancelamento consistentes, efeitos de fogo/água separados da apresentação |

O Furacão agora tem maestria individual em 20 níveis, persistência no mundo, proteção contra repetição e limites desbloqueados sem ampliar gratuitamente cada receita. O evento Ars recusa parâmetros bloqueados antes de cobrar mana. Os parâmetros de força, raio, altura e duração vêm dos glifos e da configuração real; atração, rotação e sustentação têm controles de servidor. Veja `FURACAO.md`.

Origem e espírito têm implementação na etapa 0.3.0, junto com os primeiros 81 talentos nativos. Editor gráfico, demais maestrias, versão ampla de 150 nós, furacões de fogo/água e ilhas mágicas continuam etapas futuras. O furacão de vento atual não acrescenta dano de fogo, afogamento ou separação de terreno. A instalação exige que a validação no jogo da etapa correspondente tenha concluído.
