# 17 — Guardas, Campeão Villager, armaduras e Better Combat

Atualizado em 2026-12-13. Branch: `claude/lwe-guardas-bombados`.

## O que mudou nos guardas

| Antes | Agora |
|---|---|
| Espada invisível de verdade e "armadura" só em número (o jogador não via nada) | Equipamento de verdade, que aparece no modelo e protege pelas regras do Minecraft |
| Ronda: passeio aleatório pela vila | Ronda em anel em volta da vila, cada guarda num ponto, espaçados por igual (2 guardas = sempre um de cada lado) |
| Só defendia quem estava perto dele (16 blocos) | **Socorro:** morador atacado chama os 2 guardas livres mais perto, até 32 blocos; os outros continuam a ronda |
| Lutava até morrer | **Recuo:** com menos de 25% da vida, larga a luta e volta para o centro da vila (ou se afasta de quem o feriu); volta a lutar com 60% |
| Sem defesa | **Escudo:** entre um golpe e outro levanta o escudo (bloqueio do próprio Minecraft: golpe de frente não machuca) |

**Equipamento que evolui** (pedido do dono, 2026-12-13: "eles podem evoluir também, conforme a vila se desenvolve. E cada villager vai se desenvolvendo individualmente também"):

- **Patente de cada um**, pela experiência de luta (inimigos derrotados, guardada na Persona e no save):

  | Patente | Experiência | Material que pede |
  |---|---|---|
  | Recruta | 0 | malha |
  | Soldado | 3 | ferro |
  | Veterano | 10 | diamante |
  | Elite | 25 | netherite |

  O Campeão começa uma patente acima.
- **Teto da vila**, pelo nível: Acampamento couro, Aldeia malha, Vila ferro, Cidade diamante, Capital netherite.
- **O que cada um veste é o menor dos dois.** Um recruta numa Cidade usa malha; um veterano numa Aldeia espera a vila crescer.
- **Quantas peças:** couro e malha, capacete e peito; ferro ganha botas; diamante e netherite, o conjunto inteiro. Espada (ou machado) do mesmo material (pedra no couro).
- **Quando muda:** o corpo confere a cada 2 segundos e troca só as peças que mudaram.
- **Ouro:** não entra na escada, porque no Minecraft protege menos que o ferro. Se o Campeão vestir ouro, a cor dele aparece certa.
- **Ainda não:** as peças não saem do estoque da vila (a vila não precisa ter o ferro guardado). Isso é da economia.

| Corpo | Mão | Outra mão | Armadura |
|---|---|---|---|
| Guarda Villager | espada | escudo | modelo próprio com a armadura desenhada (chapéu de ferro, coifa, cota de malha, ombreiras), na cor do material |
| Soldado Pillager | espada | — | pelo material |
| Guerreiro Goblin | espada | — | pelo material |
| Ogro guerreiro | machado | — | nenhuma visível (protegido "por dentro", como antes) |
| Campeão Villager | machado | — | conjunto inteiro, desenhado pelo próprio modelo na cor do material |

**Guarda e Campeão vestem as texturas do jogo** (pedido do dono, 2026-12-13: armadura "com cara de Minecraft", no estilo do pacote Whimscape que ele usa, e "não altera o rosto dos villagers [...] a única coisa que você pode alterar é o braço e as roupas").

- **Forma:** `art/armored_villagers.py` gera o corpo do Villager com os braços separados (para segurar arma e escudo), o saiote de armadura e os enfeites (tabardo, cinto; no Campeão, capa vermelha, crista dourada e esmeralda). O Campeão tem ombros e braços mais largos; a cabeça é a mesma.
- **Textura montada no jogo** (`client/VillagerArmorAtlas.java`):
  - junta numa folha o Villager do jogo (rosto, nariz, braços, manto) e as camadas da armadura que o NPC veste (capacete, peitoral, calça e botas, cada uma do seu material), mais os nossos enfeites;
  - lê tudo do pacote de texturas ativo: com o Whimscape ligado, a armadura e o Villager ficam no estilo do Whimscape; sem ele, no do Minecraft;
  - nada do Whimscape (licença "todos os direitos reservados", conferida no Modrinth) nem do Minecraft é copiado para o mod;
  - trocar de pacote (F3+T) refaz a folha.
