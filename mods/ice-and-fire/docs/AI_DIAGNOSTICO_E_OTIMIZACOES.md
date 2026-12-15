# Hiro ImmersiveAI: diagnóstico e primeira otimização

Esta cópia privada mantém os recursos e a ecologia do PORT de Minecraft 1.21.1. As mudanças atacam consultas caras e dois erros de cálculo/controle encontrados no código. Ainda não há medição comparativa de MSPT/FPS nem validação desta versão em um mundo do Minezinho; portanto não é possível atribuir todo o movimento irregular das entidades a estes pontos nem prometer sua eliminação.

## Origem e preservação

- Original: `D:/ALTERAÇÕES DE MODS/IceAndFire-CE-1.21.1_Hiro_ImmersiveAI_PORT/IceAndFire-CE-1.21.1-arch-old`.
- Cópia de trabalho: `D:/ALTERAÇÕES DE MODS/mine magic/ice-and-fire-optimized`.
- Original sem repositório Git; nenhuma instrução `AGENTS.md` encontrada nos diretórios aplicáveis.
- Copiados 5.217 arquivos úteis, excluindo diretórios de saída/cache `build`, `.gradle`, `.architectury-transformer`, `.idea` e `.git`.
- Os hashes originais estão em [ORIGINAL_SHA256.json](ORIGINAL_SHA256.json). A conferência posterior fica em [ORIGINAL_PRESERVATION_CHECK.json](ORIGINAL_PRESERVATION_CHECK.json).
- Versão base `2.0-beta.16`; esta cópia identifica o JAR como `2.0-beta.16-hiro-opt.1`, mantendo `modId=iceandfire`.

Este projeto é um fork completo do Ice and Fire Community Edition. Seu JAR contém o próprio mod `iceandfire`, portanto ocupa sua posição no carregamento dos mods. O ZIP `IceAndFire-CE-master.zip` fornecido atualmente contém fontes para Minecraft 26.1.2; o projeto Hiro 1.20 é para Forge 1.20.1. Nenhum deles foi usado como base deste trabalho. O diretório/ZIP PIXIE_SIT_BESTIARY_SOURCE disponível estava vazio, apenas com diretórios.

## Pontos corrigidos

| Ponto | Antes | Nesta cópia | Efeito esperado e limite |
| --- | --- | --- | --- |
| Terreno de voos altos | `findSkyTarget()` consultava `getTopY` e `isAir` em destinos sorteados com alcance de 420–900 blocos, mesmo quando o chunk estava ausente. O flight manager também consultava `isAir` no destino a cada atualização. | Ambas as consultas dependem primeiro de `world.isChunkLoaded(BlockPos)`. Em terreno desconhecido, sorteia a altura de cruzeiro existente sem pedir dados do terreno remoto. | Evita que estas decisões de voo provoquem carregamento/geração síncrona. Distâncias longas e altura de cruzeiro permanecem. A checagem de terreno desconhecido aguarda o carregamento normal do mundo. |
| Voo vertical ou inclinado | O fator horizontal dividia pela distância X/Z zero; `0 * infinito` gerava NaN. Uma inclinação grande também tornava o fator negativo e invertia a direção horizontal. | Denominador zero recebe tratamento próprio; o fator fica entre 0 e 1; alvo inválido é abandonado; voo vertical preserva o yaw. Velocidade inválida é reiniciada e a partida mantém o impulso original sem dividir por zero. A aceleração fica limitada também no sentido negativo de cada eixo. | Remove dois casos demonstráveis de direção inválida, incluindo alvos diretamente acima/abaixo. Aceleração normal abaixo do limite permanece igual; não comprova sozinho a correção de todo dragão parado no ar. |
| Buscas domésticas e ameaça aérea | Patrulha consultava todas as entidades hostis e animais da área a cada chamada de `tick()`. A detecção de aeronaves também repetia busca ampla em `canStart()`. | Busca de hostis no máximo a cada 10 ticks do mundo; animais e aeronaves a cada 20 ticks. Agendamento distribuído pelo ID do dragão. Candidatos domésticos são reutilizados e sua vida, mundo, distância e condições básicas são revalidadas entre buscas. | Reduz chamadas às buscas amplas. Novas ameaças podem levar até cerca de 0,5–1 segundo para serem detectadas a 20 TPS. Perseguição, ataque, transporte de presas e rotas de patrulha continuam ativos. |
| Prioridade da ecologia | O wander genérico podia reescrever todo tick uma rota que o gerente da ecologia restaurava só a cada 40 ticks. | O wander não inicia, não continua e não escreve alvo enquanto há modo de ecologia com rota/líder/tesouro válido, ou modo de roubo de ovelha ativo. | Evita disputa de destino com migração, formação, sobrevoo, roubo de ovelha, pilhagem e fuga. Um estado incompleto sem destino não impede indefinidamente o wander. Preserva a execução desses modos pelo gerente original. |

