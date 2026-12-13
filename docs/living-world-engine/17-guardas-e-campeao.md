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

## Better Combat (pergunta ao dono, não implementado)

Verificado nos jars do pack (SHA-1 conferido pelo `launcher-go/manifest.json`):

| Mod | Versão | Licença | Situação |
|---|---|---|---|
| Better Combat | 2.4.0+1.21.1 (NeoForge) | **Todos os direitos reservados** (no jar e no Modrinth) | No pack |
| Player Animator (dependência do Better Combat) | 2.0.4+1.21.1 | MIT | No pack |
| Better Mob Combat: Reimagined | 1.1.17 | MIT | **Já está no pack** |

O que o Better Combat oferece de verdade (lido nas classes do jar, sem inventar):
- `net.bettercombat.logic.WeaponRegistry.getAttributes(ItemStack)` devolve os atributos da arma: `category` (espada, machado, lança...), `attack_range`, `two_handed`, `pose` e a lista de golpes do combo (`attacks`), cada um com forma do golpe, ângulo, tempo de preparo (`upswing`), multiplicador de dano e o **nome da animação** (ex.: `bettercombat:one_handed_slash_horizontal_right`).
- As animações (31 arquivos) estão no formato do Player Animator, feitas para o **corpo do jogador** (cabeça, tronco, dois braços, duas pernas, com dobra de cotovelo e joelho).
- O Player Animator (MIT) carrega essas animações e deixa ler a posição de cada parte do corpo em cada instante (`PlayerAnimationRegistry.getAnimation`, `IAnimation.get3DTransform`).

**Descoberta importante:** o pack já tem o **Better Mob Combat: Reimagined**, que dá o combate do Better Combat a todos os mobs. Lendo o código dele: no servidor, ele assume o golpe de qualquer mob que segure uma arma conhecida pelo Better Combat (a lista de exceções do pack está vazia), e isso inclui os nossos guardas com espada. No cliente, ele só anima modelos comuns do Minecraft, não os nossos modelos GeckoLib. Resultado provável no pack hoje: o dano do golpe dos nossos NPCs segue o tempo e o arco do Better Combat, mas o movimento que aparece é o nosso, podendo ficar fora de sincronia. Isso ainda **não foi visto no jogo**; foi deduzido lendo o código.

Opções apresentadas ao dono:

1. **Nossas animações, escolhidas pelo Better Combat:** ler do Better Combat o tipo da arma, o alcance e a sequência do combo, e tocar animações nossas equivalentes (corte para a direita, corte para a esquerda, estocada, golpe por cima, golpe com as duas mãos), feitas para cada corpo. Seguro; fica bom no Goblin e no Ogro; não é idêntico ao jogador.
2. **As mesmas animações do jogador:** usar o Player Animator para tocar nos nossos modelos a própria animação do Better Combat instalado (lida do mod instalado na hora, sem copiar arquivo, como fizemos com as estruturas). Mais fiel; risco de ficar estranho nos corpos diferentes do jogador (Ogro, Goblin) e de quebrar se o Better Combat mudar o formato numa atualização (aí voltam as nossas).
3. **As duas:** opção 2 nos corpos de gente (Villager, Pillager, Campeão) e opção 1 no Goblin e no Ogro.

Nos três casos, sem o Better Combat tudo continua com as nossas animações, e o dano dos golpes pode seguir o Better Mob Combat (já no pack) ou ficar só com a regra do nosso mod.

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
