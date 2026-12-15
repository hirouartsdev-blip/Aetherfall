# Hiro Dragon Remaster — documento de handoff

Dono: Claude (sessão 2026-11-29). Se a sessão parar no meio, o Codex continua a partir da seção **Estado**.
Fonte: `D:\ALTERAÇÕES DE MODS\mine magic\ice-and-fire-optimized` (Ice and Fire CE 2.0-beta.16, Yarn mappings, Architectury common + neoforge).
Jar instalado no Minezinho: `C:\Users\Alan\curseforge\minecraft\Instances\Minezinho\mods\IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar`
(mesmo tamanho do build de 2026-10-10 em `neoforge\build\libs`). Servidor Enxada usa o mesmo jar (a entrega precisa ir para os dois).
Backup do fonte antes desta remasterização: `checkpoints\before-flight-remaster-20261129\` (common/src e neoforge/src).

## Pedido do usuário (resumo)
1. **Fase 1 (prioridade):** voo imersivo tipo Elytra no dragão montado: rasante ganha velocidade, a subida gasta a velocidade,
   depois de um tempo o dragão perde velocidade e precisa bater as asas; girar (rolagem 360°/barrel roll), voar de ponta-cabeça,
   curvas inclinadas; asas animadas conforme o movimento (planar = asas abertas paradas, bater = flap, mergulho = asas recolhidas).
2. **Fase 2:** dragão resgata o dono: se estiver por perto e conseguir ver, voa por baixo e pega o jogador caindo / pulando de lugar
   alto (montado nas costas). Se for jovem (estágio 2), pega pelas garras e voa na direção em que o jogador olha.
   Base já existente para copiar: carregar presa nas garras (`hiroCarriedPreyUuid`, `updateHiroCarriedPrey` em DragonBaseEntity).
3. **Fase 3:** pelo menos 8 variedades novas de dragões (modelos/texturas/ataques diferentes), incluindo colossais (bem maiores e mais
   fortes) e dragões-pet que nunca crescem (tamanho de cachorro, domáveis, seguem o dono, sobem no ombro — mecânica de ombro já existe
   para estágio < 2 em `interactMob`), com animações de brincar, correr e pescar (mergulha, pega peixe, come com o peixe na boca).
   O usuário aceita usar Blockbench (MCP) ou outro método.
4. **Fase 4:** integração com a magia (mod `arcanum`, fonte `arcanum-irons-next-integration`): transformar-se em dragão, vínculo
   elemental (bônus de escola fogo/gelo/raio montado), feitiços de dragão, materiais de dragão como reagentes.
5. Entrega: jar candidato + teste local; o usuário instala no Minezinho e no servidor.

## Fase 1 — desenho do voo (implementação)
Classe nova: `entity/util/dragon/HiroDragonFlight.java` (estado por dragão + física; roda no cliente do cavaleiro, que é quem move o veículo).
- **Base Elytra**: a mesma fórmula da elytra vanilla (`LivingEntity#travel` com fall flying): gravidade, sustentação ∝ cos²(pitch),
  mergulho converte altura em velocidade, subida converte velocidade em altura, arrasto 0.99/0.98. Escala de velocidade por idade.
- **W = bater asas** (tração na direção do olhar até a velocidade de cruzeiro; gasta fôlego). Sem W = planar.
- **Espaço = batida forte** (impulso para cima, cooldown, gasta fôlego). **Tecla de descer do dragão = recolher asas** (mergulho).
- **S = freio** → quando lento vira pairar (hover antigo).
- **A/D = rolagem**. Segurar = giro contínuo (barrel roll 360°). Soltar: volta a 0° ou fica em 180° (voo invertido) — o que estiver mais perto.
  Inclinação faz curva (yaw do cavaleiro gira ∝ sin(roll)) e reduz sustentação (∝ cos(roll)); invertido afunda.