- **Materiais:** o rosto fica idêntico ao do Villager; a armadura muda de material como a do jogador. Couro tingido usa a cor do item; armadura de outro mod com textura no formato do Minecraft também aparece.
- **Escudo:** só segurando, fica do lado de fora, apontando para a frente, como o do jogador (posição escolhida pelo dono na foto de teste). Levantar o escudo na frente do corpo ao defender: em andamento.
- **Capacete no Whimscape:** o elmo de ferro dele cobre o rosto, como no jogador; o rosto por baixo continua o do Villager.
- **Limitações:**
  - Pacote em alta resolução é reduzido para 16 pixels por bloco na folha.
  - Modelos 3D próprios de armaduras de outros mods não aparecem nesses dois corpos, só a textura.
  - Só o guarda da espécie Villager usa esse corpo (campo `bodies` da profissão); o guarda Ogro continua com o corpo de Ogro.
  - Quem vira guarda (ou deixa de ser) troca de corpo sozinho, fora de luta.

![Guardas, texturas do Minecraft](img/guardas/guardas-minecraft.jpg)
![Guardas, Whimscape](img/guardas/guardas-whimscape.jpg)
![Escudo](img/guardas/escudo-tres-quartos.jpg)

**Vigia com luneta e besta ou arco** (pedido do dono: "um vigia pode ter uma besta e uma luneta, ou um arco e uma luneta"):
- Quem põe a luneta na mão do vigia é o posto de vigia (torre da vila e nave, feitos por outros chats). NPC com luneta na mão principal é vigia.
- Vigiando: a luneta fica no olho, como a do jogador, e a arma fica na outra mão. Cada vigia tem sempre a mesma arma, besta ou arco.
- Inimigo à vista a até 20 blocos: troca de mão, mira e atira, sem sair do posto. O arco atira mais rápido; a besta demora mais e a flecha vai mais reta.
- Três segundos sem inimigo: volta para a luneta.
- Funciona também no posto da nave.
- As flechas não saem do estoque e não podem ser recolhidas.
- Flecha ou golpe de alguém da mesma facção não machuca (fogo amigo desligado).

O equipamento nunca cai no chão quando o NPC morre, e some quando ele deixa de ser lutador.

A guarda da noite já existia: o guarda trabalha das 20h às 4h.

## Campeão Villager (o "Villager bombado")

Unidade nova da Fase 5, pedida pelo dono: "um villager mais bombado, mais forte, pra bater de frente com os pillagers".

- **Forma** em `art/armored_villagers.py` e **animações** em `art/champion.py`; a textura é montada no jogo (ver acima). Histórico: a primeira versão tinha modelo e textura totalmente próprios, gerados por `art/champion.py`. As imagens de referência do dono (2026-12-13) servem só de estilo; nenhum pixel foi copiado. É um cavaleiro Villager: nariz grande e olhos verdes, capacete com crista e a esmeralda da Liga na testa, capa vermelha, cota de malha sobre túnica vermelha, ombreiras, manoplas, joelheiras e botas. Sem braços cruzados (o dono disse que os braços cruzados das imagens foram um acidente).
- **Armadura:** a do jogo, do material vestido (ver "Guarda e Campeão vestem as texturas do jogo"); capa vermelha, tabardo vermelho, crista dourada e esmeralda são enfeites nossos.
- **Altura:** 2,3 blocos.
- **Força** (pedido do dono: "tem que ser forte e rápido o suficiente para enfrentar os ogros"): a mesma vida do Ogro (60, ou 72 com o bônus de quem luta), dano parecido (8 base, 12 com o bônus, mais o machado), mais rápido (0,31 contra 0,23 do Ogro) e tão difícil de empurrar quanto ele (0,6). O Ogro ainda empurra mais longe com o golpe.
- **Na guerra em números:** força 3, igual à do Ogro (força do Villager 0,8 × 3,75).
- **De onde vem:** a partir do nível Vila, 1 de cada 3 guardas é promovido a Campeão (os mais antigos primeiro). Continua contando como guarda.
- **Profissão:** `livingworld:champion` (`data/livingworld/livingworld/professions/champion.json`). Campo novo `body` diz que o corpo é `livingworld:villager_champion`.
- **Status:** aguardando aprovação visual do dono (fotos em `img/guardas/`).

