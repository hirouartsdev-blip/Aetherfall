# 14 — Guerra em terra entre assentamentos (G1)

## Como funciona

> **Mudou em 2026-12-14 ([20](20-economia-caravanas-diplomacia.md)):** agora só há ataque com **guerra declarada**
> (com motivo registrado) ou saque por fome contra povo hostil. A guerra acaba sozinha em trégua e paz.

**Quem pode atacar quem.** Só assentamentos de civilizações hostis ou em guerra (diplomacia da simulação). O Império Illager trata desconhecidos como hostis; a Liga Villager e o Pacto Goblinoide são neutros. Por isso, hoje, os Pillagers atacam Villagers e Goblins, mas Villagers e Goblins não atacam ninguém por conta própria (eles se defendem).

**Decisão (uma vez por dia por assentamento).** O assentamento só manda uma tropa se:
- conhece o alvo: ele está a até 640 blocos (`scoutRange`);
- tem comida para pelo menos 2 dias em casa;
- tem lutadores livres além da guarnição: 34% dos lutadores sempre ficam em casa;
- tem pelo menos 3 lutadores para mandar;
- calcula vantagem de pelo menos 1,5 vez a defesa do alvo. A vantagem exigida sobe com a distância (até 2,25 vezes no limite do alcance).

Mais detalhes da decisão:
- **Estimativa com erro.** A conta da defesa inimiga erra para mais ou para menos (±20%), então às vezes eles atacam e perdem.
- **Militarismo.** Facções mais militaristas pensam em atacar mais dias: a Legião Pillager, quase todo dia; a Guilda Mercante, raramente.
- **Ganância.** Facções gananciosas preferem alvos com estoque cheio.

**Lutadores.** Quem tem profissão armada (guarda, soldado, guerreiro, batedor, evocador), ou espécie forte o bastante para lutar sem treino (Ogros). Na defesa, quem não é lutador também luta, mas vale só 35%.

**Força das espécies** (campo `combat` no JSON da espécie):

| Espécie | Força |
|---|---|
| Goblin | 0,7 |
| Villager | 0,8 |
| Humano | 1 |
| Illager | 1,2 |
| Ogro | 3 |

A força também é quanto dano a espécie aguenta: um Ogro segura três Goblins desarmados.

**Marcha.**
- Cada soldado leva até 2 comidas do estoque de casa.
- Longe dos jogadores, a tropa anda 120 blocos por hora de jogo e os NPCs vão junto, em números.
- Perto de um jogador, os NPCs ganham corpo e andam de verdade até o alvo. Andam em etapas de 24 blocos, para caber no alcance do caminho do Minecraft.
- Quem aparece no meio da marcha surge no chão daquele ponto.
- Nenhum chunk é carregado à força.

**Batalha.**
- **Com corpos** (algum jogador perto): as entidades se atacam de verdade, porque as facções estão em guerra. A simulação só acompanha e decide quando um lado desiste: quem perde mais de 55% da força com que começou foge.
- **Sem corpos:** resolvida em números, rodada a rodada. Cada lutador ataca um inimigo ao acaso; acerta metade das vezes e tira vida conforme a força dele e a resistência do alvo.
- **Mortes:** em números, quem morre na batalha morre de verdade (a Persona morre). Com corpos, quem morre é a entidade, e a Persona morre junto.
- **Jogador sai no meio:** se ele vai embora durante a luta, o resto é resolvido em números.

**Consequências.**
- **Memória:** quem estava na vila lembra do ataque da facção (ressentimento e medo) e de quem matou os seus. A notícia se espalha depois por conversas e mensageiros.
- **Diplomacia:** as duas civilizações passam para **guerra**.
- **Saque:** se os atacantes vencem, levam do estoque do alvo até 16 itens por sobrevivente, comida primeiro. Isso fica registrado no livro-caixa: `PLUNDERED` de um lado, `LOOT` do outro.
- **Volta:** a tropa volta para casa, guarda o saque e o assentamento descansa 3 dias antes de atacar de novo.

## Comandos (administrador)

| Comando | O que faz |
|---|---|
| `/lwe war list` | Tropas em campo, fase, membros, posição e saque |
| `/lwe war council` | O assentamento onde você está pensa em atacar agora |
| `/lwe war raid <nome do alvo>` | Manda os lutadores do assentamento onde você está atacar o alvo |

Os administradores recebem no chat os avisos de tropa saindo, guerra declarada, batalha e volta. Tudo também vai para o log do servidor.

## Configuração (`livingworld-server.toml`, seção `[war]`)

`enabled`, `scoutRange`, `minFighters`, `garrisonShare`, `attackRatio`, `retreatRatio`, `marchPerHour`, `raidCooldownDays`, `maxBands` (padrão: 6 tropas no mundo inteiro).

## Testes

- **Simulação (12 testes):**
  - mais força vence;
  - um Ogro segura 3 Goblins;
  - o conselho deixa guarnição em casa, declara guerra e dá ração;
  - o conselho não ataca quando perderia, nem fora do alcance, nem sem comida;
  - vizinhos neutros não se atacam;
  - um ataque completo marcha, luta, saqueia e volta, e o saque entra no estoque;
  - os sobreviventes lembram da Legião com ressentimento e medo;
  - uma tropa que encontra reforços inesperados recua sem saque;
  - com corpos, a simulação só acompanha a luta;
  - as tropas sobrevivem a salvar e carregar o mundo.
- **Dentro do jogo:** 3 soldados Pillager com corpo vão até uma vila, ferem o guarda Villager e vencem. A Legião e a Liga entram em guerra.
- **Ainda não testado:**
  - no servidor com o pack completo;
  - com cliente real vendo a batalha;
  - uma marcha longa com corpos (o teste usa uma área pequena).

## Limitações atuais

- As construções não são destruídas nem incendiadas; o ataque só mata, fere e saqueia.
- Não há cerco nem muralhas contando na defesa (entra com a evolução da vila).
- A notícia do ataque não chega à capital por mensageiro de propósito. Ela se espalha só pelas conversas e mensageiros que já existem.
- Não há trégua nem paz: a guerra declarada continua até um administrador mudar.
- Patrulhas, emboscadas a caravanas e reforços vêm depois.