- **Estol**: abaixo da velocidade mínima sem bater asas o dragão perde sustentação, o nariz cai, e ele bate asas sozinho enquanto tiver fôlego.
- **Fôlego**: barra com HUD; recupera planando nivelado, pairando parado ou no chão.
- **Rede**: `DragonFlightStateC2SPayload` (roll, pitch visual, flap, tuck, flags voando/pairando) enviado pelo cavaleiro; o servidor valida
  dono+montado e grava em DataTracker (`FLIGHT_ROLL`, `FLIGHT_FLAP`, `FLIGHT_TUCK`) para os outros clientes. O servidor nunca liga o voo
  pelo pacote (decolagem continua sendo a regra do servidor), só aceita trocar voando↔pairando ou pousar.
- **Render**: `DragonBaseEntityRenderer.scale` aplica a rolagem em volta do centro do corpo; o cavaleiro é desenhado pelo
  `DragonRiderFeatureRenderer` dentro da matriz do dragão, então gira junto. `getRiderPosition` gira a posição real do cavaleiro (câmera).
  Câmera com roll no NeoForge via `ViewportEvent.ComputeCameraAngles` (config de cliente para desligar).
- **Animação das asas**: `flightCycle` avança proporcional ao flap; com flap baixo as asas fazem blend para a pose estática `FLYING_POSE`
  (planar); `isDiving()` passa a usar o tuck e alimenta a pose `DIVING_POSE` existente. Dragões sem cavaleiro (IA) calculam flap/rolagem
  no cliente a partir do movimento (sobe = bate asas, desce = plana, curva = inclina).
- Config comum: `dragon.immersiveFlight` (liga/desliga tudo, volta ao voo antigo). Config cliente: `dragonCameraRoll`.

## Estado
- [x] Backup do fonte.
- [x] HiroDragonFlight (física + fôlego + rolagem) — `entity/util/dragon/HiroDragonFlight.java`
- [x] Payload + DataTracker + validação no servidor — `network/payload/DragonFlightStateC2SPayload.java`,
      receptor em `network/ServerNetworkHelper.java`, envio em `event/ClientEvents.onLivingUpdate`,
      trackers `FLIGHT_ROLL/FLAP/TUCK` em `DragonBaseEntity`; `updateRider` não troca voar/pairar quando o voo imersivo está ligado.
- [x] Render: rolagem em `DragonBaseEntityRenderer.scale` (constante `ROLL_SIGN`), posição do cavaleiro em `getRiderPosition`,
      câmera em `neoforge/HiroFlightCameraNeoForge.java` (ViewportEvent.ComputeCameraAngles).
- [x] Animação das asas — `DragonTabulaModelAnimator`: `flightCycleStep` 0..3 (IafDragonLogic.updateDragonCommon),
      blend das asas inteiras (`wingTree`) para `FLYING_POSE` ao planar, heave do corpo ∝ flap, pescoço/cauda acompanham a curva,
      `isDiving()` = tuck > 0.5 (pose DIVING existente). IA: `HiroDragonFlight.tickVisual` (curva → inclina, sobe → bate, desce → plana).
- [x] HUD de fôlego + km/h + aviso de estol — `render/HiroFlightHud.java` via `InGameHudMixin` (TAIL de renderMiscOverlays).
- [x] Limite de velocidade do servidor `dragon.immersiveFlightMaxSpeed` (blocos/tick, padrão 2.0 ≈ 144 km/h) e "ar denso":
      o cliente desacelera para 30–80% se os chunks 2/4/6 à frente não estão carregados (`loadedTerrainFactor`).
- [x] Compilar (OK 2026-11-29). O cache antigo do Gradle não existe mais; compilar **online**: junção ASCII
      `E:\Temp\claude\a1064cfa303d0653\iafsrc` → esta pasta (o acento quebra o cmd/subst), JDK 21 do CurseForge,
      `gradlew.bat :neoforge:build -x test`. Jar em `neoforge\build\libs`.
- [ ] Teste em instância isolada (nunca na pasta mods real) — ver `coordenacao/qa` e o probe `entregas/005-probe`
- [ ] Entrega em `entregas/dragao-remaster/` com recibo (hash, como reverter)

