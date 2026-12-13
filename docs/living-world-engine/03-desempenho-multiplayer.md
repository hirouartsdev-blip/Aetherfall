# 03 — Estratégia de desempenho para multiplayer

O objetivo é que o Living World Engine **nunca** seja o motivo de o servidor passar de 50 ms por tick (MSPT). O mod vai ter um teto de custo garantido por código e medido em teste.

## 1. Níveis de simulação

A cada intervalo (por exemplo, 1 s), cada **região** de 8×8 chunks recebe um nível conforme a distância ao jogador mais próximo e se os chunks estão carregados.

| Nível | Quando | O que roda | Frequência |
|---|---|---|---|
| **N1 — Ativo** | Chunks carregados e um jogador a ≤ 64 blocos (configurável) | Entidades materializadas, IA completa, combate, construção bloco a bloco, rotinas | Tick normal, com orçamento |
| **N1b — Visível** | Chunks carregados, mas o jogador está longe (64 a 128 blocos) | Entidades existem, mas com sensores e pathfinding em frequência reduzida e decisões simplificadas | A cada 4 a 10 ticks |
| **N2 — Abstrato** | Chunks descarregados ou sem jogador perto | Sem entidades. Economia, construção como progresso, caravanas na rota matemática, batalhas por modelo de atrito | De um "passo" a cada X segundos até a cada meio dia de jogo, conforme o subsistema |
| **N3 — Dormente** | Regiões longe de **todos** os jogadores por muito tempo | Só os eventos agendados (chegada de caravana, fim de construção). O resto é calculado de forma **preguiçosa** ao reabrir ("o que aconteceu nesses 3 dias?") | Sob demanda |

**Transições:**
- **Materializar:** ao subir para N1, as Personas que deveriam estar ali (pela agenda e pelo lar) viram entidades na posição plausível.
- **Desmaterializar:** ao descer de nível, as entidades são salvas na Persona e removidas. Uma histerese evita pisca-pisca na borda do alcance.

## 2. Orçamento por tick (o ponto mais importante)

Todo o trabalho do mod passa por um **agendador central com orçamento de tempo**:

- O orçamento padrão é de **2 ms por tick** para toda a simulação (configurável). Com o servidor sobrecarregado (MSPT > 45), o orçamento cai automaticamente.
- As tarefas ficam em **filas por prioridade**. O que não cabe no tick fica para o próximo, em rodízio justo entre civilizações e regiões.
- Os cálculos pesados (planejador estratégico, recálculo de opiniões agregadas, planejamento urbano) são **fatiados** em pedaços pequenos que podem pausar e continuar.
- Os cálculos que não tocam o mundo (economia abstrata, diplomacia, batalhas abstratas) podem rodar numa **thread de trabalho** sobre um retrato (snapshot) dos dados. Os resultados são aplicados na thread principal. Nada que toque blocos ou entidades sai da thread principal.

## 3. Limites rígidos (configuráveis pelo administrador)

| Limite | Padrão proposto |
|---|---|
| Entidades do LWE materializadas no mundo todo | 300 |
| Entidades do LWE por jogador (raio N1) | 60 |
| Entidades por batalha materializada | 40 por lado |
| Cálculos de pathfinding por tick | 8 |
| Blocos colocados por construtores por tick (global) | 20 |
| Aplicação de mudanças pendentes por chunk carregado | 500 blocos por tick, com orçamento |
| Civilizações | 12 |
| Assentamentos por civilização | 20 |
| Aeronaves físicas simultâneas (sub-levels do Sable) | 6 |
| Projéteis ativos de aeronaves | 100 |

Quando um limite é atingido, o sistema **degrada com elegância**: materializa menos entidades e resolve o resto abstratamente. Nunca trava e nunca gera entidades sem controle.

## 4. Regras específicas

- **Nunca forçar chunks.** O Sable tem tickets de *force-load* (`ServerSubLevelContainer.addForceLoadTicket`), e **não vamos usá-los**. Caravanas, exércitos e frotas que entram em chunks descarregados passam ao nível abstrato.
- **Pathfinding:** fila global, caminhos guardados para rotas fixas e, em viagens longas, navegação por pontos de rota em vez de um caminho único gigante.
- **Varreduras:** detectar casas, analisar terreno ou procurar lotes nunca é contínuo. Só acontece por evento ou intervalo, com raio limitado e fatiado no agendador.
- **Rede:** pacotes pequenos e apenas para jogadores que rastreiam a entidade. O diálogo e as telas são enviados sob demanda. Nenhuma sincronização periódica de dados de simulação.
- **Persistência:** salvar somente o que mudou (marcação de "sujo" por fragmento), gravação assíncrona e nenhum salvamento global em tick crítico.
- **Memória (RAM):** as Personas dormentes ficam compactadas (memórias resumidas). As regiões N3 podem ficar só em disco e ser carregadas sob demanda.

## 5. Diagnóstico

O comando `/lwe diag` (somente operadores) mostra:
- o tempo médio, p95 e máximo por subsistema (ms por tick), nos últimos 1, 5 e 15 minutos;
- o tamanho das filas do agendador e as tarefas adiadas;
- as entidades materializadas por tipo e por jogador, e quantas Personas, assentamentos, caravanas e aeronaves existem;
- os bytes por segundo de pacotes do LWE;
- o tempo de salvamento.

Também haverá `/lwe diag export`, que grava um CSV para comparar entre versões.

Se o **spark** estiver presente (útil no servidor de testes), cada subsistema aparece com um nome identificável no perfil.

## 6. Configuração administrativa

Será um arquivo `livingworld-server.toml` (config de servidor do NeoForge, recarregável) com:
- ativação por módulo (civilizações, memória, economia, construção, militar, arcano, aéreo e cada integração);
- todos os limites da seção 3;
- frequências e orçamento por tick;
- distância de cada nível de simulação;
- intensidade e frequência de guerras, caravanas e eventos.
