# AETHERFALL — PLANO COMPLETO DO LIVING WORLD
**Especificação consolidada para o Claude**  
Minecraft 1.21.1 / NeoForge 21.1.259  
Repo: https://github.com/hirouartsdev-blip/Aetherfall  
Branch de referência: `claude/lwe-guardas-bombados`

> Planejamento, não implementação. Auditar o código real antes de alterar arquivos. Não presumir que classes/APIs citadas existem.

## Instrução principal
Integrar tudo aos sistemas existentes do Living World Engine; não criar um segundo motor de NPCs. O mundo deve ser orgânico: decisões, tarefas, navegação, memória, relações e simulação geram os eventos. Não usar teleporte ou cutscenes artificiais. Goblins podem sair de cavernas/vilarejos, caminhar até a casa do jogador, um ficar na porta e outros entrarem fisicamente. Mineração/construção devem ocorrer por ações reais no mundo.

## Arquitetura, multiplayer e desempenho
O projeto foi descrito com `lwe-sim` (simulação abstrata) e `lwe-neoforge` (integração Minecraft); confirmar estrutura real. Servidor autoritativo para estado, decisões, inventário, memórias e validação; câmera/UI locais por jogador. NPCs podem existir abstratamente e corporificar perto dos jogadores. Evitar varreduras por tick, pathfinding excessivo, sincronização desnecessária e corporificação de todos. Persistir estado importante com schema versionado e migração. Testar multiplayer, chunks, reinício e carga.

## Goblins
Personalidade: debochados, gananciosos, trapaceiros, provocadores, atrapalhados e orgulhosos da bagunça. Individualizar falas por personalidade, papel, humor, relação e memórias.

### Alvo global
No máximo um jogador-alvo de travessuras por servidor. Escolha automática rara ou manual por admin. Persistir UUID, origem, estado e cooldown. Se offline, pausar; não trocar automaticamente. Nunca manter duas perseguições globais simultâneas.

### Descoberta da casa
Inferir por evidências acumuladas: cama usada, permanência recorrente, uso de portas/estações, blocos de trabalho e eventos de uso de baús. Não ler conteúdo dos baús nem varrer o mundo a cada tick. Exigir confiança para classificar como casa.

### Festa goblin
Batedor observa e retorna; grupo avalia rota; goblins caminham até a residência; um vira porteiro; os outros entram por caminhos válidos. Dentro podem dançar, comer, tocar, conversar, rir, dormir e fazer bagunça não destrutiva. Se interrompidos ou presos, reagem e podem encerrar. Não destruir casa, incendiar ou causar grief irreversível. Consumo de comida limitado e explícito.

### Porteiro — falas obrigatórias
- Goblin: “Você não foi convidado 😡”
- Jogador: “Essa é a minha casa”
- Goblin: “Mas o clube goblin alugou ela”
- Jogador: “Eu não aluguei nada 🤨”

É o goblin que diz “Você não foi convidado” ao jogador entrando na própria casa.

Opções condicionais:
- “Essa é a minha casa”
- “Sai da frente eu vou entrar”
- “Eu trouxe comida” — só se tiver comida elegível.
- “Eu sou o músico que contrataram” — só se contratação/convite estiver registrado.
- “Eu tenho o convite (mostrar item)” — selecionar item real do inventário.

Respostas possíveis:
- “Então você ser dono do clube?”
- “Você precisar de convite para entrar!”
- “AGORA VOCÊ SER CONVIDADO!”
- “Você saber tocar flauta com o nariz?”

Validar tudo no servidor.

### Convite falso
1. Jogador escolhe “Eu tenho o convite (mostrar item)” e seleciona item real.
2. Goblin: “Pera, ter um convite… quero dizer, ah sim, isso realmente ser o convite.”
3. Jogador: “Me parece que você não tem um convite.”
4. Goblin: “Eu deixei ele aqui em algum lugar. Cadê… cadê…”
5. Jogador: “Sem convite você não pode participar.”
6. Goblin: “Droga, droga, tá bom eu vou pra casa, nem queria participar mesmo.”
7. Goblin caminha fisicamente para casa; não teleportar.
8. Outros goblins percebem que ficaram sem porteiro e discutem quem assume.
9. Goblin enganado memoriza o ocorrido.

Mostrar item não consome. Só consumir em ação explícita de oferecer/doar. Memória guarda o item real. Só dizer “convite de batata” se foi batata; em outro caso, lembrar item correto ou usar fala genérica. Reencontro possível: “VOCÊ! Você ser aquele humano do convite de batata!” — somente se a memória confirmar batata.