## Villagers com o corpo do jogador (2026-12-13, pedido do dono)

O dono perguntou se dava para usar o modelo e as animações do jogador, só com a cabeça do Villager. Depois do teste, passou a valer para **Villager, guarda, Campeão e Pillager** (`client/VillagerPlayerRenderer.java`, `client/VillagerPlayerModel.java`). Goblin e Ogro continuam com os modelos GeckoLib.

O Pillager usa a cabeça, o nariz e a pele do Pillager do pacote ativo (os braços retos dele vão direto para os braços do jogador). Testado numa luta contra um zumbi: o Better Mob Combat aplicou os golpes do Better Combat nele também.

- **Corpo:** o modelo do próprio jogador (`ModelLayers.PLAYER`).
- **Pele:** a do Villager do pacote ativo, reorganizada no formato da pele do jogador. Os braços são o braço e a mão do Villager; a metade de cima do manto vai na jaqueta e a de baixo nas calças. A pele é montada na hora e nada é copiado.
- **Cabeça:** a do Villager de verdade, com o nariz, presa na cabeça do modelo e seguindo os movimentos dela. A cabeça do jogador fica escondida.
- **Poses do jogador:**
  - escudo segurado (de lado, apontando para a frente) e escudo levantado na frente do corpo ao defender;
  - arco puxado, besta, luneta no olho;
  - golpe de espada;
  - andar e correr.
- **Better Combat:** testado no cliente de teste com o Better Combat 2.4.0, o Player Animator 2.0.4 e o Better Mob Combat Reimagined 1.1.17 (os três estão no pack). O Better Mob Combat aplica no guarda a sequência de golpes do Better Combat por tipo de arma, como no jogador. Com a espada, o registro mostrou corte para a direita, corte para a esquerda e estocada, todos encontrados no cliente. Nenhum arquivo do Better Combat foi copiado. Sem esses mods, ficam o golpe e as poses do jogador.
- **FA+Player e Fresh Moves** (pacotes de modelo animado do pack, aplicados pelo EMF 3.3.12): o EMF troca o modelo do jogador quando o jogo o carrega, então os Villagers também recebem esses pacotes.
- **Poses próprias por cima do FA:** timão da nave (os braços giram com o volante), corda, manivela, pesca (mãos juntas na vara), comer e dormir sentado. Nessas poses, as animações do pacote pausam pela API pública do EMF (`EMFAnimationApi.registerPauseCondition`, por reflexão em `client/EmfCompat.java`); sem o EMF, nada disso roda.
- **Armadura:** a camada de armadura do jogo, com o formato de armadura do Villager zumbi (o capacete senta certo na cabeça do Villager). Vale qualquer armadura de mod, como no jogador. Com o Whimscape, as armaduras ficam no estilo dele.
- **Campeão:** o mesmo corpo, 15% maior, com capa vermelha própria (textura `villager_champion_cape.png`, arte original). A capa abre quando ele anda.
- **Fica no mod, mas sem uso:** o modelo GeckoLib anterior do guarda e do Campeão (`art/armored_villagers.py`, `VillagerArmorAtlas`).
- **Limitações e riscos:**
  - Cada pacote de animação foi feito para o jogador; alguma animação pode ficar estranha no Villager. Os testes de pose foram feitos com o FA+Player, o Fresh Moves e o Whimscape ligados.
  - A troca do modelo pelo EMF não foi conferida parte por parte; o que foi visto é que as poses próprias funcionam por cima dele.
  - Se outro mod trocar o modelo do jogador de um jeito diferente, o Villager pode mudar junto.

![Villager, guarda e Campeões](img/guardas/villagers-corpo-de-jogador.jpg)
![Luta com os golpes do Better Combat](img/guardas/luta-better-combat.jpg)
![Timão, pesca e manivela](img/guardas/poses-timao-pesca-manivela.jpg)
![Pillagers](img/guardas/pillagers-corpo-de-jogador.jpg)
![Luta do Pillager com os golpes do Better Combat](img/guardas/luta-pillager-better-combat.jpg)

## Goblin e Ogro no mesmo nível (2026-12-13, pedido do dono)