Arquivos de implementação:

- [DragonAIHighFlightWanderGoal.java](../common/src/main/java/com/iafenvoy/iceandfire/entity/ai/DragonAIHighFlightWanderGoal.java).
- [IafDragonFlightManager.java](../common/src/main/java/com/iafenvoy/iceandfire/entity/util/dragon/IafDragonFlightManager.java).
- [DragonAIDomesticPatrolGoal.java](../common/src/main/java/com/iafenvoy/iceandfire/entity/ai/DragonAIDomesticPatrolGoal.java).
- [DragonAIAirshipThreatGoal.java](../common/src/main/java/com/iafenvoy/iceandfire/entity/ai/DragonAIAirshipThreatGoal.java).

O patch destas mudanças, incluindo o identificador da versão, está em [AI_OPTIMIZATIONS.patch](AI_OPTIMIZATIONS.patch); [AI_CHANGED_FILES.json](AI_CHANGED_FILES.json) guarda hashes antes/depois de cada arquivo deste escopo. Alterações de alcance/efeito do sopro de fogo são um trabalho separado nesta mesma cópia e têm documentação própria.

## Combate de fogo autorizado posteriormente

O pedido seguinte acrescentou comportamento de fogo: planar queimando para baixo ou sustentar um lança-chamas curto durante hover. Para o dragão de fogo sem passageiro controlador e em combate aéreo, `HOVER_BLAST` agora usa sopro contínuo e a pose de hover já existente. Primeiro aproxima acima/lateral do alvo; somente quando a distância real da boca ao alvo está dentro do limite permite o sopro. Nesse ponto freia o movimento horizontal e evita deriva vertical durante o hover explícito. O navegador continua sendo o navegador de voo. `SCORCH_STREAM` também aproxima sem emitir fogo quando fora do alcance e retoma sua passagem original quando o alvo está ao alcance.

Essa mudança de combate é adicional às quatro otimizações acima. Mantém o esqueleto e os modelos; o sopro contínuo acrescenta uma transição de abertura da mandíbula usando a animação existente. Ataques especiais de montaria, charges terrestres e ataques de outros tipos de dragão continuam nos caminhos anteriores. O alcance padrão é 24 blocos: o servidor usa a posição lógica da cabeça e colisão com blocos; o cliente ancora as partículas nos lábios do modelo animado. A documentação específica do efeito de fogo detalha partículas, alcance e impactos; a validação visual/no jogo continua necessária.

O patch completo da cópia, incluindo fogo, está em [HIRO_OPTIMIZED_CHANGES.patch](HIRO_OPTIMIZED_CHANGES.patch), com os hashes correspondentes em [ALL_CHANGED_FILES.json](ALL_CHANGED_FILES.json). O patch inicial de IA preserva a primeira etapa como referência; o patch completo representa a implementação final atual.

## Verificação feita e pendente

O cálculo de distância/amortecimento e os limites de aceleração são extraídos diretamente do arquivo de produção pelo [verificador numérico](../scripts/verify-flight-math.ps1), compilados com Java 21 e executados sem carregar Minecraft. Sete vetores cobrem subida/descida estritamente vertical, subida/descida muito inclinada, voo normal, alvo coincidente e distância horizontal quase zero. Todos precisam permanecer finitos, manter distância vertical e não inverter X/Z. A aceleração extrema precisa respeitar os dois sentidos do limite de 0,2 por eixo. Resultado: [flight-math-validation.log](flight-math-validation.log).

Esse teste valida propriedades da aritmética usada no código, não navegação, física completa ou animação. A API `WorldView.isChunkLoaded(BlockPos)` e a implementação de `ServerChunkManager.isChunkLoaded(int,int)` foram conferidas no bytecode de Minecraft 1.21.1 que o Loom usa: a checagem consulta o holder/nível já existente, sem solicitar geração de chunk.

A compilação NeoForge final está registrada em [build-neoforge.log](build-neoforge.log): `BUILD SUCCESSFUL in 55s`, tarefa `:neoforge:remapJar`. O JAR `IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar` tem 21.063.719 bytes e SHA256 `C3CB46975586891C2F4836A8E0A834987E7F0F4BCDA7280D2225F979BA45983B`. [FINAL_BUILD.json](FINAL_BUILD.json) identifica este candidato compilado. Compilação não comprova correção no jogo; os relatórios de execução precisam corresponder a este hash. O setup herdado remapeia dependências common/Fabric e NeoForge e pode emitir avisos de classes duplicadas Flywheel/JEI; esses avisos não são prova de falha de execução do mod.

