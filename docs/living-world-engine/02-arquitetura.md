# 02 — Arquitetura proposta do Living World Engine

## 1. Princípio central: o mundo vive em dados, e as entidades são só o "corpo"

O erro clássico de mods de NPCs é tratar a entidade como a fonte da verdade. Quando o chunk descarrega, a entidade some ou congela, e o mundo para.

A proposta separa as duas coisas:

- **Persona**: o registro persistente de cada NPC (identidade, espécie, facção, personalidade, memórias, profissão, lar, estado). Ela **sempre existe** e é salva no mundo.
- **Corpo (Embodiment)**: a entidade Minecraft que representa a Persona **somente** quando há jogador perto e o chunk está carregado. Ao descarregar, o estado relevante volta para a Persona e a entidade sai do mundo.

O mesmo padrão vale para tudo o que é grande:

| Coisa | Registro (sempre existe) | Corpo (só perto de jogadores) |
|---|---|---|
| NPC | Persona | Entidade |
| Assentamento | Settlement (estoques, prédios, plano de expansão) | Blocos reais e baús |
| Caravana | Caravan (rota, carga, escolta, posição na rota) | Entidades da carroça, condutores e guardas |
| Exército | ArmyGroup (efetivo, moral, suprimentos, objetivo) | Algumas entidades representativas |
| Aeronave | Airship (blueprint, dano, tripulação, rota) | Sub-level do Sable (nave física) |

Isso atende de uma vez às regras 2, 15 e 16 da especificação: as civilizações existem sem jogadores, regiões distantes não usam IA completa e nenhum chunk é carregado à força.

## 2. Estrutura do código

Proponho um repositório próprio com dois projetos Gradle (ModDevGradle 2.x):

```
living-world-engine/
├── lwe-sim/          Java 21 puro, SEM Minecraft. O "cérebro" do mundo.
│   ├── civ/          Espécies, facções, civilizações, territórios, diplomacia
│   ├── persona/      Personalidade, necessidades, profissões, decisões
│   ├── memory/       Memória episódica, opiniões, boatos, reputação em camadas
│   ├── economy/      Recursos, produção, consumo, estoques, preços, rotas
│   ├── settlement/   Planos de construção, evolução, população, moradia
│   ├── military/     Exércitos, patrulhas, cercos, resolução abstrata de batalhas
│   ├── aerial/       Frotas e aeronaves no nível abstrato
│   ├── event/        Barramento de eventos de domínio (sem dependências circulares)
│   └── time/         Relógio da simulação e agendador com orçamento
└── lwe-neoforge/     O mod. Depende de lwe-sim.
    ├── core/         Inicialização, configuração, comandos, diagnóstico
    ├── world/        Persistência (SavedData), carregamento de chunks, regiões
    ├── embodiment/   Materializar e desmaterializar Personas, caravanas, exércitos
    ├── entity/       Entidades próprias (Goblin, Ogro, Guarda, Mago…) e IA (SmartBrainLib)
    ├── build/        Colocação física de construções com orçamento por tick
    ├── net/          Pacotes mínimos para o cliente (nomes, diálogo, UI)
    ├── client/       Somente apresentação: renderers, telas, partículas
    └── compat/       Integrações OPCIONAIS, cada uma isolada:
        ├── sable/            Aeronaves físicas (Sable + Aeronautics)
        ├── irons/            Magos usando Iron's Spells
        ├── kingsandmonsters/ (se aprovado) Ogros do K&M
        ├── cbc/              (se aprovado) Create Big Cannons
        └── manaeconomy/      aetherfall-mana-economy
```

**Por que um núcleo sem Minecraft:**
- Toda a lógica de civilização, memória, economia e diplomacia roda em testes unitários comuns. É possível simular 1.000 dias de um mundo com 50 civilizações em segundos, sem subir o jogo.
- A simulação é **determinística por semente**: o mesmo bug se reproduz sempre.
- O mod fica protegido de mudanças de API do NeoForge.

**Isolamento das integrações opcionais:**
- As classes de `compat/x` só são carregadas se `ModList.get().isLoaded("x")`.
- Nenhuma classe fora de `compat/x` importa a API de `x`.
- O núcleo expõe interfaces (`SpellCaster`, `AirshipBackend`, `CannonBackend`) e cada compat fornece uma implementação. Sem o mod opcional, entra uma implementação de reserva ou o recurso simplesmente fica desligado.