"Faz lá, der pra fazer com um nível de qualidade equivalente." O corpo deles é diferente demais do jogador para usar o modelo do jogador, então continuam GeckoLib, com duas novidades:

- **Armadura do jogo sob medida.** `art/goblin.py` e `art/ogre.py` ganharam peças de armadura com o formato do corpo de cada um: capacete, peitoral (no Ogro, também a placa da pança), ombreiras, braçadeiras, calça e botas. A textura delas são as camadas da armadura vestida, lidas do pacote ativo (Whimscape) e montadas no jogo logo abaixo da pintura aprovada (`VillagerArmorAtlas.creature`). A pintura aprovada não mudou: conferido pixel a pixel. O Ogro guerreiro agora veste armadura de verdade (antes ficava protegido "por dentro").
- **Golpes do Better Combat.** O Better Mob Combat (MIT, no pack) toca em cada mob a animação do golpe, numa pilha do Player Animator (MIT). `client/CombatAnimCompat.java` lê essa pilha pela API pública dos dois mods e copia cabeça, tronco, braços (com a dobra do cotovelo) e pernas para os ossos do Goblin e do Ogro. Só roda quando os dois mods estão instalados; sem eles, nenhuma classe deles é tocada. A compilação usa os jars do Modrinth só como referência (não vão no mod).
- **Testado:** um Ogro guerreiro contra um zumbi, com o golpe do Better Combat aplicado (registro e fotos).
- **Goblin:** a espécie Goblin não tem profissão de luta (os Goblins fogem do perigo); por isso a luta do Goblin não foi testada. Se um Goblin ganhar arma, o golpe funciona do mesmo jeito.
- **Limitações:**
  - A animação do Better Combat foi feita para o corpo do jogador. No Ogro, os braços longos e o tronco inclinado deixam o golpe um pouco diferente.
  - A nossa animação de ataque também toca junto; o golpe do Better Combat manda nas partes que ele mexe.

![Goblins por material](img/guardas/goblins-armadura.jpg)
![Ogros por material](img/guardas/ogros-armadura.jpg)
![Ogro de perto](img/guardas/ogro-perto.jpg)
![Luta do Ogro com os golpes do Better Combat](img/guardas/luta-ogro-better-combat.jpg)

## Pescador (pedido do dono, 2026-12-13)

"Quando ele for pescar, ele realmente pescar [...] joga a linha da vara e pesca no lago e fica pescando. Que nem os players fazem."

- Profissão nova `livingworld:fisher` (trabalho `fish`), para Villager e Humano.
- **Com jogador perto:**
  1. O pescador procura a beira da água perto da vila. A procura é feita no máximo uma vez a cada 5 minutos por vila e só em chunks carregados; cada pescador fica com um dos lugares achados.
  2. Ele vai até lá, lança a linha e a boia cai na água e boia.
  3. Quando o peixe morde, a boia afunda, espirra e faz o som da pesca. Ele puxa a linha e lança de novo.
- **O que vem no anzol** sai da tabela de pesca do próprio Minecraft (peixes e, às vezes, lixo) e vai para o estoque da vila. Tesouro não vem: essa tabela só dá tesouro ao anzol do jogador.
- **Pose:** as duas mãos juntas na frente segurando a vara no meio, como um Villager.
- **Boia e linha:** a boia é nossa (`npc_bobber`), porque o anzol do Minecraft só funciona com jogador. Ela usa a textura do anzol do jogo, referenciada e não copiada; a linha faz a mesma barriga da linha do jogador.
- **Falta (economia, outro chat):**
  - longe dos jogadores, a pesca ainda não produz nada;
  - a vila ainda não escolhe sozinha quem vira pescador.

## Armaduras nos modelos GeckoLib

Uma camada nova (`client/NpcArmorLayer.java`) usa a camada de armadura do próprio GeckoLib 4.9.3 (`ItemArmorGeoLayer`). Ela:

- desenha armaduras comuns com a textura do item;
- pergunta ao NeoForge se o item tem modelo próprio, então armaduras de outros mods com modelo 3D também aparecem (inclusive as feitas com GeckoLib, como Fantasy Armor e Knight Quest, que estão no pack);
- estica cada peça até o tamanho da parte do corpo de cada modelo (capacete do tamanho da cabeça do Ogro).