## Regras
- Não editar a pasta `mods` do Minezinho nem o servidor. Entregar jar candidato.
- Não mudar ossos/hierarquia do modelo Tabula (o fogo pela boca depende deles, ver `FIRE-BREATH-NOTES.md`).
- Registrar no fim deste arquivo o que foi feito e o que não foi testado.

## Fase 3 — variedades novas (desenho)
Restrição: o modelo Tabula tem ~55 arquivos de pose por tipo; o animator procura cada cubo do modelo pelo nome em cada pose
(cubo que não existe na pose = NPE). Por isso as variedades **não mexem nos .tbl**. Cada variedade = mesma ossada + :
1. **Textura nova** (corpo 1–5, sleeping 1–5, eyes 1–5, male overlay, ovo) gerada por script a partir da textura base
   (recolor por luminância → paleta da variedade + padrões) — `tools/hiro_texture_tool` (C# via Add-Type no PowerShell; o Python
   da máquina está quebrado).
2. **Peças extras** (chifres, coroas, placas, cristais, barbatanas) renderizadas por um FeatureRenderer novo
   (`HiroDragonAddonFeatureRenderer`) que segue a cadeia de ossos até o osso-pai (como `DragonRiderFeatureRenderer.postRender`)
   e desenha cuboides com uma textura própria `textures/entity/hiro_variants/<id>_addons.png`. Funciona com todas as poses,
   rolagem e escala sem tocar nos .tbl.
3. **Ossos escondidos/escalados** por variedade (ex.: tirar chifres originais para pôr outros).
4. **Camada brilhante** opcional `<id>_glow.png` (lava, veias elétricas, bioluminescência), render emissivo como os olhos.
5. **Tamanho**: multiplicador em `getRenderSize()` (afeta hitbox, cavaleiro, origem do sopro de forma consistente);
   colossais passam do teto 7F de `getScaleFactor`.
6. **Atributos/ataques**: multiplicadores em `updateAttributes` + módulo de ataque especial por variedade (fase 3b).
7. Registro: novas `DragonColor` em `IafDragonColors` reaproveitando ovo/escamas de uma cor-base; `DragonColor.initArmors`
   pula variedades marcadas sem armadura (senão exigiria 4 itens + texturas por variedade).

Elenco planejado (nome no jogo / id / tipo-base / destaque):
| # | Nome | id | base | Visual | Ataque especial |
|---|---|---|---|---|---|
| 1 | Colosso de Magma | magma | fogo | colossal ×2.2, placas de basalto, coroa dupla, rachaduras de lava brilhantes | sopro deixa magma; pisão sísmico |
| 2 | Dragão das Cinzas | ash | fogo | esguio, crista serrilhada no pescoço, cinza com brasas | fumaça que cega + fogo |
| 3 | Dragão Solar | solar | fogo | dourado/branco, coroa de raios na cabeça | raio radiante (forte contra mortos-vivos) |
| 4 | Wyrm Glacial Ancestral | glacier | gelo | colossal ×2.4, aglomerados de cristal de gelo, presas | sopro + estacas de gelo no chão |
| 5 | Dragão Abissal | abyssal | gelo | barbatanas no pescoço/cauda, pintas bioluminescentes | jato d'água (empurra), nada rápido |
| 6 | Dragão de Cristal | crystal | gelo | cristais nos ombros/costas, translúcido | estilhaços de cristal |
| 7 | Serpe da Tempestade | tempest | raio | cinza-tempestade com veias azuis, chifres-galhada, barbatanas | raio em cadeia |
| 8 | Dragão Umbral | umbral | raio | preto/roxo, espinhos de osso, membranas rasgadas | sopro de wither |
Pets que nunca crescem (fase 3c): entidade própria **Dragonete** (tamanho de cachorro, domável, segue, sobe no ombro), uma
cor por elemento, IA de brincar/correr/pescar (mergulha, pega peixe, come com o peixe na boca). Animações próprias.

Blockbench: instalado com o plugin MCP (`http://localhost:3000/bb-mcp`), cliente em `tools/bb-mcp.ps1`
(`. .\tools\bb-mcp.ps1; Invoke-BBTool 'risky_eval' @{ code = '...' }`). Usado para prévia/capturas das variedades.

