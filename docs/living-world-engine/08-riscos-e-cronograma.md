# 08 — Maiores dificuldades, riscos e cronograma

## Maiores dificuldades técnicas (em ordem)

1. **Continuidade entre simulação abstrata e física.** Materializar e desmaterializar NPCs, caravanas, exércitos e naves sem "teleportes" visíveis, duplicações ou perdas. É o coração do projeto e o maior risco de bugs.
2. **Naves controladas por NPCs no Sable.** Pilotagem estável, tripulação ligada às estações, queda física e reconstrução a partir de plantas, numa API nova (Sable 2.x) que muda entre versões.
3. **Construção física com recursos reais**, sem carregar chunks, com orçamento por tick e com terreno irregular.
4. **Desempenho com o pack inteiro** (248 mods): o orçamento do LWE precisa caber junto com o custo do Create, Sable, DH, Iron's e outros.
5. **Memória e boatos em escala:** milhares de Personas com memória individual sem explodir a RAM nem o tempo de salvamento.
6. **Coexistência com outros mods de IA e estruturas** (Kings and Monsters, CTOV, Smarter Farmers, Guard Villagers, se instalado).

## Riscos

| Risco | Impacto | Mitigação |
|---|---|---|
| A API do Sable ou do Aeronautics muda numa atualização | Aeronaves quebram | Isolar em `compat/sable`, fixar o intervalo de versões e cobrir com GameTests |
| Não existe canhão de verdade no pack | Guerra aérea limitada | Decisão D5 (canhão próprio ou CBC) |
| IA própria do Kings and Monsters disputa os Ogros | Comportamento incoerente | Decisão D3 (entidades próprias) |
| A divergência de licença do Moog's (LGPL × MIT) | Jurídico | Tratar como LGPL e perguntar ao autor |
| Schematics de sites sem licença | Jurídico | Usar só com permissão escrita do autor |
| Ausência de GPU no ambiente | O visual do DH e dos shaders não é validado aqui | Validação visual final no servidor real com um mundo de teste separado |
| Escopo muito grande | Atraso | Entregas pequenas e testáveis, uma por vez, cada uma utilizável |

## Cronograma em entregas pequenas

Cada entrega termina com os testes do doc 04 passando e os resultados commitados. Os tamanhos são relativos (P = pequena, M = média, G = grande).

| # | Entrega | Fase | Tamanho | Critério de pronto |
|---|---|---|---|---|
| E0 | Infra de testes: servidor NeoForge com o pack real nesta nuvem, CI no GitHub Actions, comando de diagnóstico vazio | 2 | P | O servidor sobe com o pack mais o mod vazio; o CI está verde |
| E1 | `lwe-sim`: Espécie, Facção, Civilização (data-driven) e persistência versionada | 2 | M | Testes unitários; save e load com migração |
| E2 | Personas e memória: personalidade, memória episódica, opiniões, perdão | 2 | M | Testes de propriedades da memória |
| E3 | Corpo: materializar e desmaterializar Personas, com uma entidade de teste | 2 | M | GameTest de descarregar e recarregar sem perda |
| E4 | Boatos e camadas de reputação com propagação física | 2 | M | Teste: a notícia só chega com o tempo de viagem |
| E5 | Goblins: entidade, IA básica (SmartBrainLib), rotina e inventário | 3 | G | Multiplayer simulado; MSPT dentro do orçamento |
| E6 | Acampamento Goblin: depósito, coleta real, estoque da sociedade | 3/4 | G | Coleta → depósito → livro-caixa reconciliado |
| E7 | Construção com recursos usando as estruturas aprovadas | 4 | G | Um construtor ergue uma casa aprovada com os materiais certos |
| E8 | Evolução do assentamento e moradia estilo Terraria | 4 | M | Um migrante chega quando há uma casa válida |
| E10 | Unidades novas da Fase 5 (aprovadas em 2026-12-12): Campeão Villager, Bruto Pillager, Pillager mecânico, estudioso, mago (Iron's Spells, opcional) e golem dos Pillagers | 5 | G | Cada unidade com arte aprovada, papel próprio e teste de combate |
| E9 | Aeronautics Horizons (mod separado, se aprovado) | — | M | Tráfego medido; renderização validada |
| E10+ | Villagers, Pillagers, diplomacia, caravanas, guerras e aeronaves (Fases 5–7), cada uma dividida da mesma forma | 5–7 | — | — |

As Fases 8 e 9 (otimização final e integração com o servidor real em mundo separado) acontecem por último, com o desempenho medido em todas as entregas anteriores.
