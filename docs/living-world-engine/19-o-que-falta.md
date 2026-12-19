# 19 — Tudo o que falta fazer no Living World (para a próxima IA)

Escrito em 2026-12-14, ao fim da primeira versão jogável. Este é o documento de trabalho: cada item tem o
que fazer, onde mexer (quando já se sabe) e como saber que ficou pronto. Leia antes
[ESTADO-E-OBJETIVOS](ESTADO-E-OBJETIVOS.md) (o que já existe) e [aprovacoes](aprovacoes.md) (o que o dono
já decidiu).

O que o dono quer, nas palavras dele: **"Eu não quero guerra toda hora, mas eu quero desenvolvimento. Eu
quero sentir que o jogo funciona, que as coisas mudam e as coisas acontecem no jogo."** Tudo aqui segue
essa ordem: primeiro um mundo que cresce e muda; guerra só quando tem motivo, e com consequência.

---

## 0. Regras para quem continuar

- **Falar com o dono em português simples.** Ele não é programador.
- **Nada de asset externo sem aprovação** (modelo, estrutura, textura, som). Mostrar foto, link, autor e
  licença e esperar o "sim". Silêncio não é aprovação.
- **Não inventar API de outro mod.** Antes de usar uma classe do Ice and Fire, Iron's Spells, Create ou
  Aeronautics, abrir o jar do pack com `javap` e conferir. As notas da seção 8 e 9 foram conferidas assim
  em 2026-12-14; o resto precisa ser conferido.
- **Integração sempre opcional:** o mod funciona sem o outro mod instalado (pasta `compat/`, checagem com
  `ModList.get().isLoaded(...)`, classes da integração só carregadas se o mod existir).
- **Não forçar carregamento de chunks** no jogo de verdade. Longe dos jogadores, tudo em números
  (`lwe-sim`).
- **Não estragar saves:** campo novo no save sempre opcional com valor padrão; mudar formato exige
  migração com teste.
- **Nada pronto sem teste:** teste de simulação (JUnit em `lwe-sim`), GameTest (`lwe-neoforge`) e, para
  coisas grandes, rodada no servidor com o pack inteiro (ver [16](16-servidor-de-teste.md)).
- **Branches:** vilas em `claude/living-world-engine-phase-1-kpfpn4`; naves em
  `claude/great-ramanujan-j45teh`; guardas e magos em `claude/lwe-guardas-bombados`. Juntar com merge,
  nunca apagar o trabalho de outro.

---

## 1. Fechar a primeira versão (fazer primeiro)

