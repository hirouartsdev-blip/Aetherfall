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

**Equipamento de quem luta** (peças comuns do Minecraft, existem em qualquer pack):

| Corpo | Mão | Outra mão | Armadura |
|---|---|---|---|
| Guarda Villager | espada de ferro | escudo | capacete de ferro, cota de malha |
| Soldado Pillager | espada de ferro | — | cota de malha |
| Guerreiro Goblin | espada de ferro | — | capacete e peitoral de couro |
| Ogro guerreiro | machado de ferro | — | nenhuma visível (protegido "por dentro", como antes) |
| Campeão Villager | machado de ferro | — | capacete de ferro (peito nu, com talabarte) |

O equipamento nunca cai no chão quando o NPC morre, e some quando ele deixa de ser lutador.

A guarda da noite já existia: o guarda trabalha das 20h às 4h.

## Campeão Villager (o "Villager bombado")

Unidade nova da Fase 5, pedida pelo dono: "um villager mais bombado, mais forte, pra bater de frente com os pillagers".

- **Modelo, textura e animações próprios**, gerados por `mods/living-world-engine/art/champion.py` (arte original; nenhum pixel de outro mod ou do Minecraft). Nariz grande, sobrancelha única e olhos verdes de Villager; ombros largos, braços grossos, peito nu com talabarte, saiote marrom com barra verde, tabardo verde com a esmeralda da Liga, braçadeiras e botas de couro, ombreira de ferro no ombro esquerdo. Altura: 2,4 blocos (o Villager tem 1,95).
- **Força:** 52 de vida (Villager guarda: 32), 11 de dano com o machado, quase não é empurrado. Fica abaixo do Ogro.
- **Na guerra em números:** vale 2,5 guardas (campo `combat` da profissão).
- **De onde vem:** a partir do nível Vila, 1 de cada 3 guardas é promovido a Campeão (os mais antigos primeiro). Continua contando como guarda.
- **Profissão:** `livingworld:champion` (`data/livingworld/livingworld/professions/champion.json`). Campo novo `body` diz que o corpo é `livingworld:villager_champion`.
- **Status:** aguardando aprovação visual do dono (fotos em `img/`).

## Armaduras nos modelos GeckoLib

Uma camada nova (`client/NpcArmorLayer.java`) usa a camada de armadura do próprio GeckoLib 4.9.3 (`ItemArmorGeoLayer`). Ela:

- desenha armaduras comuns com a textura do item;
- pergunta ao NeoForge se o item tem modelo próprio, então armaduras de outros mods com modelo 3D também aparecem (inclusive as feitas com GeckoLib, como Fantasy Armor e Knight Quest, que estão no pack);
- estica cada peça até o tamanho da parte do corpo de cada modelo (capacete do tamanho da cabeça do Ogro).

Vale para Goblin, Ogro, Villager, Pillager e Campeão (os cinco usam os mesmos nomes de ossos).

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
- **Dentro do jogo (`./gradlew :lwe-neoforge:runGameTestServer`):** novos testes em `entity/GuardGameTests.java`: equipamento do guarda e do Campeão (e devolução ao deixar de ser guarda), socorro chamando os guardas mais perto, escudo entre golpes, recuo quando muito ferido.
- **Fotos:** cliente de teste (`runClient` com roteiro), em `img/`.

## Mudanças fora da minha área (mínimas)

- `lwe-sim/.../world/WarService.java`: a força de luta multiplica pelo `combat` da profissão (1 linha).
- `lwe-sim/.../world/VillageService.java`: `keepChampions` (promoção a Campeão) e a chamada dele no dia da vila.
- `lwe-sim/.../life/ProfessionDef.java`: campos opcionais `combat` (padrão 1) e `body`; arquivos antigos continuam valendo.