Vale para Goblin e Pillager. O Campeão e o guarda Villager têm a armadura desenhada no próprio modelo. No Ogro a armadura comum ficava espalhada (o corpo é diferente demais do humano): ele precisa de armadura própria, como a do Campeão, e até lá fica protegido "por dentro", sem aparecer.

**Limitações:**
- A perna dos nossos modelos é uma peça só: calça e bota ficam na mesma peça (bota desenhada por cima).
- No Villager e no Pillager, o quadril não tem peça própria (o manto cobre): a parte de cima da calça não aparece.
- Partes de armaduras de outros mods que não ficam presas a uma das seis partes do corpo do jogador (capa, asas, cauda) podem não aparecer ou ficar esticadas. Só dá para conferir olhando, armadura por armadura.

## Better Combat

Decidido pelo dono em 2026-12-13 com o teste do corpo de jogador (ver "Villagers com o corpo do jogador"): os Villagers usam os golpes do Better Combat pelo Better Mob Combat, que já está no pack. Análise feita antes da decisão:

- Better Combat 2.4.0+1.21.1: "todos os direitos reservados". Usado só como mod instalado.
- Player Animator 2.0.4 (MIT) e Better Mob Combat Reimagined 1.1.17 (MIT): também no pack.
- O Better Mob Combat assume o golpe de qualquer mob com arma conhecida pelo Better Combat (lado do servidor) e anima modelos comuns do Minecraft no cliente (não os GeckoLib). Villager, guarda, Campeão e Pillager, com o corpo de jogador, recebem a animação direto. Goblin e Ogro, que são GeckoLib, recebem a animação pela cópia para os ossos (ver "Goblin e Ogro no mesmo nível"). Isso foi deduzido do código e do registro; falta ver no jogo com o pack completo.

## Testes

- **Simulação (`./gradlew :lwe-sim:test`):** 133 testes, todos passando. Novos: ronda em anel (guardas nunca no mesmo ponto, dois guardas sempre em lados opostos, o anel inteiro é percorrido), socorro (só os 2 mais perto e livres, dentro do alcance), recuo com folga, leitura dos campos novos da profissão, promoção a Campeão a partir de Vila e força 2,5× na guerra.
- **Dentro do jogo (`./gradlew :lwe-neoforge:runGameTestServer`):** 33 testes, todos passando. Novos em `entity/GuardGameTests.java` e `gather/FishingGameTests.java`:
  - equipamento do guarda e do Campeão, e devolução ao deixar de ser guarda;
  - equipamento que sobe com a vila e com a experiência;
  - vigia fica com a luneta e ganha besta ou arco;
  - vigia atira no zumbi sem sair do lugar e volta para a luneta;
  - socorro chama os guardas mais perto;
  - escudo entre golpes;
  - recuo quando muito ferido;
  - pescador lança a boia no lago e o peixe entra no estoque.
- **Fotos:** cliente de teste (`runClient` com roteiro), em `img/guardas/`. Para o cliente de teste abrir direto no mundo, o `run-client/options.txt` precisa de `onboardAccessibility:false`; sem isso ele para na tela de boas-vindas.

![Campeão e Ogro](img/guardas/campeao-e-ogro.jpg)
![Pescador](img/guardas/pescador.jpg)

## Mudanças fora da minha área (mínimas)

- `lwe-sim/.../world/WarService.java`: a força de luta multiplica pelo `combat` da profissão (1 linha).
- `lwe-sim/.../world/VillageService.java`: `keepChampions` (promoção a Campeão) e a chamada dele no dia da vila.
- `lwe-sim/.../life/ProfessionDef.java`: campos opcionais `combat` (padrão 1) e `body`; arquivos antigos continuam valendo.
- `lwe-sim/.../life/WorkKind.java`: trabalho novo `FISH`.
- `lwe-sim/.../persona/Persona.java`: campo `veterancy` (experiência de luta), opcional no save (saves antigos começam do zero).

## Magos (2026-12-13)

Pedido do dono: magos em cada facção, que aprendem todas as magias do modpack conforme a biblioteca e o nível da vila
melhoram, e ficam mais fortes com o tempo.