| # | O que | Onde | Pronto quando |
|---|---|---|---|
| 1.1 | 🟡 **Em andamento (2026-12-16, doc [13](13-naves.md) "Transporte no pack")**: a causa da nave parada para sempre foi achada e corrigida, junto com 8 outros defeitos da corda. Nave presa em árvore (pedido do dono): a tripulação corta a copa (de mão, na velocidade de jogador, se há jogador vendo; direto, se ninguém vê) — testado com fotos; e o capitão que parava do lado do timão sem "chegar" (nave que nunca partia) foi corrigido. Falta uma viagem completa de Vila A a Vila B no teste. — **Missão de transporte das naves trava no pack.** A nave chega, mostra "ancora 19 blocos mais alto" e fica parada; os passageiros não descem. | `ship/aero/` (ciclo da corda e missão), doc [14](14-pendencias-e-planos.md) item 1 | No servidor com o pack, 2 passageiros descem pela corda, ficam na vila de destino e a nave volta. |
| 1.2 | ✅ **Feito (2026-12-16)**: testado no pack reiniciando no meio da descida; a nave desfaz a operação, tenta descer de novo e ninguém se perde. — **Operação da corda não é salva** ao reiniciar o servidor. | `ship/aero/` | Reiniciar no meio da descida e a nave termina ou desfaz a operação sem perder ninguém. |
| 1.3 | ✅ **Feito (2026-12-15, [20](20-vida-da-vila.md))**: 7 dias seguidos sem erro do mod. ✅ **Aldeia no pack (2026-12-16, [22](22-vila-ate-aldeia.md))**: Trigal (Villagers) virou Aldeia com 4 casas e a plantação, e chegou a 13 moradores; corrigidos a ordem das obras, mineiros presos nas copas e moradores presos em caverna. — **Rodada longa no pack:** 7 dias de jogo seguidos com 3 povoados (Goblin, Pillager, Villager) sem reiniciar. As rodadas até agora foram de 2 a 3 dias. | `tick sprint` no servidor de teste | Alguém chega a Vila; uma obra parada troca de madeira sozinha; nenhum erro no log. |
| 1.4 | ✅ **Feito (2026-12-15, [20](20-vida-da-vila.md))** — **Progresso de obra se perde ao reiniciar** (`buildingProgress` é transitório). Uma obra parada nunca acumula os 2 dias para trocar de madeira se o servidor reinicia todo dia. | `WorldSim` (salvar o contador de dias parados na `Building`) | Teste: salvar, carregar e o contador continua. |
| 1.5 | ✅ **Feito (2026-12-15)**: no pack um povoado Goblin surgiu sozinho a ~100 blocos do jogador; rochedos do Terralith e plantas de mods não bloqueiam mais. — **Vilas surgem sozinhas** no mundo novo (fundação automática) só foi vista em teste curto. Conferir ritmo e lugares no pack. | `Founder` | Em 5 dias de jogo surgem 1 ou 2 povoados em lugares planos, longe de outras vilas. |
| 1.6 | ✅ **Feito (2026-12-15, [20](20-vida-da-vila.md))**: folga de verdade, nunca destino na água, rede de segurança de 30 s, fiscal `/lwe diag idle`. — **Villagers parados, boiando ou atravessando o chão** ([18](18-bugs-da-vila-para-revisar.md)). Parte foi corrigida (morador sem tarefa anda e sai da água; "squeeze" desligado). Falta: trocar `setDuty` de longe por `setDutyWalk`, lazer virar passeio/conversa, destino nunca dentro d'água. | `entity/ai/RoutineStep.java`, `CivilianBody`, `gather/*` | Gravar 1 dia de vila: ninguém parado mais de 1 minuto sem motivo, ninguém na água. |
| 1.7 | **Teste com jogador de verdade** (cliente real, 2 ou mais jogadores). Até agora só jogador falso. | servidor de teste + clientes | Dois jogadores entram, veem a vila, conversam com NPC, ajudam/atacam e a memória funciona. |
| 1.8 | ⚠️ **Em parte (2026-12-15, [20](20-vida-da-vila.md#desempenho-item-18))**: 0,05 ms por tick com 3 jogadores e 4 vilas; falta medir 10 jogadores, 20 vilas e 3 naves. — **Medir desempenho** com 10 jogadores simulados, 20 povoados e 3 naves: tempo de tick, memória, rede. | `/lwe diag` (diagnóstico já existe) | Tick médio do mod abaixo de 5 ms; documento com os números. |
| 1.9 | ✅ **Feito: [21](21-guia-de-instalacao.md)** — **Guia de instalação** para o servidor do dono: dependências (GeckoLib, SmartBrainLib), config, backup do save, comandos de admin. | `docs/` | Dono instala sozinho seguindo o guia. |

---

## 2. Mundo vivo: desenvolvimento acima de tudo

A ideia: o jogador sai, volta dias depois e **percebe que o mundo mudou**: vila cresceu, estrada nova,
comerciante novo, ruína reocupada, notícia de algo que aconteceu longe.

### 2.1 Crônica do mundo (o mais importante para "sentir que acontece") — ✅ FEITO (2026-12-14, ver [20](20-mundo-vivo.md))
- Registro de acontecimentos por povoado e por facção: fundação, nova construção, subiu de nível, fome,
  ataque, morte de um líder, nascimento, chegada de migrantes, rota comercial aberta, nave perdida.
- **Jogador fica sabendo por boato**, não instantâneo: ao conversar com um NPC, ele conta 1 ou 2 notícias
  que conhece (o sistema de boatos `rumor/` já existe; falta gerar notícia de acontecimento).
- Livro "Crônica" que um escriba da vila vende ou dá ao jogador amigo, com a história daquela vila.
- Comando de admin `/lwe chronicle [vila]` para ver tudo.
- Pronto quando: depois de 5 dias de jogo, conversar com um NPC dá notícias reais de outras vilas.

### 2.2 Vida da vila visível
> ✅ **Feito em 2026-12-15 ([20](20-vida-da-vila.md))**: bancos, rodas de conversa, refeição junto, crianças brincando, feira semanal, festas (casamento, nível novo, colheita), cemitério com lápide e luto, casais e nascimentos. Falta: comerciantes de fora de carroça na feira, casa própria do casal, ir ao templo.

- Lazer de verdade: sentar em banco, conversar em dupla (balão ou animação), crianças brincando, refeição
  junto à mesa/fogueira, ir ao templo.
- Feira semanal: um dia por semana o mercado enche, comerciantes de fora chegam com carroça.
- Festas: colheita boa, vitória, casamento (dois moradores com afeição alta passam a morar juntos).
- Funeral e luto: morador morto vira túmulo no cemitério da vila; amigos ficam tristes por uns dias.
- Nascimentos: crianças que crescem e ganham profissão (a população hoje cresce por chegada de moradores;
  falta família).

### 2.3 Líderes e personalidade do povoado — ✅ FEITO ([20](20-mundo-vivo.md), [22](22-vila-ate-aldeia.md)): líder, rumo, sucessão na crônica; o rumo muda a ordem das obras (2026-12-16)
- Cada povoado com um líder (chefe Goblin, prefeito Villager, capitão Pillager) que é uma Persona.
- O líder decide prioridades (crescer, armar, comerciar) conforme a personalidade dele.
- Sucessão quando o líder morre: pode mudar o rumo da vila (vila pacífica vira militarista).
- Jogador pode conhecer o líder; a opinião do líder pesa na reputação da vila inteira.

### 2.4 Crescimento e decadência
> ✅ **Feito em 2026-12-15 ([20](20-vida-da-vila.md))**: migração por fome (a pé), refugiados depois de batalha perdida, teto de povoados por região. 🟡 **Estradas entre vilas (2026-12-16, [22](22-vila-ate-aldeia.md))**: feitas na simulação (obra, crônica, caravana mais rápida); falta pôr os blocos no mundo. Falta: refugiados sem vila amiga fundarem vila nova.

- Vila sem comida perde gente (migram para vila vizinha da mesma facção, não somem).
- Vila destruída gera **refugiados** que vão para outra vila ou fundam outra.
- Ruínas são reocupadas (já existe) — mostrar na crônica.
- Estradas entre vilas da mesma facção (hoje só estradas dentro da vila).
- Teto configurável de povoados por região para o servidor não lotar.

### 2.5 Estações e clima (se fizer sentido com o pack)
- Inverno: colheita menor, consumo maior, mais lenha. Verificar se o pack tem mod de estações antes.

### 2.6 Expedições de exploração — ✅ FEITO ([20](20-mundo-vivo.md)); falta achar estruturas reais de outros mods
- Grupos que saem para explorar, achar minério raro, ruínas, estruturas de outros mods, e voltam com
  notícia e recurso. Pode achar a base do jogador e lembrar dela.

---

## 3. Economia, comércio e caravanas

| # | O que |
|---|---|
| 3.1 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)). **Depósito (E6d):** bloco físico com o estoque da vila. Jogador pode doar (gratidão) ou roubar (ressentimento, guardas reagem). |
| 3.2 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)); falta rodada no pack. **Caravanas terrestres** entre vilas da mesma facção e aliados: carroça ou animais de carga, escolta de guardas, rota pela estrada. Longe dos jogadores, viagem em números com chance de ataque por monstros/bandidos. |
| 3.3 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)). **Caravana atacada:** sobreviventes contam quem atacou; a vila manda patrulha se tiver gente e o agressor estiver perto (nada mágico). |
| 3.4 | 🟡 **Em parte 2026-12-14**: preços com falta prontos e usados pelas caravanas; falta o comerciante usar com o jogador. **Preços que mudam:** item escasso fica caro, item sobrando fica barato. O comerciante da vila usa esses preços com o jogador. |
| 3.5 | 🟡 **Em parte 2026-12-14**: as rotas de caravana já nascem da falta e da sobra. **Especialização:** vila de mina vende pedra/ferro, vila de fazenda vende comida, vila de madeira vende tábua. Rotas nascem da falta de um e sobra do outro. |
| 3.6 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)). **Pescador na economia** (pedido da sessão dos guardas): pesca rende peixe longe dos jogadores; a vila escolhe pescadores sozinha. |
| 3.7 | ✅ **Flechas feitas 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)); munição de canhão continua sendo pedregulho (2 por bala, ShipSupply). **Fabricar flechas** e munição de canhão no estoque (hoje vêm por comando). |
| 3.8 | **Farmer's Delight** (está no pack; a lavoura de tomate já é reconhecida): cozinheiro faz pratos do mod (tomate, sopas, lanches) que alimentam mais; integração opcional por receita/tag, conferindo IDs no jar. |
| 3.9 | **Create** (está no pack): vilas Villager e Goblin desenvolvidas montam oficinas com moinho e esteira (estrutura aprovada pelo dono), produzindo mais rápido. Começar só visual + bônus em números. |
| 3.10 | Roubo de animal do cercado gera memória; terra cavada passa pelo estoque. |