O teste de desenvolvimento [DragonEcologySmoke.java](../../arcanum-visual-bridge/src/smoke/java/dev/arcanum/visualbridge/smoke/DragonEcologySmoke.java) cria um mundo plano exclusivo e cobre sete fases: nascimento único selvagem, retirada com identidade do ovo, caminhada e salto reais, ruptura após salto de mais de 32 blocos, transporte de tesouro por entidades de item, loot de fêmeas adultas sem ovo e 12 dragões com IA ativa. A última fase aguarda pelo menos 40 ticks de aquecimento no cliente e no servidor e mede 220 ticks com mediana, p95 e máximo de MSPT; não calcula melhoria percentual sem um teste equivalente da versão original. O ninho desse teste é registrado pela API `registerNest`: isso testa o ciclo de vida, mas não comprova a formação natural do casal, a construção pelo `DragonAIMateGoal`, a migração nem o desenho do ninho. Esses comportamentos precisam de observação própria. O resultado só passa a ser evidência depois de executar o teste.

A primeira execução revelou um erro já presente no PORT original: `DragonEggEntity.initDataTracker` inicializava a cor com `IafDragonColors.RED.toString()`, produzindo o nome de classe e hash de um objeto em vez de `red`. Um ovo recém-criado sem cor explícita podia falhar no tick ou no salvamento por identificador inválido. O padrão agora usa `RED.getName()`, assim como a API `setEggType`; a fixture também escolhe explicitamente a cor vermelha antes de adicionar o ovo ao mundo. Essa correção nasceu de um erro real observado no teste, não de uma estimativa de desempenho.

Para a validação no jogo, comparar o mesmo mundo, distância de simulação e número de dragões: servidor sem dragões, poucos dragões e grupo/patrulhas. Registrar TPS/MSPT e observar alvo vertical, migração, formação, fuga após roubo de ovelha, dragão domesticado defendendo área e aproximação de aeronave. Uma pausa fora de chunks com ticking é uma condição do funcionamento do mundo; este patch não cria tickets de chunk nem mantém regiões remotas simuladas.

## Dependências e Minezinho

Os IDs abaixo já estavam fixados nos arquivos do PORT; foram confirmados na API oficial Modrinth para Minecraft 1.21.1 NeoForge:

| Dependência | Versão usada no build NeoForge | Referência oficial | SHA1 do arquivo publicado |
| --- | --- | --- | --- |
| Uranus | `2.4` / `uranus-2.4-1.21.1-neoforge.jar` | [versão BBb3HOQ5](https://modrinth.com/mod/uranus/version/BBb3HOQ5), [metadados](https://api.modrinth.com/v2/version/BBb3HOQ5) | `757d8dd20bf22c7157e275c2a7643cde76984e4d` |
| Jupiter | `2.3.4` / `jupiter-2.3.4-1.21.1-neoforge.jar` | [versão m2itNS7Z](https://modrinth.com/mod/jupiter/version/m2itNS7Z), [metadados](https://api.modrinth.com/v2/version/m2itNS7Z) | `1b70d103d2227818cea74bbb6fead7cfbbe40bf8` |
| Architectury API | Build `13.0.8`; perfil já possui `13.0.11` NeoForge | [projeto oficial](https://modrinth.com/mod/architectury-api) | Conferir o JAR instalado no relatório do perfil. |

O manifesto do fork exige Uranus `[2.3.2,)`, Jupiter `[2.3,)`, Minecraft `[1.21,1.21.2)` e NeoForge `[21.1.197,)`. O build original fixa NeoForge `21.1.201`. Na inspeção inicial, Uranus/Jupiter e um JAR `iceandfire` carregável estavam ausentes em `C:/Users/Alan/curseforge/minecraft/Instances/Minezinho/mods`; havia apenas um arquivo placeholder de um byte com o nome da pasta do projeto. O addon e suas dependências serão adicionados pelo responsável principal após o teste prioritário e a validação do resultado. Esta etapa não instalou nada no perfil.

## Outros candidatos para revisão posterior

A integração final de ecologia também distribui a descoberta periódica de novos tesouros: a antiga varredura de até 14.297 posições foi substituída por fatias de até 512 posições por passagem para o jogador escolhido, respeitando chunks carregados. Baús já observados permanecem num registro limitado, e as rotinas que escrevem esse registro executam no servidor. Isso reduz o trabalho concentrado dessa descoberta e pode aumentar a demora para reconhecer um baú ainda desconhecido; não demonstra sozinho melhoria de TPS. Os detalhes do ciclo de ovos e transporte estão em [ECOLOGIA_E_OVOS.md](ECOLOGIA_E_OVOS.md).

`DragonBaseEntity.isStuck()` contém uma condição suspeita envolvendo o fim do caminho, e a quebra de blocos de um dragão grande pode multiplicar custo de colisão/atualização. Esses pontos foram registrados e permanecem sem mudança nesta etapa. Para explicar atraso de todas as entidades, será necessário medir o servidor do modpack e separar custo de IA, geração de mundo, blocos/contraptions e alterações de outros mods.