### Pipeline de variedades (estado 2026-11-29)
Ferramentas em `tools/` (rodar no PowerShell: `. .\tools\hiro-variants.ps1`):
- `tools/variants/<id>.json` = especificação (paleta, peças, `hide`, `inflate`). `Update-VariantUV <id>` empacota UVs das peças;
  `New-VariantTextures <id>` grava texturas no mod; `Show-VariantPreview <id> 4` importa no Blockbench (precisa estar aberto).
- **`inflate` (corpo mais gordo):** redimensiona cubos do próprio modelo (pivôs iguais → poses funcionam) e re-distribui a textura
  original esticada (`HiroTextureTool.RemapInflated`). Gera `tools/variants/out/<id>.model.json` → precisa virar um `.tbl` por
  variedade e o renderer precisa escolher o TabulaModel pela variedade (o animator hoje guarda as partes do 1º modelo em `init`:
  trocar para cache por modelo).
- Peças extras (enfeites) pintadas por material: `skin | leaf | horn | rock | flower | moss | spine` (`spine` = degradê da raiz à
  ponta + camada de brilho cuja opacidade sobe até a ponta).
- **Não usar** escala por osso (asas/pernas menores) nem caixas de "volume" por cima do corpo: o usuário viu e ficou feio/bugado.
  O tamanho do dragão é só a escala global por idade; pets que nunca crescem = idade/escala travadas, modelo igual.
- Prontas para revisão do usuário: `furnace` (Dragão Fornalha — robusto, escamas escuras, pintas/veias de magma, sem dentes à
  mostra), `mossstone` (Dragão Musgo-de-Pedra — pedra, musgo, folhas e flores). `magma` e `verdant` foram rascunhos substituídos.
- Falta no Java: registrar as cores (`IafDragonColors`), feature renderer das peças (`HiroDragonAddonFeatureRenderer`),
  camada de brilho, modelo inflado por variedade, multiplicador de tamanho/atributos.

### Dragão Farol (pedido 2026-11-29) — `beacon`
Design original (inspirado em "sopro atômico", sem copiar personagem): três fileiras de espinhas dorsais (pescoço→cauda) com
degradê (ponta mais clara e mais brilhante que a base). Ataque: pairando, o cavaleiro segura o sopro → **carga** (~2,5 s; espinhas
acendem da cauda até a cabeça, som crescente) → **feixe** grosso no visual do raio do sinalizador (beacon), a partir da boca, na
direção do olhar, alcance ~64 blocos, dano em cilindro, quebra de blocos limitada por tick e respeitando `dragon.griefing`
→ **descarga** (espinhas apagam da cabeça para a cauda). Brilho controlado em runtime: alfa da camada de cada espinha =
f(carga, ordem da espinha). Ferramenta já pinta `spine`; falta a spec `tools/variants/beacon.json` e todo o código do ataque.

## Itens a conferir em runtime (não verificados ainda)
- Sinal da rolagem: segurar D deve baixar a asa direita e virar à direita. Se estiver invertido, trocar `ROLL_SIGN` para -1 em
  `DragonBaseEntityRenderer` **e** o sinal de `side` em `DragonBaseEntity#getRiderPosition`; a câmera usa o mesmo valor.
- Altura do eixo de rolagem `getHiroRollPivotHeight` (0.45 × altura): o cavaleiro deve continuar na sela durante o giro.
- Sinal de pescoço/cauda na curva (`bank * 0.09 / 0.07` no animator).
- Pousar em mergulho: `tickRider` pousa ao tocar o chão (`isOnGround`); ver se não fica preso entre voar/pairar.
- Servidor: sem "moved too quickly" nem kick por voo com velocidade máxima 2.0.

## Voo v2 — estilo avião (pedido do usuário após o 1º teste, 2026-11-29)
O usuário rejeitou o "encaixe" automático em 0°/180° e a câmera que bugava no 360. Agora:
- Orientação 3D por quatérnion em `HiroDragonFlight.orient` (rider client). A/D = taxa de rolagem (mantém a inclinação ao
  soltar), mouse Y = pitch **no referencial do dragão** (puxar inclinado = curva; invertido = desce; loops possíveis),
  mouse X = leme leve. Mouse capturado por `mixin/EntityLookMixin` (cancela `Entity.changeLookDirection` só voando).
