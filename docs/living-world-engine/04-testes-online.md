# 04 — Testes 100% online (sem usar o seu computador)

Você não precisa emprestar o computador. Todos os testes abaixo rodam no ambiente na nuvem desta sessão. Medi o ambiente:

| Recurso | Disponível |
|---|---|
| CPU | 4 vCPUs |
| RAM | 15 GB |
| Disco livre | ~60 GB |
| Java | OpenJDK 21 |
| Acesso confirmado | Instalador do NeoForge 21.1.268 (maven.neoforged.net), metadados e jars da Mojang, CDN do Modrinth, zip do pack no Drive, GitHub |
| Render por software | Xvfb + Mesa (llvmpipe) instalados |

Importante: o ambiente é temporário. Tudo o que importa (código, configurações de teste, resultados de desempenho) será **commitado** no repositório.

## Camadas de teste

### Camada 1 — Testes unitários do núcleo (`lwe-sim`, sem Minecraft)
- JUnit 5 e testes baseados em propriedades (jqwik).
- **Memória:** decaimento, perdão, a coexistência de gratidão com ressentimento, o limite de memória e a fidelidade dos boatos por salto.
- **Propagação:** um evento numa vila **não** pode ser conhecido em outra antes do tempo de viagem do comerciante.
- **Economia:** conservação de recursos (nada aparece do nada), escassez, preços e caravanas.
- **Diplomacia:** nenhuma civilização declara guerra sem capacidade militar e logística.
- **Simulações longas determinísticas:** 1.000 dias de jogo com N civilizações a partir de uma semente fixa, verificando invariantes (população ≥ 0, estoques coerentes, nenhum estado impossível).
- Rodam em segundos e também no GitHub Actions a cada push.

### Camada 2 — GameTests do NeoForge (servidor headless)
- Usa o framework oficial de GameTest (`runGameTestServer`). O servidor sobe sem jogadores, executa testes num mundo de teste e sai com código de erro se algo falhar.
- Exemplos:
  - um Goblin ferido salvo por um jogador falso (`FakePlayer`) registra a memória;
  - uma casa válida é detectada;
  - um construtor coloca a estrutura certa;
  - a Persona sobrevive ao descarregar e recarregar o chunk;
  - a aeronave perde o piloto e cai.
- Também roda no GitHub Actions.

### Camada 3 — Servidor dedicado com o pack Aetherfall de verdade
- Monto um servidor NeoForge 21.1.268 aqui e instalo **os mods do pack que rodam no servidor** a partir do próprio `manifest.json`, conferindo o SHA-1, como já fiz na pesquisa.
- Os mods somente de cliente (shaders, Sodium, Iris, etc.) são identificados e ficam de fora.
- Isso valida a inicialização, os conflitos de mixin e registro, a compatibilidade com Sable, Aeronautics, Iron's e K&M, e o salvar e carregar.
- O mundo de teste é sempre **separado**. Nada toca o mundo de produção do Aetherfall (regra 22).

### Camada 4 — Carga e desempenho com "jogadores" simulados
- Não existem clientes reais suficientes aqui, então simulo a presença: um comando de teste cria **jogadores falsos** com tickets de carregamento de chunk iguais aos de um jogador real, espalhados por regiões diferentes do mapa.
- Esse recurso existe **só no servidor de teste** e é desativado em produção.
- Os cenários são os pedidos na especificação (11.5):

| Cenário | O que medir |
|---|---|
| Aldeia pequena (10 NPCs) | MSPT, ms/tick do LWE |
| Cidade grande (150 Personas, 60 materializadas) | MSPT, entidades, pathfinding por tick |
| 8 civilizações em N2 (abstratas) | Custo da simulação abstrata, RAM |
| 20 caravanas simultâneas | Custo do transporte, materializações |
| Guerra terrestre materializada (40×40) | MSPT de pico, entidades, pacotes |
| Guerra aérea (4 naves Sable) | Custo de física, MSPT |
| 6 "jogadores" em regiões diferentes | Custo de N1 em várias regiões ao mesmo tempo |
| Ciclos de carregar e descarregar regiões | Vazamento de memória, tempo de materialização |
| Mundo acelerado (`/lwe time warp`) por dias de jogo | Estabilidade a longo prazo, tamanho do save |

- **Métricas registradas:** MSPT (média, p95, máximo), ms/tick por subsistema do LWE, heap usado, número de entidades, bytes de rede do LWE e tempo de salvamento.
- Os resultados vão para `docs/living-world-engine/perf/` como CSV mais um resumo, para comparar versão a versão.
- Usarei o **spark** (profiler) **somente no servidor de teste**, se você permitir, para ver onde o tempo é gasto.

### Camada 5 — Cliente real headless (conexão e capturas de tela)
- Um cliente Minecraft roda sob **Xvfb com renderização por software (Mesa)** e conecta ao servidor de teste. Isso valida o handshake de mods e registros, a sincronização de entidades e telas, e gera **capturas de tela** para você ver o resultado.
- **Limitações honestas:**
  - A renderização por software é lenta, então serve para validar e fotografar, não para medir FPS.
  - Shaders do Iris e o Distant Horizons dificilmente vão funcionar bem sem GPU, então a parte visual do Aeronautics Horizons não pode ser validada aqui com fidelidade.
  - Com 4 vCPUs, dá para 1 cliente real ao mesmo tempo que o servidor. Vários jogadores simultâneos são cobertos pela Camada 4.
- Quando for viável para você, a validação final de "sensação" e visual pode ser feita no servidor real **com um mundo de teste separado**. Isso fica para a Fase 9, não agora.

## O que "pronto" significa (regra 25)

Uma entrega só é considerada pronta quando:
1. os testes unitários e os GameTests passam;
2. o servidor com o pack real inicializa e salva e carrega sem erro;
3. o cenário de desempenho correspondente foi medido e ficou dentro do orçamento;
4. os resultados estão commitados.
