# Roadmap de física

O canal de vento com mana Ars, apresentação contínua, empurrão de criaturas e adaptação Sable passou no teste completo da **0.2.2**, usando o botão direito normal. A propulsão a bordo aplica reação no centro de massa: um convés a 15° conservou essa inclinação, com variação de orientação e velocidade angular zero. A pressão externa conserva seu ponto real e pode produzir torque. A **0.2.3** acrescenta Furacão e sua primeira maestria; a tabela distingue entregas atuais e expansões.

## Base atual e cobertura

O serviço `MagicPhysics` oferece uma entrada comum de vento para entidades Minecraft e estruturas físicas. O controlador mantém o livro e a magia do Ars como origem da seleção e do custo de mana, enquanto o servidor decide a aplicação de força. Sable 2.0.6 fornece o corpo físico e sua resposta de massa/inércia; suas fontes de referência vêm de Simulated Project, com Aeronautics 1.3.2 no pacote examinado.

O [relatório final 0.2.2](validation/0.2.2/wind-tilt-final/wind-smoke-report.json) aprova botão direito, consumo por tick, encerramento, esgotamento, criaturas sem dano, apoio real, propulsão no convés inclinado e pressão externa. As estruturas temporárias foram removidas e o jogo encerrou com código 0. As falhas anteriores da transição entre cenários foram resolvidas e permanecem no [histórico](VALIDACAO_0_2_2.md). A cobertura não inclui todas as aeronaves, vários conjuradores, multiplayer ou salvar/reabrir estruturas persistentes; essas verificações continuam necessárias nas próximas entregas.

## Etapas planejadas

| Categoria | Resultado pretendido | Estado |
| --- | --- | --- |
| Registro físico por glifo | Selecionar comportamentos físicos por identificador, forma, efeitos e modificadores, preservando seus proprietários | **PARCIAL**: Repulsão e Furacão têm contratos específicos; catálogo semântico cobre as famílias; compositor físico genérico pendente |
| Impulso e impacto | Forças pontuais e contínuas aplicáveis a criaturas e corpos Sable, com ponto de aplicação, torque e limites | **PLANEJADO** além do vento atual |
| Fogo físico | Relacionar um impacto real de Projétil + Incendiar a uma resposta física explícita e configurável | **PLANEJADO**; o fogo atual permanece exclusivamente visual |
| Propulsão | Modos de impulso, sustentação e propulsão contínua, com mana, cancelamento e identificação do corpo sustentando o conjurador | **PARCIAL**: reação contínua a bordo; sustentação e modos avançados planejados |
| Furacão/tornado | Campo persistente com atração, rotação e ascensão para entidades e estruturas Sable | **IMPLEMENTADO**: partículas brancas, peso, órbita e ascensão, contenção permeável, arremesso final e parâmetros Ars; veja FURACAO.md |
| Variantes elementais | Versões de vento, fogo, gelo, eletricidade e outras famílias com apresentação própria e contratos físicos verificáveis | **PLANEJADO** |
| Maestria | Progressão de 20 níveis, limites e desbloqueios definidos no servidor, com persistência e apresentação da evolução | **PARCIAL**: Furacão tem 20 níveis persistentes, resultados efetivos, proteção contra repetição e recusa antes de cobrar mana; outras famílias e interface gráfica pendentes |
| Núcleo de ilhas | Coração/totem central com composição circular de terreno e partes levitantes, controle e manutenção da estrutura | **PLANEJADO** |
| Mana compartilhada | Reserva/consumo coordenado entre núcleo e participantes autorizados, usando integração explícita com Ars | **PLANEJADO** |
| Grimórios e novas magias | Seleção/apresentação próprias sobre dados Ars, sem migrar receitas silenciosamente para o sistema Iron's | **PLANEJADO** |
| Sopro da Vida | Apresentação e eventual contrato de canal de vida conforme a mecânica efetivamente registrada no Ars/addon | **PLANEJADO** |
| Concentração de Mana | Estados de início, progresso, término e cancelamento de uma futura magia Ars/addon, com apresentação correspondente | **PLANEJADO** |

## Registro físico e combinações

Separar a escolha da apresentação da escolha de uma ação física. O registro visual já identifica adaptadores por chave; o futuro registro físico deve ter regras próprias, com autorização e execução no servidor. Identificadores desconhecidos devem conservar o comportamento original até existir uma integração específica.