- Física: sustentação ao longo do "up" do dragão ∝ velocidade², gravidade, fluxo alinha a velocidade ao nariz,
  arrasto lateral, cata-vento (nariz segue a trajetória), estol baixa o nariz e o dragão bate asas sozinho.
- Câmera: `HiroFlightHud.preRender` (GameRendererMixin HEAD de renderWorld) faz slerp prev→atual por quadro e põe
  yaw/pitch do jogador e do dragão; `HiroFlightCameraNeoForge` aplica o roll. Pitch do dragão pode ir de -90 a 90.
- Cavaleiro: `getRiderPosition` + `getHiroUpVector` seguem yaw→pitch(pés)→roll(eixo no pivô), igual ao renderer.
- Teste automático: `gradlew :neoforge:runClient -PflightSmoke` (classe `neoforge/dev/HiroFlightSmoke`, só ativa com
  `-Diaf.flightSmoke=true`), saída em `neoforge/run/hiro-flight-smoke/` (telemetry.csv, smoke.log, screenshots).
  1º teste (controles antigos): pairar, bater asas, rasante, estol, giro 360°, curva, HUD e sync OK; subida excessiva com W
  (corrigido) e invertido não testado por falta de altitude.

### Referência visual do Dragão Ancião da Selva (aprovada pelo usuário)
Prévia `mossstone` atual (pedra clara + musgo vanilla nas faces de cima, raízes e glow berries pendurados, azaleia,
flor de esporo) — usuário: "tá ficando muito bom". Na imagem de referência dele: olhos âmbar brilhando, raízes pendendo
da mandíbula, flores/folhas ao longo da crista, folhas caindo (partículas). Comportamento: vive em cavernas exuberantes,
dorme muito e quase não acorda; o musgo/plantas crescem em 4 níveis conforme o tempo dormindo. No jogo, as peças usam
sprites do atlas de blocos vanilla em tempo de render (nada copiado para o mod) e a flor solta partículas de esporo.

## MUDANÇA DE RUMO (2026-11-30): dragões do Book of Dragons
O usuário decidiu usar os dragões do **Book of Dragons** (MrMagister, 1.4.2-1.21.1, NeoForge, depende de **FAUNA Engine**
1.3; ambos cliente+servidor) com o voo deles. Decisões do usuário: **manter o Ice and Fire sem dragões** (pelas outras
criaturas); instalar BoD + FAUNA no Minezinho e preparar zip para servidor e esposa.
- Licença do BoD: **All Rights Reserved** → não editar/redistribuir o jar dele. Fazer um **mod complemento próprio**
  (ex. `minezinhodragons`) com eventos/mixins + datapack que sobrescreve dados do BoD (dependência AFTER bookofdragons).
- O que o BoD já tem: 10 espécies (Deadly Nadder, Gronckle, Hideous Zippleback, Hobgobbler, Monstrous Nightmare, Night Fury,
  Skrill, Speed Stinger, Terrible Terror, Whispering Death), doma (TamingComponent), alimentação, genética de cores,
  roosts (bloco RoostController), habilidades. FAUNA (`net.magister.liberanimalium.chassis.FaunaBase extends TamableAnimal`)
  tem isBaby/setBaby, bodyScale(), stagePool() (Ladder), getBreedOffspring. Mapeamentos **Mojang** (não Yarn).
- O que falta (a fazer no complemento): ovos por espécie + ninho para chocar (ovo se mexendo), crescimento lento em fases
  (horas de jogo, alimentação acelera) com escala e **cabeça proporcional** (filhote cabeçudo), IA mais selvagem e doma
  mais difícil, sopro com recarga/sem acampar (portar ideias de HiroDragonTemperament), filhote no ombro, resgate no ar.