**Sem dependências circulares:** os módulos de `lwe-sim` conversam por **eventos de domínio** (`PersonaKilled`, `CaravanAttacked`, `TreatyBroken`…) publicados num barramento interno, e por interfaces de leitura. Um teste de arquitetura (ArchUnit) vai falhar o build se aparecer um ciclo.

## 3. Espécie × Facção × Civilização (regra 3)

São três registros independentes, todos **data-driven** (JSON em datapack, editáveis sem recompilar):

- **Espécie** (`goblin`, `ogre`, `human`, `villager`, `illager`, …): biologia e tendências. Define tamanho, força, expectativa de vida, profissões possíveis, **inclinações** de personalidade (médias, não regras), se é consciente e qual o corpo (tipo de entidade).
- **Facção**: organização social com membros de **qualquer** espécie. Tem hierarquia, leis, valores, inimigos e aliados.
- **Civilização**: conjunto de facções, assentamentos e territórios sob uma política comum, com economia e diplomacia. Uma civilização pode ter várias facções internas, inclusive rivais.

**Criaturas instintivas** (zumbis, esqueletos, creepers, aranhas…) **não** entram nesses registros. Elas são uma "pressão ambiental" lida pelo módulo militar como ameaça a todos, por exemplo para medir a segurança de um assentamento ou de uma rota. Nenhuma lógica de diplomacia roda para elas.

## 4. Memória e relacionamentos (regra 4, o sistema mais importante)

### 4.1 Dentro de cada Persona

- **Personalidade** (fixa, sorteada a partir das inclinações da espécie): coragem, curiosidade, lealdade, agressividade, sociabilidade, rancor (quão devagar esquece o negativo) e empatia.
- **Memória episódica:** lista limitada (por exemplo, 32 entradas) de **eventos marcantes**. Cada evento tem tipo (salvou minha vida, atacou minha comunidade, roubou, traiu acordo, negociou honestamente…), sujeito (jogador, Persona ou facção), quando aconteceu, onde, **intensidade** e se ela **testemunhou** ou **ouviu falar**.
  - Ao encher, a memória menos saliente é descartada. A saliência combina intensidade, idade e reforço.
  - Memórias muito intensas (salvar a vida, matar um parente) ficam "gravadas" e decaem muito devagar.
- **Opinião sobre cada sujeito conhecido:** um vetor multidimensional, não uma barra de amizade única. Contém **confiança, medo, gratidão, ressentimento, respeito e familiaridade**.
  - A opinião é **recalculada a partir das memórias** com decaimento.
  - Ações positivas não apagam as negativas: as duas coexistem.
  - Exemplo: gratidão alta e ressentimento alto ao mesmo tempo resultam em um NPC que **ajuda, mas não confia**.
- **Decisão:** a postura diante de alguém (ajudar, negociar, ignorar, fugir, avisar os outros, atacar) vem de uma **função de utilidade**: opinião × personalidade × contexto (ordens da facção, estar em guerra, estar ferido, ter testemunhas).
  - É assim que você pode ser **inimigo de uma civilização e aliado de um indivíduo dela**. O Goblin que você salvou pode se recusar a atacar você, mesmo sob ordem, se a lealdade dele à facção for baixa.

### 4.2 Perdão e ressentimento (4.4)

- O ressentimento decai com o tempo numa taxa ditada pelo traço *rancor*.
- Ações positivas **posteriores** criam memórias novas, mas não removem as antigas.
- "Perdoar" é um evento explícito, que pode acontecer depois de reparação (pagamento, ajuda em crise), de tempo suficiente ou por personalidade empática. Ele reduz o peso das memórias negativas, sem apagá-las.

### 4.3 Propagação limitada (regra 5: nada é instantâneo)

A informação viaja como **boato** (`Rumor`). Um boato tem:
- o evento original;
- a origem;
- o número de saltos;
- a **fidelidade**, que cai a cada salto (o boato distorce e perde força);
- quem já o conhece.

Ele se espalha **apenas por canais físicos**:
- **Conversa local:** Personas do mesmo assentamento trocam boatos numa taxa limitada por dia (por exemplo, cada Persona conta no máximo N boatos por dia).
- **Comerciantes e caravanas:** carregam boatos de um assentamento para o próximo **no tempo real da viagem**.
- **Mensageiros:** levam informação oficial entre assentamentos da mesma facção. Podem ser interceptados.
- **Testemunhas sobreviventes:** se ninguém sobreviveu para contar, ninguém sabe.

### 4.4 As cinco camadas (4.3)

