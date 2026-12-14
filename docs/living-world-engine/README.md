# Living World Engine — Relatório da Fase 1 (Pesquisa e Planejamento)

> **Para continuar o projeto, leia primeiro [ESTADO-E-OBJETIVOS.md](ESTADO-E-OBJETIVOS.md)** (estado atual, objetivos, o que falta e como testar). Este README é o relatório original da Fase 1.

Status: **Fase 1 concluída, aguardando suas decisões.** Nenhuma linha de código do mod foi escrita e nenhum asset externo foi integrado.

## Resumo em 10 pontos

1. **O ambiente real foi verificado nos próprios jars do pack**, não por suposição: baixei Sable, Create Aeronautics, Iron's Spells, Goblin Traders, Kings and Monsters, Distant Horizons e outros pelas fontes do `manifest.json`, conferindo o SHA-1 de cada um, e li as classes e licenças.
2. **Divergência de versão:** a especificação diz NeoForge **21.1.259**, mas o servidor está fixado em **21.1.268** (`launcher-go/mcprofile.go`). Proposta: compilar contra a 21.1.268 e aceitar `[21.1.259,)`.
3. **Millénaire e MineColonies não estão no pack.** O Millénaire para 1.21.1 só existe em portes alfa/beta, e o MineColonies tem versão ativa para 1.21.1 com licença GPL-3.0. Recomendo usar os dois **só como referência de design**. Os detalhes estão em [01-ambiente-e-mods.md](01-ambiente-e-mods.md).
4. **As aeronaves físicas são viáveis.** O Sable 2.0.6 tem uma API pública para montar naves a partir de blocos, aplicar forças e torque, criar restrições físicas, **dividir a nave em pedaços quando ela é quebrada** e tratar explosões. O mod da casa `aethergolems` já usa essa API em produção.
5. **Limitação crítica do Sable:** quando o chunk descarrega, a nave é **congelada e salva**. Portanto, frotas distantes precisam ser simuladas de forma abstrata pelo nosso mod, e a nave física só é materializada perto de jogadores. Isso combina exatamente com os níveis de simulação pedidos.
6. **Não existe canhão de verdade no pack.** O Aeronautics só traz o *Mounted Potato Cannon*. Para guerra aérea é preciso decidir entre o Create Big Cannons (compatível com Sable a partir da 5.11.4, mas fora do pack) e um canhão próprio.
7. **Os Ogros já existem no pack** pelo *Kings and Monsters* (Grunt, Brute, Archer, Mage, Merchant, King…). Ele é All Rights Reserved e tem IA própria de postos avançados e patrulhas, o que pode conflitar com as nossas civilizações. Isso é uma decisão sua.
8. **Arquitetura proposta:** um **núcleo de simulação em Java puro**, testável sem o Minecraft, e uma camada NeoForge por cima. Cada NPC é um **registro persistente** ("Persona") que só ganha corpo (entidade) quando há jogadores perto. Os detalhes estão em [02-arquitetura.md](02-arquitetura.md).
9. **Testes 100% online neste ambiente**, porque você não precisa emprestar o computador: testes unitários, GameTests do NeoForge, um servidor dedicado com o pack real, carga com jogadores simulados e um cliente headless. Veja [04-testes-online.md](04-testes-online.md).
10. **Estruturas e naves:** as construções serão **estruturas prontas em blocos**, construídas pelos NPCs com recursos coletados de verdade.
    - Renderizei **40 prévias** de fontes com licença que permite reuso e que **já estão no seu pack** (Create Structures Arise, que é MIT, e Moog's Voyager Structures, que é LGPL/MIT), mais as peças vanilla de vilas e do posto Pillager. Cada prévia traz o tamanho e a lista de materiais.
    - Para naves do Create Aeronautics, o melhor candidato é o **Creat Aeronautics Structures (MIT)**. Preciso da sua autorização para baixá-lo e analisá-lo.
    - Veja [06-assets-pesquisa.md](06-assets-pesquisa.md) e a página do catálogo.

## Documentos

| Arquivo | Conteúdo |
|---|---|
| [01-ambiente-e-mods.md](01-ambiente-e-mods.md) | Versões verificadas, mods relevantes, APIs reais, licenças, Millénaire e MineColonies |
| [02-arquitetura.md](02-arquitetura.md) | Módulos, modelo de dados, memória, economia, diplomacia, persistência |
| [03-desempenho-multiplayer.md](03-desempenho-multiplayer.md) | Níveis de simulação, orçamento por tick, limites, diagnóstico |
| [04-testes-online.md](04-testes-online.md) | Como testar tudo neste ambiente na nuvem, cenários e métricas |
| [05-aeronaves-sable.md](05-aeronaves-sable.md) | Aeronaves físicas: o que o Sable/Aeronautics permite, tripulação, queda, destroços |
| [06-assets-pesquisa.md](06-assets-pesquisa.md) | Catálogo de assets para aprovação, licenças, plano de integração |
| [07-aeronautics-horizons.md](07-aeronautics-horizons.md) | Proposta do mod separado que renderiza naves de longe |
| [08-riscos-e-cronograma.md](08-riscos-e-cronograma.md) | Maiores dificuldades, riscos e entregas pequenas e testáveis |
| [09-fase2-resultados.md](09-fase2-resultados.md) | Fase 2: núcleo da simulação, testes, números do servidor e limitações |
| [10-economia-alimentar.md](10-economia-alimentar.md) | Comida, plantações, criação, cozinha, coleta, Dynamic Trees e alcance da madeira |
| [11-construcoes.md](11-construcoes.md) | Construções: catálogo, obra na simulação e blocos aparecendo no mundo |
| [12-corte-de-arvores.md](12-corte-de-arvores.md) | Corte de árvores no mundo com replantio obrigatório |
| [13-naves.md](13-naves.md) | Naves do Create Aeronautics com tripulação NPC |
| [14-guerra.md](14-guerra.md) | Guerra em terra entre assentamentos |
| [15-mineracao-e-vila.md](15-mineracao-e-vila.md) | Mineração em grupo e evolução da vila |
| [16-servidor-de-teste.md](16-servidor-de-teste.md) | Como testar num servidor separado com jogadores |
| [14-pendencias-e-planos.md](14-pendencias-e-planos.md) | Naves: estado atual, pendências e planos futuros |
| [aprovacoes.md](aprovacoes.md) | Registro de tudo o que você já aprovou ou descartou |

## Decisões

Em 2026-12-12 você aprovou adotar as minhas recomendações para D1, D2, D4, D6, D7, D8, D9, D10, D11 e D14 ("Sim"), deixou D5 e D12 comigo e aprovou as estruturas e naves (D13, ver [aprovacoes.md](aprovacoes.md)). D3 foi decidida em 2026-12-12, depois da comparação no jogo: Ogros próprios.

| # | Decisão | Minha recomendação |
|---|---|---|
| D1 | Versão do NeoForge: 21.1.259 (especificação) ou 21.1.268 (servidor atual) | Compilar contra a **21.1.268** e declarar `[21.1.259,)` |
| D2 | Millénaire e MineColonies | **Não instalar.** Usar só como referência de design. Código GPL do MineColonies **não** pode ser copiado sem tornar o nosso mod GPL |
| D3 | Ogros: usar as entidades do *Kings and Monsters*, criar as nossas ou combinar as duas | **Entidades próprias** para a civilização Goblin/Ogro. Os Ogros do K&M continuam como uma facção selvagem separada. Uma compatibilidade de "adoção" pode vir depois | **Aprovado:** Ogros próprios, depois da comparação no jogo (ver aprovacoes.md)
| D4 | Goblins: entidade própria ou o Goblin Trader | **Entidade própria.** O Goblin Trader segue como está (MIT, só referência) |
| D5 | Canhões das aeronaves: Create Big Cannons (adicionar ao pack) ou canhão próprio | **Canhão próprio simples** primeiro, com compatibilidade opcional com o CBC depois | — **Decidido (2026-12-12): você deixou a escolha comigo; fica a recomendação**
| D6 | Villagers magos | **Módulo opcional para o Iron's** (o mago herda `AbstractSpellCastingMob`), com magia básica própria quando o Iron's não estiver presente |
| D7 | Guardas: adicionar o mod *Guard Villagers* ou implementar | **Implementar** no nosso mod, sem nova dependência |
| D8 | Biblioteca de IA: SmartBrainLib (já está no pack, MPL-2.0) ou os Goals vanilla | **SmartBrainLib.** Os sensores têm frequência configurável, o que é melhor para desempenho |
| D9 | Regra anti-roubo de naves inimigas | Ver as opções em [05-aeronaves-sable.md](05-aeronaves-sable.md#5-destroços-e-anti-roubo) |
| D10 | Vilas já geradas pelo CTOV, Sky Villages etc.: adotá-las como assentamentos da civilização Villager? | **Sim, adotar.** Detectamos os POIs e camas no jogo, sem copiar estruturas (o CTOV é CC BY-NC-ND) |
| D11 | Aeronautics Horizons como mod separado | **Aprovar**, depois da Fase 2 |
| D12 | Onde o código vai morar | **Decidido (2026-12-12), escolha minha a seu pedido: pasta `mods/living-world-engine/` dentro deste repositório.** O acesso ao GitHub já funciona aqui (um repositório novo precisaria instalar o app de novo), a documentação já está aqui e o CI do launcher só roda com mudanças em `launcher-go/`. Se um dia quiser separar, dá para extrair a pasta com todo o histórico |
| D13 | Quais estruturas do catálogo você aprova, e se autoriza baixar o Creat Aeronautics Structures (MIT) para analisar as naves | Use a página do catálogo para marcar e copiar sua escolha |
| D14 | Licença do nosso mod | Igual aos mods da casa: "All rights reserved (Aetherfall)" |

## Transparência: um incidente durante a pesquisa

Para listar os modelos dos packs no GitHub, usei um comando (`git ls-tree -l`) que, para mostrar tamanhos, **baixou automaticamente cerca de 9 MB de arquivos do KayKit** para a pasta temporária. Interrompi o comando assim que percebi e **apaguei tudo**: nada foi aberto, convertido ou usado. Refiz a listagem só com os nomes dos arquivos (zero bytes de modelo) e confirmei isso pela contagem de objetos do git.

**Tudo o que falta fazer:** [19-o-que-falta](19-o-que-falta.md).