### Diálogos
Criar variedade real sem placeholders ou repetição artificial. Preservar falas originais. O pacote anterior tinha 93 falas iniciais; isso não equivale a 1.000 nem a integração runtime.

## Ogros
Cultura própria, não apenas monstros grandes. Vocabulário simples, frases curtas, sinceridade brutal, humor involuntário e personalidades diferentes.

Preservar:
- “Você ser muito feio”
- “Porque ogro não poder matar você? Você ser pequeno e carnudo tipo ovelha”
- “Minha mãe dizer que sou o mais bonito da aldeia”
- “Porque aquele villager correu? Ele não querer virar comida?”
- “Humano ser muito burro”
- “Eu saber contar, mas ficar muito difícil depois do 2”
- “Eu não vou vender pra você eu não saber quanto é 10 esmeraldas”

Diálogo contextual do gato desaparecido: só se houve evento real envolvendo o pet. Ogro diz que era coelho de orelhas pequenas e difícil acertar com lança; depois revela que comeu o gato e oferece bigodes. Nunca inventar morte/desaparecimento.

Pesca com lança em rios/lagos; caça cooperativa em pequenos grupos com rastreamento, perseguição e cercamento; estoques e culinária; evitar esgotamento e spawn infinito; não atacar pets identificados como do jogador. Cultura: banquetes, fogueiras, histórias, tambores, palmas, cantos graves, danças pesadas e papéis sociais.

## Famílias e gerações
Relações, casais, coabitação, filhos, adoção de órfãos, bebê/criança/adolescente/adulto/idoso, herança de traços com variação, memória familiar, cuidado, responsabilidades, nascimento, mudança, conflito, reconciliação e luto. Começar abstrato. Não improvisar crianças usando modelos adultos escalados sem validar proporções, animações, hitboxes e navegação. Corporificar só com assets apropriados. Controlar crescimento populacional e recursos.

## Conversa automática com NPCs — requisito crítico
O jogador não precisa clicar em todo NPC. NPC com motivo real pode caminhar até o jogador; ou iniciar quando o jogador se aproxima. Ao iniciar, câmera do jogador vira suavemente para o NPC e a UI aparece.

**Se o NPC não quiser falar, o sistema nem entra no fluxo de diálogo:** sem UI, sem câmera, sem bloqueio ou tentativa visível.

### Sessão e encerramento
Avaliar motivo, vontade, contexto, distância, visibilidade, relação, urgência e estado do jogador. Se não quiser falar, continuar comportamento normal. Se quiser, aproximar usando navegação normal. Ao chegar, servidor cria sessão única jogador+NPC; cliente apresenta câmera/UI.

A conversa não termina só porque o jogador andou alguns blocos ou saiu do campo de visão. Encerramento normal:
- NPC decide que não quer mais falar e encerra; ou
- jogador escolhe uma opção de saída como “Deixa pra lá”.

Exceções de segurança: desconexão, morte, troca de dimensão, remoção/descarregamento definitivo do NPC ou erro irrecuperável devem limpar a sessão para não prender o jogador.

### Prevenção de reentrada/loop
Obrigatório impedir que o jogador saia e o NPC abra diálogo de novo imediatamente. Sessão tem ID único e associação jogador+NPC. Enquanto ativa:
- mesmo NPC não inicia outra conversa com aquele jogador;
- nenhum outro NPC abre conversa simultânea para esse jogador;
- suspender detector de abordagem para o jogador;
- movimento/rotação não reinicia sessão;
- eventos/pacotes duplicados não duplicam UI nem câmera.

Ao encerrar: marcar estado, restaurar câmera/UI/controles, registrar razão e aplicar cooldown/registro de tentativa. Após “Deixa pra lá”, o mesmo NPC não tenta novamente só porque o jogador continua perto. Nova tentativa exige cooldown e novo motivo/contexto válido. Se NPC não quiser falar, não criar sessão; se estava aproximando, cancelar sem UI.

### Estados sugeridos
`IDLE -> EVALUATING -> APPROACHING -> ACTIVE -> ENDED -> COOLDOWN -> IDLE`
- `EVALUATING -> IDLE`: NPC não quer falar.
- `EVALUATING -> APPROACHING`: existe motivo.
- `APPROACHING -> ACTIVE`: chegou e condições revalidadas.
- `APPROACHING -> COOLDOWN`: não alcançou ou contexto deixou de ser válido.
- `ACTIVE -> ENDED`: NPC encerra ou jogador escolhe “Deixa pra lá”.
- `ACTIVE -> ENDED`: exceção de segurança.
- `ENDED -> COOLDOWN -> IDLE`: depois das condições necessárias.