---

## 4. Diplomacia e guerra (rara, com motivo e com consequência)

O dono não quer guerra toda hora. Regras para todo o sistema:

- **Guerra precisa de motivo** registrado: disputa de território, ataque a caravana, assassinato, aliança
  com inimigo, fome (saque por necessidade). Sem motivo, não há guerra.
- **Custo:** guerra gasta comida, armas e gente. Facção cansada de guerra (perdas altas) pede trégua.
- **Configuração** `war.intensity` (0 = nunca, 1 = raro, padrão, 2 = normal, 3 = frequente) e dias mínimos de
  paz entre guerras.

| # | O que |
|---|---|
| 4.1 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)): motivo obrigatório, custo, cansaço, `war.intensity`, dias mínimos de paz. **Ciclo diplomático completo:** neutro → tensão → guerra → trégua → negociação → paz/aliança. Hoje existe o estado e a guerra começa num ataque; falta trégua, paz e aliança acontecerem sozinhas. |
| 4.2 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)): emissário anda até a capital; paz e aliança só quando ele chega; matá-lo = procurado. **Mensageiros e emissários** físicos (já existe `Courier` para boatos): emissário vai à capital do outro propor trégua, comércio ou aliança. Matar o emissário é crime grave. |
| 4.3 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)): tensão por sobreposição e `/lwe territory`. **Território:** cada povoado reivindica uma área; sobreposição gera tensão. Mapa por comando. |
| 4.4 | **Cerco:** tropa acampa perto, corta suprimentos (caravanas não passam), a vila come a reserva; termina em rendição, assalto ou retirada. |
| 4.5 | **Destruição e reconstrução:** construções danificadas (por números longe; por blocos perto, limitado e configurável) e a vila reconstrói depois. Nunca destruir construção do jogador sem config explícita. |
| 4.6 | ✅ **Feito 2026-12-14** ([20](20-economia-caravanas-diplomacia.md)): muda de dono; quem não pode ficar vai a pé para outra vila. **Conquista:** vila vencida pode mudar de facção (moradores ficam com ressentimento) em vez de sumir. |
| 4.7 | **Patrulhas e emboscadas** nas estradas; bandidos (facção sem terra) atacando caravanas. |
| 4.8 | **Jogador na política:** ajudar uma facção na guerra muda a reputação nas duas; pode virar mercenário contratado (contrato já existe para naves). |