- Raridade (pedido): spawn do BoD é por dados: `data/bookofdragons/spawn_settings.json` (period_ticks 1200, roostless_cap 14
  em 512, density_cap 10 em 256, per_extra_player 3) e `data/bookofdragons/spawn/<espécie>.json` (weight, group, radius_cap,
  placement air/ground/cave, where/when). Proposta: period 4800, roostless_cap 4, per_extra_player 1, density_cap 2,
  grupos de 1 (Terror até 2); Night Fury/Skrill seguem raros e no ar; roosts continuam. Cópias originais extraídas em
  `E:\Temp\claude\73bd6d5fdcf94048\20069e94-66c3-4abb-9fab-05ee41dba614\scratchpad\bod-inspect\data` (temporário; reextrair do jar se sumir).
- Ice and Fire: opção nova `dragon.ecologyDragonEvents` (padrão false) desliga os eventos de dragão perto do jogador
  (sobrevoo, casal migrando, bando, saque de ovelha, ataque a tesouro) — eram a origem dos dragões "do nada". Zerar no
  config `worldgen.generate{Fire,Ice,Lightning}Dragon{Cave,Roost}Chance` para não gerar ninhos novos.

### Instalado no Minezinho (2026-11-30)
- `IceAndFireCE-...-hiro-flight.4.jar`: temperamento (rodada 2 do teste não concluída — sessão caiu; compila), eventos de
  dragão do IaF desligados (`dragon.ecologyDragonEvents=false`), **guardião BoD** nos ninhos/cavernas do IaF
  (`world/HiroBodGuardians`: espécie do mesmo elemento, adulta, persistente, `setPositionTarget(tesouro, 24)`) e troca de
  dragões IaF **selvagens** por BoD ao carregar (`dragon.replaceWithBookOfDragons=true`; domados intactos).
- `bookofdragons-1.4.2-1.21.1.jar`, `faunaengine-1.3+1.21.1-neoforge.jar` (hashes conferidos no Modrinth).
- `minezinhodragonspawns-1.0.0.jar`: mod só de dados (lowcodefml, fonte em `mine magic/minezinho-dragons-spawns/src`)
  que sobrescreve `data/bookofdragons/spawn_settings.json` (period 4800, roostless_cap 4, per_extra_player 1, density_cap 2)
  e `spawn/*.json` (grupos de 1; Terrible Terror até 2).
- Backup do `hiro-flight.3` e pacote para servidor/esposa em `entregas/dragao-remaster/fase2-book-of-dragons/` e zip
  `entregas/dragao-remaster/Minezinho-dragoes-book-of-dragons.zip` (inclui uranus/jupiter e LEIA-ME).
- **Teste BoD no cliente dev NÃO é possível** com Yarn: a FAUNA usa enumextensions.json com nomes Mojang e falha
  ("No arm pose constant for 'faunaengine:touch_reach'"). Testar no Minezinho real. (`-PwithBod` ficou no build.gradle.)
- Ainda não verificado em jogo: guardiões aparecendo nos ninhos, troca dos selvagens, raridade.

### Adaptar materiais do Ice and Fire aos dragões do BoD (pedido 2026-11-30)
Sem dragões do IaF, 168 de 393 receitas do IaF ficam sem fonte (escamas ×12 cores, ossos, sangue fogo/gelo/raio, corações,
crânios, aço de dragão via forja). Plano (mapeamento proposto ao usuário, ajustável):
| BoD | elemento IaF | escama |
|---|---|---|
| Monstrous Nightmare | fogo | red |
| Hideous Zippleback | fogo | green |
| Gronckle | fogo | bronze |
| Whispering Death | fogo | gray |
| Speed Stinger | gelo | white |
| Deadly Nadder | gelo | blue / sapphire |
| Terrible Terror | gelo | silver |
| Skrill | raio | electric / amethyst |
| Night Fury | raio | black |
| Hobgobbler | raio | copper |
- Todos dão `iceandfire:dragonbone`; sangue pelo elemento; coração e crânio só de adultos (raro). Implementar como
  Global Loot Modifier no complemento (loot tables de entidade do BoD: verificar ids `bookofdragons:<entity>`).
