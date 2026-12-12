# 09 — Fase 2: núcleo da simulação (resultados)

Data: 2026-12-12. Código em `mods/living-world-engine/`.

## O que foi feito

O núcleo funciona **sem nenhum asset externo** e sem dependências obrigatórias além do NeoForge.

| Parte | O que faz |
|---|---|
| Espécies, facções e civilizações | Definidas em JSON de datapack (`data/<ns>/livingworld/...`). Espécie ≠ facção: a Legião Pillager tem Illagers, Goblins e Ogros. Zumbis, esqueletos, creepers e aranhas são espécies não conscientes (não entram em política nem em memória). |
| Persona × corpo | Cada NPC é um registro persistente (Persona). A entidade no mundo é só um "corpo" temporário criado perto dos jogadores e removido quando eles se afastam; nunca é salvo no chunk. |
| Memória individual | Até 32 lembranças por NPC (salvou minha vida, atacou meu grupo, roubou, traiu…), com intensidade, esquecimento gradual e lembranças marcantes que duram muito mais. |
| Opinião | Seis valores separados: confiança, medo, gratidão, ressentimento, respeito e familiaridade, modulados pela personalidade (rancor, empatia, coragem). |
| Perdão | Depende de empatia, rancor, reparação depois da ofensa e tempo. Uma boa ação não apaga uma série de agressões; nunca passa de 85% de perdão. |
| Boatos | Só testemunhas sabem do que viram. Contam a no máximo 4 pessoas por dia, perdendo detalhes a cada repasse. Mensageiros levam notícias a outras regiões com tempo de viagem e podem ser interceptados. |
| Reputação em 5 camadas | Indivíduo → grupo → comunidade (o líder pesa 3×) → facção (com decretos) → civilização (com diplomacia). Ajudar um Goblin não torna todos os Goblins seus amigos. |
| Diplomacia | Tabela simétrica entre facções; sem acordo, vale a postura mais desconfiada das duas. |
| Decisão | Cada NPC escolhe uma atitude (ajudar, negociar, ignorar, fugir, atacar…) pesando sua opinião e as ordens da facção conforme a lealdade dele. |
| Desempenho | Todos os trabalhos rodam num agendador com orçamento de 2 ms por tick, divididos ao longo de vários ticks. Corpos só nascem em chunks já carregados por jogadores; o mod nunca carrega chunk. |
| Persistência | Save versionado (`livingworld.dat`) com gravação atômica e cópia `.bak`. Um save ilegível desliga a simulação e é preservado byte a byte, sem sobrescrever. |
| Administração | Configuração do servidor (`livingworld-server.toml`) e comandos `/lwe diag`, `/lwe defs`, `/lwe spawn`, `/lwe info`, `/lwe settlement create`, `/lwe debug witness`. |

## Testes

### Testes automáticos da simulação (42, todos passando)

Incluem testes de propriedades (jqwik) para memória e opinião, viagem e interceptação de mensageiros, testemunhas mortas, boatos graduais, "ajudar um Goblin ≠ ajudar todos", camadas de reputação, diplomacia, ida e volta do save completo, limite de Personas e determinismo.

Teste de carga: 2.000 NPCs em 50 assentamentos, 100 dias simulados (2,4 milhões de ticks) em 1,9 s.
- p99,9 do tick: 1,4 ms.
- Pior tick: 8 ms, em 8 ticks de 2,4 milhões. O log do coletor de lixo do Java mostra pausas de 4,5 a 7,9 ms no mesmo período, então esses picos vêm das pausas do Java no teste (heap pequeno), não do código. No servidor real, com 8 GB, o pior tick do mod foi 0,39 ms.

### GameTests dentro do Minecraft (5, todos passando)
1. Corpo descarregado e recriado mantém o estado da Persona.
2. Matar um corpo gera testemunhas e memória.
3. O mod nunca força carregamento de chunk.
4. O mundo sobrevive à ida e volta em NBT.
5. Save ilegível é preservado e a simulação fica desligada.

### Servidor dedicado com o Aetherfall completo
- NeoForge 21.1.268, 225 mods do pack que rodam em servidor + Living World, mundo de teste separado (`lwe-teste`), 8 GB.
- Carga: 2.000 NPCs em 50 assentamentos e 17 eventos com testemunhas.
- Após 4 minutos: 20 TPS, tick total do servidor 1,79 ms, Overworld 0,68 ms.
- Living World: pior tick 0,39 ms. Médias: mensageiros 39 µs, corpos 18 µs, boatos 36 µs. Nenhum erro.
- Save: `livingworld.dat` com 212 KB (981 KB descomprimido), 19,8 ms para codificar, `.bak` criado.
- Reinício: os 2.000 NPCs, 50 assentamentos e 17 boatos voltaram iguais.

## Calibração para 10 jogadores

O servidor terá no máximo 10 jogadores. Os padrões ficaram assim:
- `maxBodies` 200 (corpos ao mesmo tempo no servidor).
- `maxBodiesPerPlayer` **20** (era 40): com 10 jogadores espalhados, 10 × 20 = 200, então nenhum jogador fica sem NPCs por causa de outro.
- `maxPersonas` 2.000 — testado acima, com folga grande.

## Limitações (não escondidas)

1. **Corpos com jogadores reais não foram testados no pack completo.** Não há cliente modded neste ambiente, e clientes de teste vanilla não entram num servidor modded. Isso foi coberto só pelos GameTests (com jogador simulado). Precisa de um teste com você ou alguém do servidor antes de considerar pronto.
2. **A aparência dos NPCs é provisória** (modelo e skin padrão do Minecraft). Os modelos de verdade vêm na Fase 3.
3. **O save é codificado na thread principal** (~10 µs por NPC, 19,8 ms para 2.000). Aceitável hoje; se o número de NPCs crescer muito, mover para outra thread.
4. **Ainda não há comportamento no mundo:** os NPCs lembram, opinam e espalham boatos, mas ainda não andam por rotinas, trabalham ou constroem. Isso é Fase 3 e 4.
5. O barramento de eventos ainda não tem ouvintes (os módulos que vão usá-lo vêm nas próximas fases).

## Próximo passo: Fase 3

Civilização Goblin/Ogro: pequenos grupos, profissões, rotinas, acampamento, estoque por NPC e da comunidade. Junto, o protótipo visual do Ogro (D3) para comparar com o do Kings and Monsters antes de decidir.