---

## 5. Memória, reputação e o jogador

| # | O que |
|---|---|
| 5.1 | ✅ em parte ([20](20-mundo-vivo.md): cumprimenta pelo nome e avisa de perigo; falta desconto, que depende do comerciante da vila, seção 3). NPC que o jogador ajudou **reconhece e cumprimenta** (fala no chat ou balão), oferece desconto, avisa de perigo. |
| 5.2 | ✅ FEITO ([20](20-mundo-vivo.md)): recusa conversa, foge com medo, guarda cobra multa (pagar/pechinchar/vou buscar/recusar), fora da lei é atacado, guardas vão cobrar na casa do jogador. NPC com rancor **recusa negociar**, foge ou chama guarda. Perdão lento com ações boas repetidas. |
| 5.3 | ✅ FEITO para comida, material e monstros ([20](20-mundo-vivo.md)); falta escolta (caravanas) e resgate. **Pedidos do NPC ao jogador:** escoltar caravana, trazer material que falta na obra, matar monstro perto, resgatar mineiro preso. Recompensa e memória. É a forma mais direta de o jogador participar do desenvolvimento. |
| 5.4 | ✅ em parte (`/vila morar`: vizinho, pedidos de qualquer morador; falta cama contar na vila e votar). **Jogador como morador:** casa do jogador dentro da vila conta como parte dela; ele pode votar/ajudar o líder. |
| 5.5 | ✅ FEITO (agachar + clicar mostra no chat). Interface simples (tela ou livro) mostrando o que aquele NPC pensa do jogador, só para ele. |

---

## 6. Naves (sessão das naves — resumo; detalhe em [14](14-pendencias-e-planos.md))

- Itens 1.1 e 1.2 acima.
- Facções usando as naves sozinhas (hoje a Starter e a Akis só aparecem pelo comando): vila com doca e
  material constrói ou compra nave e usa para comércio, patrulha e, raramente, guerra.
- Carvão, munição e carga do estoque da facção.
- Rota e altitude estudando o terreno; tática sem munição (dono decide: recuar ou abordar).
- Besteiros e grupo de desembarque.
- Teste de 1 hora com várias naves e vídeo.
- Depois: "Aeronautics Horizons" (render de naves de longe), [07](07-aeronautics-horizons.md).

---

## 7. Unidades, combate e aparência (sessão dos guardas — detalhe em [17](17-guardas-e-campeao.md))

- Campeão Villager (feito; testado com o pack em 2026-12-16, arma única Stars Edge na tela), Pillager bombado,
  mecânico, estudioso, mago e Golem dos Pillagers (arte própria: mostrar ao dono antes).
- Armaduras nos corpos; **Better Combat opcional**: se instalado, NPC usa as mesmas animações do jogador
  por tipo de arma. ✅ Conferido no pack inteiro (2026-12-16): os golpes chegam pelo Better Mob Combat.
- Vigias com luneta (animação do jogador).
- Roupa própria para Goblin e Ogro magos.
- Entrada de 2 portas dos Ogros nas construções novas (feito nas casas dos Ogros; conferir nas outras).
- Decisão aberta D3: Ogros próprios substituem os do Kings and Monsters?

---

## 7c. Animações dos NPCs (sentar, dormir, andar) — ✅ FEITO (2026-12-17, ver [22](22-animacoes-dos-npcs.md))

- ✅ Só senta quem está num assento de verdade (banco, degrau, laje) e parado; nunca no chão porque parou de andar.
- ✅ Ninguém anda na pose de sentado: levanta ao andar, ser empurrado, entrar na água ou montar; uma decisão só de
  "sentado" por quadro (corpo, pernas e FA+Player/Fresh Moves concordam).