- Forja de dragão do IaF (`DragonForgeBlockEntity`): aceitar o sangue do elemento como combustível (além do sopro).
- Esqueletos de dragão do IaF continuam gerando (fonte de ossos). Ovos/itens de controle de dragão do IaF ficam inúteis.
- Conferir também mods do pack que usam materiais do IaF (Tinkers/aetherfall) — mesma fonte passa a servir.

## Temperamento dos dragões selvagens (pedido 2026-11-30)
Problema relatado: dois dragões de gelo (casal, corações) e depois um de fogo atacaram o usuário e a namorada do nada, sem
ninho/ovo por perto, mataram, ficaram acampando o respawn e cuspindo gelo/fogo sem parar.
Causas no código: `shouldImmersiveDragonAttack` deixava adulto (estágio ≥4) mirar qualquer jogador na "zona pessoal"
(22 + 5×estágio ≈ 42–47 blocos), e o `DragonAITargetNonTamedGoal` procura alvos a até 128 blocos sem precisar ver; dano
punha o dragão em fúria contra todos os jogadores no raio; nada limitava o sopro além da duração por idade e não havia
recarga; o alvo/raiva continuava após a morte do jogador.
Correção (`entity/ai/HiroDragonTemperament.java`, ligada em DragonBaseEntity/IceAndFire):
- Jogador só vira alvo com motivo: ele machucou o dragão (rancor por `wildDragonGrudgeSeconds`=90), está perto do
  ninho/covil com o dragão lá (`wildDragonNestDefenseRadius`=40; covil 60%) ou carrega/roubou o ovo. Passar perto não conta;
  um jogador bater não faz o dragão atacar o outro.
- Não acampa: após matar/morte do jogador (qualquer causa, evento LIVING_DEATH), perder de vista por
  `wildDragonGiveUpUnseenSeconds`=10 ou perseguir por `wildDragonMaxChaseSeconds`=60 → esquece, fica calmo
  `wildDragonCalmSeconds`=180 e vai embora (modo flyby), exceto no próprio ninho. Calma vence rancor antigo; nova agressão
  acaba a calma.
- Sopro de IA: máximo `dragonBreathMaxSeconds`=3.5 e recarga `dragonBreathCooldownSeconds`=8 (±); bolas de fogo/gelo/raio
  (ANIMATION_FIRECHARGE) com recarga `dragonChargeCooldownSeconds`=5. Cavaleiro não é limitado.
- Tudo desligável: `dragon.wildDragonsTerritorialOnly=false` volta ao comportamento antigo.
- Teste automático `gradlew :neoforge:runClient -PtemperamentSmoke` (`neoforge/dev/HiroTemperamentSmoke`), saída
  `neoforge/run/hiro-temperament-smoke/smoke.log`. Rodada 1: não atacou jogador quieto ✓, revidou ao apanhar ✓, sopro
  ~3,4 s com ~7 s de recarga ✓, mas voltava a mirar o jogador renascido (rancor não era apagado quando a morte não vinha
  do próprio dragão) → corrigido com o evento de morte; rodada 2 em andamento.

## Controles (para o usuário)
W bate asas (gasta fôlego) · sem W plana · Espaço = batida forte · X (tecla "descer" do dragão) recolhe as asas/mergulho ·
A/D inclina/gira (fica onde soltar; segurar = 360°) · mouse ↑↓ puxa/empurra o nariz em relação ao dragão · mouse ↔ leme ·
S freia e vira pairar.

## Log
- 2026-11-29: leitura do código, desenho da fase 1, backup.
- 2026-11-29: fase 1 implementada (lista em Estado).
- 2026-11-29: **build OK** (`neoforge/build.gradle`: excluído TerraBlender transitivo do Ars Nouveau, que não resolve mais).
  Candidato: `entregas/dragao-remaster/fase1-voo/IceAndFireCE-neoforge-2.0-beta.16-hiro-flight.1.jar` + RECIBO.md. Sem teste em runtime.