1. **Individual:** a opinião de uma Persona.
2. **Grupo:** a média ponderada da opinião dos membros de um grupo próximo (família, esquadra, tripulação).
3. **Comunidade:** o agregado de um assentamento, ponderado por influência (líderes pesam mais).
4. **Facção:** o agregado dos assentamentos mais a política oficial (decretos: "o jogador X é procurado").
5. **Civilização:** a relação diplomática entre civilizações e a postura oficial perante jogadores.

As camadas 2 a 5 são **calculadas sob demanda e guardadas em cache**, invalidadas por eventos. Não são recalculadas a cada tick.

## 5. Economia e logística (regra 6)

### 5.0 Inventários reais: cada indivíduo e cada sociedade

- **Inventário individual:** cada Persona tem um inventário de itens reais do Minecraft (como um jogador, com tamanho limitado por espécie e profissão: um Ogro carrega mais que um Goblin). O que o NPC coleta, compra, saqueia ou recebe fica nele. Se ele morrer, o inventário cai no chão ou fica no corpo.
- **Estoque da sociedade:** os armazéns, depósitos e baús do assentamento são **blocos físicos** com itens reais. O estoque da civilização é a soma desses depósitos, com um "livro-caixa" em memória para consultas rápidas.
- **Fluxo físico (perto de jogadores):** o lenhador corta árvores de verdade, o minerador minera numa área de extração designada, o fazendeiro colhe, e todos levam os itens até o depósito. O construtor **retira os itens do depósito** e coloca os blocos um por um.
- **Fluxo abstrato (longe de jogadores):** a coleta vira taxas de rendimento por zona de extração, com **esgotamento** registrado: uma floresta derrubada não rende para sempre. Os itens entram direto no livro-caixa do depósito, e quando a região carrega, os baús são reconciliados com o livro-caixa.
- **Construção exige materiais:** a lista de materiais de cada construção sai **do próprio template**. O renderizador da Fase 1 já extrai a contagem de blocos de cada `.nbt`, por exemplo 1.381 blocos com 412 tábuas de abeto. Os blocos são convertidos em itens e, quando necessário, em matérias-primas por receitas (escada de abeto ← tábuas ← tronco), feitas por artesãos no assentamento.

### 5.1 Recursos, produção e comércio

- **Recursos abstratos** (data-driven): `madeira`, `pedra`, `comida`, `ferro`, `ouro`, `essência_arcana`, `materiais_aeronáuticos`, … Cada um é mapeado para tags de itens reais do Minecraft, incluindo itens de outros mods via tags.
- **Estoque do assentamento:** contadores abstratos sempre atualizados. Quando o assentamento está carregado, os baús e armazéns físicos são a "vitrine" do estoque, e há **reconciliação** entre os dois: se o jogador roubar um baú, o estoque cai e isso vira memória de roubo, se houver testemunha.
- **Produção e consumo:** cada prédio com trabalhadores tem receitas por dia de jogo (uma serraria mais um lenhador produz X de madeira e consome Y de comida). O cálculo é feito **uma vez por intervalo** (por exemplo, a cada meio dia de jogo), não por tick.
- **Necessidades e escassez:** as faltas geram **demandas**. Elas aumentam preços internos, motivam comércio, expansão, conquista ou migração, e baixam moral e felicidade.
- **Rotas e caravanas:** uma rota é um grafo entre assentamentos. Uma caravana é um objeto com carga, escolta, velocidade e posição ao longo da rota.
  - Longe dos jogadores, ela "anda" pela rota matematicamente.
  - Perto de um jogador, ela é materializada no ponto exato do trajeto.
  - Ataques, perdas e pedidos de socorro geram eventos e boatos.
  - A **reação** da civilização depende da informação chegar (sobreviventes ou mensageiro), de recursos para enviar tropas e da distância: a tropa leva tempo para chegar.

## 6. Construção e assentamentos (regras 6 e 7)

- **Tipos de construção** (data-driven): função (moradia, armazém, oficina, quartel, torre, doca, hangar, templo…), capacidade, trabalhadores, receitas, requisitos e **variantes visuais** por cultura. Cada variante é uma **estrutura pronta em blocos** (`.nbt` ou schematic) escolhida no catálogo aprovado (doc 06). O custo em materiais é calculado automaticamente a partir dos blocos da estrutura.
- **Construção com recursos reais:** o assentamento só começa uma obra quando tem (ou planeja coletar) os materiais. Os construtores levam os materiais no inventário, e a obra avança camada por camada. Se faltar material, a obra pausa e vira demanda (coletar, comprar ou saquear).
- **Planejador de assentamento:**
  - Escolhe a próxima construção pela necessidade (falta moradia → casa; ataques frequentes → muralha ou torre).
  - Encontra um lote válido (terreno, distância, caminhos) e reserva a área.
  - Planeja o crescimento seguindo **ruas e praças**, para que a cidade pareça natural e não uma coleção de prédios jogados.