- ✅ Dormir é deitar na cama com a pose de dormir do jogador; de manhã (ou atacado, chamado, fugindo) levanta.
  Sem cama: de pé perto do centro. Cama de outro: de pé ao lado.
- ✅ Corrigido junto: quem chegava no banco levantava no tick seguinte (o "ande até o banco" continuava ligado).
- Falta: **moradores não abrem portas** (não chegam na cama de casa com a porta fechada; no teste tirei a porta).
  Fora da área das animações; ver doc 22.
- Falta o dono conferir no jogo dele: guarda andando com o FA+Player/Fresh Moves balança as pernas? (No computador de
  teste o pack roda a 2 quadros por segundo e não deu para medir.) Se ainda deslizar, opção: desligar as animações do
  pacote só nos moradores enquanto andam (decisão do dono).

---

## 7b. Combate tático — ✅ FEITO (2026-12-15, ver [21](21-combate-tatico.md))

- Escudo como o do jogador (contra besta mirando, flecha e golpe; machado desliga; escudo levantado deixa lento).
- Formações de Villagers e Pillagers: parede de escudos, roda, tartaruga, cerco, flanco e recuo em ordem; atiradores
  de longe, no alto e em fogo contra fogo.
- Goblins em bando (enxame, fuga, provocação, catam itens) e Ogros brutos (investida, golpe em área).
- Simply Swords opcional: armas por facção e patente, arma única do Campeão, habilidades nos NPCs.
- ✅ **Teste com o pack inteiro (2026-12-16, [21](21-combate-tatico.md#teste-com-o-pack-inteiro-2026-12-16))**: sem erro;
  golpes do Better Combat nos Villagers, Pillagers e Campeão (pelo Better Mob Combat); armas de outros mods; Goblins e
  Ogros com o modelo próprio.
- ✅ **Efeito da arma única na tela** (Stars Edge do Campeão) e **fuga do bando Goblin** gravados em vídeo.
- ✅ **Formação não troca mais rápido demais**: esperas mínimas entre trocas, contato do choque com memória, recuo e roda
  demoram para desfazer.
- Falta: armas saindo do estoque da vila (economia); cliente real entrando no servidor dedicado com o pack.
- ✅ **Usar as construções (2026-12-16, [21](21-combate-tatico.md#usar-as-construções-a-seu-favor-2026-12-16))**: vantagem de
  altura, atiradores e magos sobem no alto, guardas no portão (atrás dele fechado, parede no vão aberto), mago no muro
  cura e ataca quem quebra, Ogro quebra portão, Goblins procuram outra entrada. Falta: as muralhas reais do chat das
  construções registrarem no `DefenseSites` (combinado).
- ✅ **Incursão em estrutura perigosa (2026-12-16, [21](21-combate-tatico.md#incursão-em-estrutura-perigosa-2026-12-16))**:
  tapar entradas com pedregulho do estoque ou entrar, quebrar spawner no tempo de um jogador e pôr tocha; em números
  longe dos jogadores. Falta o chat das vilas ligar o registro de estruturas e o vídeo.
- ✅ **Aventureiros nas masmorras (2026-12-16, [21](21-combate-tatico.md#aventureiros-nas-masmorras-2026-12-16))**: abrem
  baús (Lootr incluso), vestem o melhor, acessórios do Curios, maldição (mago tira), estoque e tesouraria, mochila e roubo
  de quem mexe. Falta (chat das vilas): mercado, guilda e ferreiro forjando com os itens.
- ✅ **Aventureiros no Dungeon Crawl de verdade (2026-12-17, [21](21-combate-tatico.md#aventureiros-no-dungeon-crawl-de-verdade-2026-12-17))**:
  mapa da masmorra (escada em espiral, nado, grades), abrem os baús andar por andar, voltam pelo mesmo caminho quando
  fica feio. Testado no pack: 11 baús em 10 minutos. Testes que montam o cenário do zero (porta do outro lado de um lago,
  masmorra com escada descendo) para valer em qualquer mundo: passam.

---

## 8. Integração com Ice and Fire (nova, grande)

**O que tem no pack (conferido no jar em 2026-12-14):**
- `IceAndFireCE-neoforge-2.0-beta.16-hiro-flight.3.jar` — Ice and Fire **Community Edition**, licença
  **LGPL-3.0** (permite usar a API dele; não copiar código para dentro do nosso). É uma **versão
  personalizada do dono** ("hiro"): a classe do dragão tem campos `hiroHomePatrolCenter` e `hiroTamedMode`.
  **Perguntar ao dono o que essas mudanças fazem antes de depender delas.**
- **Como pegar o jar:** na raiz do repositório,
  `python3 -I docs/living-world-engine/ferramentas/baixar_mods_do_pack.py /tmp/mods IceAndFireCE`
  (baixa do zip do pack no Google Drive, listado em `launcher-go/manifest.json`; testado em 2026-12-14). O
  ambiente precisa liberar `drive.usercontent.google.com`. **O código-fonte da modificação não está no
  repositório**: só o jar compilado. Dá para ler as classes com `javap`, mas o porquê das mudanças só o dono
  sabe.
- Depende de `uranus-2.4` (biblioteca dos mesmos autores). Também há `iceandfirexbettercombat`.
- Criaturas (`iceandfire:`): `fire_dragon`, `ice_dragon`, `lightning_dragon`, `black_frost_dragon`,
  `troll`, `cyclops`, `hydra`, `gorgon`, `siren`, `sea_serpent`, `cockatrice`, `deathworm`, `amphithere`,
  `hippogryph`, `hippocampus`, `pixie`, `stymphalian_bird`, `ghost`, e a família Dread (`dread_knight`,
  `dread_lich`, `dread_queen`, `dread_thrall`, `dread_ghoul`, `dread_beast`, `dread_horse`,
  `dread_scuttler`). **Não há Myrmex** nessa versão.
- Estruturas: cavernas e ninhos de dragão (fogo, gelo, raio), caverna do ciclope, caverna da hidra,
  templo da górgona, cemitério, mausoléu, vila das fadas, ilha da sereia, ruínas Dread, e a casa do
  **escriba** nas vilas (`village/*_scriber_1`).
- Classe base do dragão: `com.iafenvoy.iceandfire.entity.DragonBaseEntity` (estende `TamableAnimal`; tem
  `dragonType`, `homePos`, `flightManager`, `burningTarget`). Interfaces úteis já no mod:
  `IVillagerFear` e `IAnimalFear` (o próprio mod faz aldeões fugirem de dragões).
- Eventos públicos em `com.iafenvoy.iceandfire.event.IafEvents` (sistema de eventos do Uranus, não do
  NeoForge): `ON_GRIEF_BREAK_BLOCK`, `ON_DRAGON_DAMAGE_BLOCK`, `ON_DRAGON_FIRE_BLOCK`. Servem para saber
  quando um dragão queima ou quebra blocos (por exemplo, dentro de uma vila). **Conferir a assinatura
  exata com `javap` antes de usar.**

**Plano (módulo opcional `compat/iceandfire`):**

| # | O que | Por quê |
|---|---|---|
| 8.1 | ✅ **Feito** ([20](20-feras-e-mana.md)). **Dragões como a maior ameaça natural.** Dragão perto de vila: moradores fogem para dentro, guardas atiram, sino toca. Longe dos jogadores, em números: chance de ataque de dragão a vilas perto de ninhos, com casas queimadas, mortos e estoque perdido. | Eventos grandes e raros que mudam o mundo sem guerra. |
| 8.2 | ✅ **Feito** ([20](20-feras-e-mana.md)). **Reconstrução depois do dragão:** usar `ON_DRAGON_FIRE_BLOCK`/`ON_DRAGON_DAMAGE_BLOCK` para marcar construções danificadas; a vila repõe os blocos pela obra normal. | O jogador vê a vila queimada e depois reconstruída. |
| 8.3 | Em parte ([20](20-feras-e-mana.md)): evento `BeastEvents.Raided` pronto e boato de quem mata a fera; falta a crônica (sessão B) usar o evento. **Crônica e boatos de dragão:** "um dragão de gelo atacou a Vila do Vale"; viajantes avisam o jogador. | Sensação de mundo vivo. |
| 8.4 | Em parte ([20](20-feras-e-mana.md)): expedição ao ninho mata o dragão e traz troféus; falta caçada a troll e grupo andando no mundo. **Caçadas organizadas:** vila grande e militarista monta expedição contra dragão jovem ou troll que ameaça a região (só se tiver força; perdas reais). Sucesso traz escamas, ossos e sangue de dragão para o estoque. | Desenvolvimento com risco, não guerra entre povos. |
| 8.5 | **Materiais do Ice and Fire na economia:** escama, osso de dragão, aço de dragão, prata e safira como itens raros; ferreiro de vila desenvolvida forja armas melhores com eles; comerciantes vendem caro. Conferir IDs dos itens no jar. | Progressão da vila (madeira → pedra → ferro → material de dragão). |
| 8.6 | ✅ **Feito** em números ([20](20-feras-e-mana.md)): expedição ao ouro do ninho. **Ninhos e cavernas como alvos de exploração:** expedições de mineração evitam ou procuram (com escolta) as cavernas de dragão pelo ouro do tesouro. | Usa estruturas que já existem no mundo. |
| 8.7 | ✅ **Feito** ([20](20-feras-e-mana.md)), menos caravanas (ainda não existem). **Trolls, ciclopes, hidras, górgonas e família Dread** como ameaças instintivas (como zumbis), atacando caravanas e vilas próximas das estruturas deles. Dread: ameaça rara de "invasão de mortos" saindo das ruínas Dread. | Perigo que une facções (trégua contra ameaça comum). |
| 8.8 | **Montarias:** hipogrifos como cavalaria aérea de elite de uma facção desenvolvida (ex.: Villagers), hipocampos para vilas costeiras. Começar só como unidade rara; checar se dá para um NPC montar sem o jogador (API de montaria do mod). | Variedade militar e visual. |
| 8.9 | **Serpentes marinhas e sereias** atacando barcos e vilas costeiras; rotas de barco evitam ilhas de sereia. | Perigo no mar. |
| 8.10 | **Fadas (pixies):** vila das fadas como vizinho neutro; roubam itens; magos Villager podem negociar com elas. | Detalhe de mundo. |
| 8.11 | **Escriba:** a casa do escriba que o Ice and Fire põe nas vilas entra no catálogo de construções (estrutura já aprovada para uso: "Pode usar tudo" do dono) e o escriba vende a crônica da vila (2.1). | Liga Ice and Fire à vila. |
| 8.12 | ✅ **Feito** ([20](20-feras-e-mana.md)), aprovado pelo dono: ovo de expedição, choca, patrulha a vila, defende e vai à guerra. **Dragão domado por facção (o mais difícil, por último):** só depois de tudo acima, e só se a API da versão do dono permitir comandar o dragão (os campos `hiroTamedMode`/`hiroHomePatrolCenter` sugerem modo de patrulha). Ex.: capital Pillager com um dragão guardião. **Precisa aprovação do dono e conferência da API.** | Momento épico, muito raro. |

**Pronto quando:** sem o Ice and Fire, nada muda; com ele, num teste de 3 dias perto de um ninho de dragão,
a vila sofre um ataque, perde algo, a crônica registra e a vila reconstrói.

---

## 9. Integração com Iron's Spells (já começada)

**No pack:** `irons_spellbooks-1.21.1-3.16.3` (licença "All Rights Reserved": só chamar a API em tempo de
jogo, nunca copiar nem distribuir nada dele), mais addons (`irons_jewelry`, `irons_artifice`,
`irons_apothic`, `wind_spellbooks`, `somakespells`, `ironsable`…).

**Já feito** ([17](17-guardas-e-campeao.md)): magos com grimório e graus (Aprendiz a Arquimago), aprendem
na biblioteca, lançam as magias do Iron's e dos addons (111 no teste), curam, protegem, invocam; sem o
Iron's jogam poções.

| # | O que |
|---|---|
| 9.1 | ✅ **Feito** ([20](20-feras-e-mana.md)). **Mana e custo real:** mago sem mana para e recua; mana volta com descanso. Conferir se a API de mob conjurador do Iron's já controla mana para NPC. |
| 9.2 | **Recursos de magia na economia:** essência arcana, pergaminhos, tinta; a vila precisa produzir ou comprar para formar magos e lançar magias fortes. IDs conferidos no jar. |
| 9.3 | **Mesa de inscrição e biblioteca do Iron's** como construções funcionais da vila (se houver estrutura no pack; a torre de mago do Iron's já está no catálogo). |
| 9.4 | ✅ **Feito em parte** ([20](20-feras-e-mana.md)): barreira arcana do dono na Cidade, abastecida pelos magos, sobe no ataque. ✅ Cura nos guardas em qualquer luta (2026-12-16). Falta escudo nos guardas e ward em construção. **Defesa mágica da cidade:** mago na muralha com escudo, cura em guardas, ward em construção importante durante ataque. |
| 9.5 | **Pillager mago e Evocador** com escolas próprias (já há `evoker.json`); **Goblin xamã** com escolas da natureza/sangue. |
| 9.6 | **Magos a bordo das naves** (sessão das naves): já não atiram através da própria nave; falta entrarem na tripulação. |
| 9.7 | **Animação de magia** do jogador nos NPCs e roupa própria para Goblin/Ogro magos. |
| 9.8 | **Comércio de magia:** mago da vila vende pergaminho ao jogador amigo; ensinar magia como recompensa de pedido (5.3). |
| 9.9 | ✅ **Feito nas regras (2026-12-16, [21](21-combate-tatico.md#magos-2026-12-16))**: elemento contrário, sem magia do mesmo elemento; falta ver contra dragão de verdade. Magia contra dragões (8.1/8.4): magos de gelo contra dragão de fogo e vice-versa. |

---

## 10. Outros mods do pack que podem entrar (todos opcionais, conferir jar e licença antes)

- **Farmer's Delight** e addons de comida (Barbeque's Delight, Ocean's Delight, Vital Delight): pratos na
  economia de comida (3.8).
- **Create:** oficinas e produção (3.9).
- **Alex's Mobs / Alex's Caves, Cataclysm, Mowzie's Mobs, Born in Chaos:** criaturas como ameaças naturais
  ou animais de criação; chefes como eventos raros que afetam regiões inteiras.
- **Better Combat:** animações dos NPCs (sessão dos guardas).
- **Kings and Monsters, Goblin Traders:** decisão D3 e comerciantes Goblin.
- **Estruturas** (CTOV, Towns and Towers, Dungeons Arise, Terralith, Moog's): já usadas; falta trocar blocos
  das que não dá para construir (tendas Illager do Dungeons Arise, torres de mago do Terralith, postos do
  Kings and Monsters).

---

## 11. Decisões que só o dono pode tomar

1. ✅ Respondido (2026-12-15): sim, vilas antigas entram no sistema (feito, ver [20](20-vida-da-vila.md)).
2. O mod passa a usar os Villagers e Pillagers do próprio jogo em vez de criar os dele?
3. D3: Ogros próprios substituem os do Kings and Monsters?
4. Naves sem munição: recuar ou abordar?
5. Oficina/hangar das naves: escolher estrutura (a `engineering_house` foi rejeitada).
6. Construções próprias Goblin/Ogro: aprovar pelas fotos.
7. Ice and Fire: o que fazem as mudanças "hiro" no dragão; facção pode ter dragão (8.12)?
8. Intensidade padrão de guerra (sugestão: 1 = rara).

---

## 12. Ordem sugerida

1. Seção 1 (fechar a v1) — itens 1.1 a 1.4 primeiro.
2. 2.1 Crônica + 5.3 Pedidos ao jogador (o que mais faz o mundo parecer vivo).
3. 3.1 Depósito + 3.2 Caravanas.
4. 4.1 Ciclo diplomático com guerra rara.
5. 8.1 a 8.3 e 8.7 (Ice and Fire: ameaças e reconstrução).
6. 9.1, 9.2 e 9.4 (Iron's: mana, recursos, defesa).
7. Resto, conforme o dono pedir.

---

## 13. Plano do dono de 2026-12-16 (goblins, ogros, diálogo, famílias, música)

Plano completo em [25](25-plano-goblins-ogros-dialogo.md). Dividido entre chats (cada um com o seu branch):

| Item | O quê | Chat / branch | Estado |
|---|---|---|---|
| 13.1 | Conversa automática com NPCs: sessão única, "Deixa pra lá", sem reabrir, câmera e tela, NPC sem vontade não abre nada | Diálogo — `claude/lwe-dialogo` | ✅ (2026-12-17, doc [26](26-conversa-com-npcs.md)): sessão no servidor com 21 testes de simulação e 5 GameTests; usa o painel de conversa do `lwe-mundo-vivo`; câmera centraliza o NPC acima do painel e volta sempre; NPC fica de frente; NPC amigo vem a pé. Fotos no doc. Falta: teste com 2 jogadores de verdade e no pack inteiro |
| 13.2 | Porteiro goblin e convite falso (falas do dono, item mostrado não é gasto, memória do item real) | Diálogo — `claude/lwe-dialogo` | ✅ (2026-12-17, doc [26](26-conversa-com-npcs.md)): falas exatas, batata não gasta, memória guarda `minecraft:potato`, goblin volta a pé, reencontro "convite de batata" só se foi batata. Falta: ligar no gancho da festa do chat Goblins (`Goblins.onPlayerAtDoor`) depois de juntar os branches |
| 13.3 | Goblins: alvo único de travessuras, descobrir a casa do jogador, festa goblin a pé, comandos `/lwe goblins` | Goblins — `claude/lwe-goblins` | ⬜ |
| 13.4 | Ogros: cultura, falas do dono, pesca com lança, caça em grupo, banquete; comandos `/lwe ogres` | Ogros e música — `claude/lwe-ogros-musica` | ⬜ |
| 13.5 | Música (Immersive Melodies opcional, sem áudio duplicado), palmas e dança; comandos `/lwe music` | Ogros e música — `claude/lwe-ogros-musica` | ⬜ |
| 13.6 | Famílias e gerações (primeiro só na simulação, sem modelo novo sem aprovação) | Famílias — `claude/lwe-familias` | ⬜ |
| 13.7 | Alertas de desempenho: `BudgetScheduler` e `EmbodimentManager` estourando o orçamento | Vilas — `claude/lwe-vilas-v2` | ⬜ |
| 13.9 | **Juntar o que ficou de fora** (ver [27](27-mapa-dos-branches.md)): 12 commits do `claude/lwe-combate-tatico` (postura, magias, golem) não estavam em nenhum branch de hoje | IA de combate — `claude/lwe-combate-pack` | ✅ (2026-12-17, commit `ccfa588f`; conferido: nada faltando) |
| 13.8 | Corda e missão de transporte das naves | Naves — `claude/clever-ritchie-p9qhdb` (itens 1.1/1.2) | 🟡 |