- 2026-11-29: pipeline de variedades + Blockbench MCP; prévias `furnace` e `mossstone`; desenho do Dragão Farol.
- 2026-11-29: voo v2 estilo avião. Teste rodada 4 (cliente dev isolado): pairar→W→voo reto mantém altitude (280→276 em 4 s),
  mergulho ganha velocidade, subida estola e o dragão bate asas sozinho, giro 360° completo, curva 60°+puxada = 156° em 2,5 s,
  invertido e looping com câmera seguindo (sinal da rolagem conferido na captura), recolher asas, freio→pairar; sync do
  servidor (sRoll/sPitch) acompanha. Candidato `entregas/dragao-remaster/fase1-voo/...hiro-flight.2.jar` (substitui o .1).
- 2026-11-29: usuário viu o .2: voo aprovado ("já dá para aplicar"), mas a câmera girava ao contrário e ficava longe na
  cauda seguindo outro eixo. Feito (NÃO compilado — usuário pediu para não gastar com build): roll da câmera com sinal
  invertido (`HiroFlightCameraNeoForge`, conferido na rodada 5: dragão em pé na tela, horizonte inclina); câmera de voo
  própria `HiroFlightHud.applyFlightCamera` (após Camera#update via GameRendererMixin + `mixin/CameraAccessor`):
  1ª pessoa = olhos ao longo do "up" do dragão; 3ª pessoa (as duas) = olhos − nariz×distância + up×altura, mirando no
  nariz, com colisão. Configs de cliente `dragonCameraDistance` (4.0) e `dragonCameraHeight` (1.2).
- 2026-11-29 (rodadas 6–12): câmera finalizada e testada em 1ª e 3ª pessoa.
  * Âncora = olhos do cavaleiro **desenhado** (capturado no `DragonRiderFeatureRenderer`, relativo à origem de render do
    dragão, via `DragonBaseEntityRenderer.currentInverse`), não a posição lógica do passageiro (que não batia no voo).
  * `applyFlightCamera` só define a posição (setRotation de 2 args zerava o roll do NeoForge).
  * Bug raiz da câmera "entrando no dragão": o modelo girava espelhado. Medido (up do cavaleiro desenhado · up da
    orientação = −0,91 a 90°); corrigido com `ROLL_SIGN = -1` e roll da câmera `+` (agora 0,94–0,99 em todos os ângulos).
  * 3ª pessoa: 7 blocos atrás e 3 acima (estágio 4), escalado por `getRenderSize()/12.5`, mirando levemente para baixo
    (inclinação no referencial do dragão, aplicada no `ComputeCameraAngles`) — mostra costas, asas e cavaleiro.
  * Efeitos de velocidade: FOV +18° (smoothstep), recuo até 0,6×tamanho, vibração leve acima de 75% da velocidade máxima.
  * Configs cliente: dragonCameraDistance 7.0, dragonCameraHeight 3.0, dragonSpeedFov 18, dragonSpeedPullBack 0.6,
    dragonSpeedShake true, dragonCameraRoll, dragonStaminaHud.
- 2026-11-29: **INSTALADO no Minezinho** `IceAndFireCE-neoforge-2.0-beta.16-hiro-flight.3.jar` (autorizado pelo usuário).
  Backup do anterior (hiro-opt.1) em `entregas/dragao-remaster/fase1-voo/installed-before-update/`; recibo com hashes e
  como reverter em `entregas/dragao-remaster/fase1-voo/RECIBO.md`. **Servidor Enxada ainda NÃO atualizado** (precisa do
  mesmo jar). Não testado no modpack completo nem em servidor dedicado.
  Próximos: usuário testar no Minezinho; atualizar o servidor; depois Fase 2 (resgate) e o Java das variedades
  (`mossstone` aprovado visualmente).
  Pontos de ajuste fino: no giro sem puxar o nariz cai bastante (física correta, pode parecer pesado); looping precisa de
  velocidade (a 0,65 b/t estola no topo). Não testado: servidor dedicado com outros jogadores e o modpack completo.
- 2026-11-29: `mossstone` revisado: flor de esporo (textura de teto) trocada por pétalas rosas; cipós de glow berry do
  peito removidos (pareciam colunas); só raízes pendentes. `Get-VariantReview` ainda pode trocar a etiqueta dos ângulos.