Cada regra deverá declarar quais formas e efeitos reconhece, quais modificadores pertencem a cada glifo, quais entidades/corpos pode afetar, qual custo utiliza e quais condições encerram sua ação. Forças precisam definir unidade, duração e ponto de aplicação. Um visual maior não deve aumentar silenciosamente a força ou o dano.

A camada compartilhada deverá atender criaturas, jogadores quando apropriado e estruturas Sable pelo mesmo contrato lógico, com adaptadores para as diferentes simulações. Ponto de aplicação, massa e inércia são relevantes para corpos Sable; o movimento nativo do Minecraft exige seus próprios limites. Preservar essa distinção evita tratar todos os alvos como se tivessem o mesmo corpo físico.

O atual canal Repulsão é o primeiro consumidor deste serviço, não um compositor de todas as combinações. A aparência explosiva do projétil de fogo não aplica explosão, dano adicional ou impulso Sable nesta versão.

## Furacões, variantes e maestria

O Furacão atual combina componentes radiais, tangenciais e verticais, com limites de alcance, alvos e frequência. A receita Ars paga sua resolução uma vez; o campo dura o período selecionado. O controlador encerra no término, morte, logout, mudança de dimensão ou descarregamento, sem conservar forças residuais. Criaturas e corpos Sable consideram peso e obstrução. Campos móveis ou canalizados terão contratos próprios de manutenção por mana.

As variantes elementais terão perfis declarados de apresentação e comportamento. Recursos Iron's devem ser referenciados em tempo de execução quando tecnicamente adequados. O sistema não deve depender da execução de uma magia Iron's para manter sua mecânica.

Os **20 níveis de maestria do Furacão** são individuais por conjurador e persistentes no mundo. Trabalho físico efetivo concede experiência com limites por lançamento e por alvo; os níveis liberam tetos reais, sem ampliar automaticamente receitas nem reduzir seu custo. Receitas bloqueadas são recusadas antes do débito Ars. A integração de outras categorias, bônus de talentos e a interface visual continuam planejadas.

## Coração, terreno circular e ilhas levitantes

O conceito futuro é uma estrutura organizada ao redor de um coração/totem central, com terreno disposto em composição circular e sustentação mágica. A montagem deverá trabalhar com blocos reais, estado de block entities e os limites de assembly do Sable examinado.

Antes de mover o terreno, levantar a área, validar permissões e alcance, verificar blocos e block entities compatíveis e preparar uma operação recuperável. Registrar a estrutura criada, seu núcleo e suas transformações para salvar/carregar, reiniciar e recuperar uma montagem interrompida. Não duplicar blocos ou inventários nem abandonar entidades físicas sem proprietário.

A mana compartilhada exige participantes autorizados, ordem de débito, reserva mínima e resposta previsível ao esgotamento ou desconexão. Definir como sustentação, movimento e emergência se comportam quando a reserva termina. Controle de passageiros, interação com assentos, embarque/desembarque e movimentação entre estruturas precisam de validação própria.

O coração/totem, o terreno circular, a assembly automática, a levitação permanente e a reserva compartilhada **ainda não estão implementados**. Repulsão e Furacão exercem forças sobre corpos físicos que já existam.

## Requisitos de cada entrega

1. Verificar identificadores Ars e assinaturas no JAR real do modpack, incluindo Sable 2.0.6 e suas dependências.
2. Manter seleção, mana, permissões, mira e forças sob decisão do servidor; a entrada do cliente expressa intenção.
3. Definir lifecycle e limites, inclusive quando houver morte, troca de item, desconexão, mudança de dimensão ou falta de mana.
4. Validar entidades comuns e estruturas Sable, apoio real, obstrução, massa/inércia, ponto de aplicação e término de forças.
5. Conservar física e consumo ao mudar orçamento, distância, qualidade ou ativação dos visuais.
6. Registrar evidências em mundos isolados, incluindo cenários com vários conjuradores e corpos, salvamento/reabertura e uso sem Sable.
7. Atualizar a documentação com o que passou no teste real; manter itens restantes marcados como planejados.

O [roadmap visual](ROADMAP_VISUAL.md) conserva as categorias de recursos, animações, grimórios, **Sopro da Vida** e **Concentração de Mana**. Os dois roadmaps devem avançar com contratos explícitos entre mecânica e apresentação, sem antecipar cobertura de todas as combinações.