- **Construção física com orçamento:**
  - Com o assentamento carregado, os construtores colocam N blocos por segundo (configurável), visíveis ao jogador.
  - Longe dos jogadores, a construção vira **progresso abstrato**. As mudanças de blocos ficam numa **fila por chunk** e são aplicadas quando o chunk carregar naturalmente, com orçamento por tick.
  - Isso evita carregar chunks à força (regra 16).
- **Evolução:** Acampamento → Aldeia → Vila → Cidade → Capital, com limiares de população, segurança, comida, infraestrutura e economia. Também pode regredir por destruição, fome ou êxodo.
- **Destruição e reconstrução:** um prédio danificado perde a função até ser reparado, e o reparo consome recursos.
- **Estilo Terraria (assentamento do jogador):**
  - O jogador constrói casas válidas: área fechada, cama, luz, porta, espaço mínimo e segurança.
  - O sistema detecta as casas por **varredura sob demanda**, nunca contínua (por exemplo, ao colocar uma cama ou a cada X minutos, limitado).
  - De tempos em tempos, uma Persona migrante de uma civilização próxima com boa opinião sobre a região "se muda" para lá.

## 7. Diplomacia e guerra (regras 8 e 9)

- Os estados possíveis são: aliado, neutro, hostil, guerra, trégua, negociação e conflito comercial. Mudar de estado exige um **evento** (ataque, tratado, traição…) e respeita **cooldowns**.
- **Planejador estratégico por civilização**, rodando com baixa frequência (uma vez por dia de jogo):
  - Avalia a força militar própria e a inimiga **estimada** (pode estar errada se faltar informação), a economia, a logística, a distância e os objetivos (territórios, recursos, vingança).
  - Decide uma ação. Só declara guerra se a expectativa de ganho superar o custo.
- **Batalhas:**
  - **Longe de jogadores:** resolução abstrata em rodadas, por um modelo de atrito (estilo Lanchester) com bônus de terreno, muralhas, magia e moral. O resultado gera baixas, prisioneiros, destruição e boatos.
  - **Perto de jogadores:** materialização parcial. São criadas **N entidades representativas** (limitadas por configuração), e o restante do efetivo entra como reforço conforme as baixas acontecem.
  - **Destroços:** a batalha deixa marcas persistentes (prédios danificados, corpos ou túmulos, equipamento, carroças quebradas) que o jogador pode encontrar depois.

## 8. IA e rotinas (regra 10)

- Usaremos o **SmartBrainLib** (já no pack, se aprovado em D8): comportamentos em Brain, sensores com frequência configurável e prioridades por atividade.
- **Agenda por profissão e hora do dia:** trabalhar, comer, socializar (é aqui que os boatos se espalham), dormir, patrulhar, treinar e estudar.
- **Reações:** perigo, fogo, invasão, fome e destruição interrompem a agenda por prioridade.
- **Pathfinding com orçamento:** há uma fila global de pedidos de caminho, com no máximo K cálculos por tick. Os caminhos são guardados para rotas recorrentes (casa → trabalho).

## 9. Persistência e compatibilidade com saves (regra 22)

- Cada dimensão guarda seus dados em `world/data/livingworld/`, em **arquivos fragmentados** por região, para não salvar tudo de uma vez.
- A serialização usa **Codecs** do Minecraft com **campo de versão de esquema** e **migrações** explícitas, testadas com saves de versões anteriores.
- Gravação assíncrona com cópia de segurança do arquivo anterior.
- Se o mod for removido, o mundo continua abrindo: os blocos são vanilla ou de mods do pack, e as entidades próprias simplesmente deixam de carregar (o NeoForge descarta tipos desconhecidos com aviso).
- **Nunca testaremos no mundo principal.** Os testes usam um mundo separado (ver o doc 04).

## 10. Separação servidor e cliente (regra 14)

- A simulação inteira roda no servidor.
- O cliente recebe apenas: nome e título do NPC, estado visual (profissão, ferido), falas e diálogo quando o jogador interage, a tela de comércio e, mais tarde, o mapa político, se desejado.
- Nada de economia, memória ou diplomacia é enviado em massa.