**Aprendizado (lwe-sim, `sim/magic`)**
- Cada Persona tem um grimório: arcana (experiência em magia) e as magias aprendidas. Vai no save só para quem estudou.
- Grau pela arcana: Aprendiz (0), Iniciado (15), Mago (45), Mestre (100), Arquimago (200). O grau diz quantas magias
  o mago guarda (2 a 10), a raridade máxima e o nível com que lança.
- A vila ensina: sem biblioteca, só magias comuns. Com biblioteca: incomum na Vila, rara na Cidade, e uma raridade a mais
  por biblioteca extra (Capital com 2 bibliotecas: lendária).
- Estudo: 1 vez por dia. +1 de arcana (+3 com biblioteca) e uma magia nova se cabe no grau, primeiro das escolas
  preferidas da espécie (`schools` em `professions/mage.json` e `evoker.json`). A primeira é sempre de ataque. Cada magia
  lançada em luta dá +1 de arcana.
- A vila forma magos: um por biblioteca pronta, mais um por nível acima de Vila, no máximo 1 para cada 6 moradores.
  Mago não conta como guarda.
- Guerra em números: o mago vale 1,5 e mais 25% por grau.

**Luta (lwe-neoforge, `magic/`)**
- Com o Iron's Spells instalado: o mago lança as magias do Iron's e dos addons (111 no teste). O Iron's é "All Rights
  Reserved": só chamamos a API dele em tempo de jogo. Magia que dá erro num NPC é desligada até reiniciar (fica no log).
- Sem o Iron's: o mago joga poções como a bruxa (contra morto-vivo, a de cura, que fere eles).
- Fica a 6–14 blocos, cura/protege com vida baixa, invoca de vez em quando e ataca o resto do tempo.
- Aliados não se ferem (`isAlliedTo` da mesma facção, que o Iron's respeita).
- A bordo de uma nave: não invoca e só lança se a linha até o alvo não passa pela própria nave.
- Roupa: com o Iron's, corpo de jogador veste a roupa de mago andarilho (Aprendiz, Iniciado) ou a da escola dele (a partir
  de Mago). Cajado na mão. Goblin e Ogro só com o cajado.

**Testes**: `MagicTest` (5 testes no lwe-sim, 151 no total passam). GameTest `aMageFightsFromAfar` passa sem o Iron's
(38 de 38) e com o Iron's (`./gradlew :lwe-neoforge:runGameTestServerMagic`; o mago aprendeu e lançou eldritch blast).
Nessa rodada com o Iron's, os testes de outros que usam jogador de teste falham porque o Iron's manda a configuração para
o jogador de teste, que não tem conexão de verdade; isso é do ambiente de teste, não do jogo.

**Ainda falta**: roupa própria (capuz e manto) para Goblin e Ogro magos; animação de magia do jogador nos NPCs; magos
embarcados na tripulação das naves (sessão das naves); nenhuma foto no jogo ainda.

**Bugs da vila 18-1 e 18-2 (parte deste lado)**: sem tarefa, o morador anda devagar em volta do canto dele em vez de
ficar parado; destino em cima d'água é recusado; quem fica mais de 3 s na água sem motivo vai para o chão seco mais perto.

## Armas dos mods (2026-12-13)

Os NPCs que lutam usam as armas de corpo a corpo dos outros mods do pack (`entity/WeaponPool.java`):
- Goblin: arma pequena (adaga, sai, faca...). Ogro e Campeão: arma grande (claymore, martelão, alabarda, foice...).
  Os outros: média (espada, katana, rapieira...); veteranos (10+ de experiência) passam para as grandes.
- O material da arma acompanha a patente e a vila (recruta: madeira/pedra/cobre; ferro; diamante; netherite). Arma sem
  material no nome entra pelo dano.
- Ficam de fora: armas raras e épicas, as únicas do Simply Swords (com nome próprio e poderes), as rúnicas e as de
  arremesso. Um em cada três fica com a arma do Minecraft. Arma grande é de duas mãos: sem escudo.
- No Ogro a arma é desenhada 60% maior, do tamanho da mão dele.
- Teste com Iron's + Simply Swords + Medieval Armory: 60 armas escolhidas, cada uma no tamanho certo
  (`weaponsFromModsFitTheBody`). Sem mods de armas: as do Minecraft (39 GameTests passam).