Servidor controla sessão e participantes; cliente controla câmera/UI local. Uma conversa ativa por jogador. Restaurar câmera/controles em todos os caminhos. Se UI falhar, cancelar com segurança. Não forçar câmera se opção desabilitada. Não iniciar em combate/ação crítica salvo prioridade explícita. NPC não atravessa paredes. Se não alcançar, desiste sem deixar sessão ativa. Sistema deve falhar fechado: em caso de erro, não abrir diálogo e devolver jogador ao estado normal.

### Ordem de implementação
1. Sessão autoritativa, estados, exclusividade, encerramento e limpeza.
2. Testes de reentrada, desconexão, morte, remoção e pacotes duplicados.
3. UI.
4. Câmera suave e restauração.
5. Abordagem física e avaliação autônoma.
6. Integrar diálogos dos goblins e demais NPCs.

## Música e Immersive Melodies
NPCs tocam instrumentos, dançam, riem e batem palmas. Coordenar por evento/grupo; não iniciar faixa individual por NPC. Confirmar versão/JAR/API real. Criar adaptador opcional separado do core, detectar mod/capacidade, fallback sem mod, servidor coordena e clientes recebem sincronização mínima. Evitar áudio duplicado.

## Comandos admin propostos
Confirmar convenções atuais:
- `/lwe goblins target <player>`
- `/lwe goblins target clear`
- `/lwe goblins party <player>`
- `/lwe goblins party stop`
- `/lwe goblins prank <player>`
- `/lwe goblins status`
- `/lwe ogres event <player> <event>`
- `/lwe ogres culture <settlement>`
- `/lwe ogres status`
- `/lwe family inspect <npc>`
- `/lwe family debug <settlement>`
- `/lwe family event <npc> <event>`
- `/lwe music event <settlement> <event>`
- `/lwe music stop <settlement>`
- `/lwe music status`

Exigir OP/admin, validação, autocomplete, mensagens claras, logs e ações destrutivas desabilitadas por padrão.

## Persistência e testes
Persistir alvo, estado/fase de festas, participantes, memórias, item mostrado, cooldowns relevantes, famílias, cultura e progresso de tarefas/construção. Sessões de diálogo transitórias devem ser limpas com segurança no restart; nunca deixar jogador preso.

Critérios:
- opções contextuais só aparecem se verdadeiras;
- item mostrado não é consumido;
- memória registra item real;
- goblin sai caminhando;
- alvo único e pausa offline;
- festa não atravessa paredes nem destrói casa;
- NPC sem vontade não abre UI/câmera;
- um diálogo por jogador;
- “Deixa pra lá” não reabre imediatamente;
- reaproximação não duplica sessão;
- câmera/controles restaurados sempre;
- desconexão/morte/troca de dimensão/remoção limpam sessão;
- erro de UI não prende jogador;
- fallback sem Immersive Melodies;
- sem áudio duplicado;
- persistência após reinício;
- testes 2+ jogadores, chunks e carga;
- build limpa.

## Alertas para auditoria
Confirmar no código atual antes de tratar como bugs:
- `BudgetScheduler`: tarefa individual pode exceder orçamento cooperativo.
- `EmbodimentManager`: primeira passagem pode percorrer corpos/atualizar Personas antes de checar orçamento.
- progresso de construção pode não persistir;
- estado de corda das naves pode não persistir;
- missão de transporte pode travar em casos específicos;
- multiplayer real e CI abrangente precisam de validação.

## Fases
0. Auditoria de arquitetura e build.
1. Infraestrutura robusta de sessão de diálogo.
2. UI, câmera, abordagem e opt-out.
3. Porteiro e convite falso.
4. Festa goblin.
5. Alvo global e comandos.
6. Cultura ogra.
7. Música e adaptador opcional.
8. Famílias abstratas e depois assets.

Cada fase deve compilar, ter testes e ser revisável; não fazer commit gigante.

## Entregáveis esperados do Claude
Antes de codificar: relatório de auditoria, tabela sistema existente/lacuna/arquivos/risco, plano incremental e API real do Immersive Melodies. Durante: commits pequenos, testes, relatório de performance e documentação. Ao concluir cada fase: arquivos alterados, testes/resultados, limitações e pendências. Não alegar conclusão sem teste.

## Objetivo final
Um mundo Minecraft em que goblins, ogros e outras comunidades tenham vida, cultura, memória, humor, relações e consequências persistentes, sem parecer cutscene ou script artificial. O diálogo automático precisa ser robusto e nunca quebrar o controle do jogador.
