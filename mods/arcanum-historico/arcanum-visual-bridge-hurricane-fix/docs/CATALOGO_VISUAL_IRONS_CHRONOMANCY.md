# Catálogo de tradução visual: Iron’s Spellbooks e Chronomancy

Este catálogo registra as **111 magias ativas do Iron’s** identificadas na fonte/JAR 1.21.1 examinados e as 12 magias do Chronomancy. A proposta é traduzir suas intenções em famílias que possam ser acionadas por glifos do Ars Nouveau; ela não importa as mecânicas, entidades ou custos originais dos outros mods. Os nomes são os registros ativos, não uma promessa de que todas as associações visuais já estão implementadas.

Use os providers, texturas, layers e modelos do namespace original quando forem utilizáveis sem a lógica do mod. Quando o renderer depender de estado de entidade, colisão, dano ou controller próprio, use o recurso como referência e desenhe a apresentação no bridge. Os ícones de spellbook pertencem à interface; eles não substituem os sprites de mundo.

## Blood

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Acupuncture | golpe pontual com agulha que some no impacto | modelo/texture de agulha e partícula de sangue |
| Blood Needles | leque ou salva de pequenas agulhas | rastro de sangue e sprite de agulha; quantidade segue `Split` |
| Blood Slash | arco curto de corte no espaço do alvo | trilha vermelha e onda de corte adaptada |
| Blood Step | deslocamento do conjurador com pós-imagem | fumaça/partículas de sangue; sem projétil |
| Devour | vínculo que converge do alvo ao conjurador | tether vermelho e pulso de absorção |
| Heartstop | marca breve sobre o alvo e pulso fechado | marca rúnica, névoa/sparks de sangue |
| Raise Dead | círculo de invocação e ascensão do servo | portal, wisps e partículas de sangue; entidade pertence ao Ars |
| Ray of Siphoning | feixe contínuo entre alvo e conjurador | geometria de ray e sangue no ponto de contato |
| Wither Skull | crânio lento em trajetória balística | modelo de caveira adaptado e rastro necromântico |
| Sacrifice | pulso pessoal de sangue que sai do conjurador | aura/runa ligada ao caster; não um projétil |

## Eldritch

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Abyssal Shroud | véu escuro que fecha em volta do alvo | fog, partículas void e quad de portal |
| Sculk Tentacles | tentáculos emergem sob/ao redor da área marcada | modelo de tentáculo como referência; geometria própria ligada ao solo |
| Sonic Boom | frente de onda estreita que se expande ao longo da mira | blastwave/onda de choque; sem orbe |
| Planar Sight | lente/anel de percepção preso ao olhar ou alvo | portal, ender e partículas arcanas |
| Telekinesis | vínculo contínuo caster-alvo com vetor de força legível | linha arcana e partículas ender; visual segue a direção da força |
| Eldritch Blast | projétil compacto de energia abissal | núcleo violeta/void e sparks; não usar fogo |
| Pocket Dimension | rasgo/portal de entrada e fechamento espacial | `PortalRenderer`/texturas de portal adaptados sem dimension transfer do Iron’s |

## Ender

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Counterspell | placa/anel que colapsa contra um efeito que chega | portal, rune e blastwave; resposta no ponto de bloqueio |
| Dragon’s Breath | cone contínuo de energia na direção da mira | partículas de chama adaptadas à paleta ender; geometria de cone |
| Evasion | salto de posição com imagem atrasada do caster | afterimage e trilha de portal |
| Magic Arrow | flecha de energia que segue um alvo | modelo linear e rastro ender; homing é lido do Ars |
| Magic Missile | salvas curtas que convergem no alvo | projéteis arcanos individuais e portal sparks; contagem por `Split` |
| Starfall | marca no chão/alvo e queda de luz do alto | alvo circular + objeto descendente; faíscas ender, nunca Fireball por padrão |
| Teleport | dobra entre origem e destino | portal e partículas ender; sem projétil residual |
| Summon Ender Chest | portal curto que revela um objeto no destino | portal circular/quadrado e fading; inventário é tratado pelo Ars |
| Recall | rastro do caster que se percorre ao contrário | pós-imagens e partículas de portal em direção reversa |
| Portal | duas bordas ligadas, com distorção no centro | `PortalRenderer` estático quando compatível; geometry própria para os dois extremos |
| Echoing Strikes | sequência de arcos atrasados junto ao alvo | afterimage/onda de corte; cada eco é uma fase visual |
| Black Hole | campo que curva partículas e objetos visuais para o centro | textura `black_hole`, fog e gravidade visual; renderer de entidade é referência |
| Summon Swords | lâminas orbitam antes de partir ou desaparecer | modelo de espada e trilhas ender; não criar dano fora do Ars |
| Shadow Slash | arco escuro que atravessa a linha de mira | quad de corte e partículas void |
| Arcane Shackle | runas formam uma linha que prende o alvo | partículas de portal/arcano e elo tenso |
| Gravity Fissure | rachadura de chão alinhada à direção da mira | fenda baixa, poeira e gravidade; sem uma esfera voadora |

## Evocation

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Chain Creeper | criatura invocada aparece com sinal de controle | modelo/entidade compatível ou portal; comportamento é do Ars |
| Fang Strike | marca no solo e presas sobem no ponto marcado | modelo de presa como referência e onda baixa |
| Fang Ward | linha ou arco de presas ergue uma barreira | múltiplas presas organizadas por forma de barreira |
| Firecracker | faísca compacta que abre em pequenos estalos | sparks/embers e blastwave pequeno; não a Fireball grande |
| Gust | pressão em cone seguindo a mira | cloud/gust e névoa direcional |
| Invisibility | contorno desaparece em camadas no próprio alvo | particles de cleanse/wisp em fade; sem projétil |
| Lob Creeper | arco alto com criatura marcada no fim do trajeto | arco balístico visível e portal de chegada |
| Shield | superfície/barreira que responde no ponto de contato | placa/hexágono translúcido e sparks de impacto |
| Spectral Hammer | aviso no alvo, martelo desce e gera impacto localizado | modelo, animação e textura do `SpectralHammer`; instância só visual, sem `tick()` |
| Summon Horse | círculo e silhueta materializam no local de chegada | portal/wisp; modelo/estado controlado pelo Ars |
| Summon Vex | rachadura/portal pequeno e criatura espectral emerge | portal, wisp e modelo adaptado |
| Slow | runa/anel envolve o alvo e pulsa lentamente | snow, fog ou partículas arcanas conforme o elemento |
| Arrow Volley | mira anuncia área e várias flechas caem em salva | modelos/rastros lineares com distribuição de área do Ars |
| Wololo | pulso de conversão atravessa uma entidade | onda colorida presa ao alvo; sem projétil de ataque |
| Throw | elo telecinético e impulso mostram a direção do arremesso | tether e particles ender; visual acompanha vetor de força |
| Fang Swirl | presas orbitam uma área e fecham em sequência | modelo de presa e rotação de campo |
| Scapegoat | vínculo visual entre entidades e troca marcada | linha arcana entre origem/destino; dois flashes de posição |

## Fire

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Blaze Storm | campo de chamas giratórias em volta da zona | fire/embers/smoke; corpo de campo próprio |
| Burning Dash | investida do caster com rastro curto | chamas e fumaça alinhadas ao movimento |
| Fireball | projétil incandescente | `FireballRenderer`, núcleo, casca animada, trail e blastwave |
| Firebolt | projétil estreito e rápido | chama compacta e rastro fino; silhueta menor que Fireball |
| Fire Breath | cone contínuo que abre a partir da origem | `dragon_fire`, fogo e fumaça; cone adaptado com limite claro |
| Magma Bomb | projétil pesado seguido de respingo/erupção no chão | esfera/magma visual e ember/impacto; área só onde o Ars resolver |
| Wall of Fire | parede/segmento estável com chama vertical | fire, fiery smoke e sprites de brasa ao longo da linha |
| Heat Surge | anel/onda de calor que se expande do caster/alvo | distorção/fog e pequenas brasas; não bola de fogo |
| Flaming Strike | marca e golpe descendente em uma área | martelo/arma visual ou coluna de chama localizada |
| Scorch | linha ou marca de queimadura no ponto escolhido | chama baixa, smoke e partículas no chão |
| Flaming Barrage | sequência de projéteis pequenos dirigidos | Firebolt/embers, espaçamento definido pelo Ars |
| Fire Arrow | flecha coberta de chamas | modelo de flecha e trail fino de fogo |
| Raise Hell | marcas/aberturas surgem no chão e liberam fogo | portal/fissura e coluna de chamas; sem entidade de magia do Iron’s |

## Holy

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Angel Wings | asas de energia ligadas ao caster | geometria de asa/wisp e sparks dourados |
| Blessing of Life | aura de bênção em volta do alvo | wisps e pulsos de luz |
| Cloud of Regeneration | nuvem estacionária com pulsos para dentro | fog/wisp; área acompanha o Ars |
| Fortify | runas/placas breves de proteção | sparks, cleanse e uma camada defensiva no alvo |
| Greater Heal | pulso amplo de luz dirigido ao alvo | círculo e wisp; intensidade não é dano |
| Guiding Bolt | projétil de luz orientado ao alvo | render de projétil arcano com sparks dourados |
| Healing Circle | círculo persistente no solo | linha de runas e pulsos verticais |
| Heal | feixe curto de cura ao alvo | tether de wisp até o ponto de contato |
| Sunbeam | coluna/feixe dourado contínuo | textura de ray e particles holy |
| Wisp | pequeno espírito luminoso que orbita/acompanha | modelo e partículas de wisp; sem importar IA do Iron’s |
| Divine Smite | marca no alvo e golpe vertical de luz | círculo, coluna descendente e blastwave claro |
| Haste | aura/linhas de movimento em volta do caster | sparks e trail de velocidade |
| Cleanse | onda clara remove-se do alvo para fora | `cleanse`, wisp e onda radial |

## Ice

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Cone of Cold | cone de neve/frost contínuo | snow dust, fog e cone próprio |
| Frost Step | dash com pós-imagem de gelo | trail de neve/ice; sem projétil |
| Ice Block | cristais fecham em volta do alvo/caster | modelo de bloco de gelo e fissuras |
| Icicle | cristal pontudo em trajetória balística | modelo e textura de `IcicleRenderer`, partículas snow |
| Summon Polar Bear | portal frio e silhueta invocada | snow/fog/portal; entidade controlada pelo Ars |
| Ray of Frost | linha contínua estreita | ray texture, fog e neve no impacto |
| Frostwave | onda baixa que corre pelo chão | snow dust, fragmentos e borda expansiva |
| Ice Spikes | marcas no piso e pontas sobem | modelo de cristal e partículas de bloco de gelo |
| Ice Tomb | runa fecha em casulo de cristais | modelo de gelo, freeze e rachaduras |
| Snowball | projétil pequeno e arredondado | textura/partícula de neve; volume menor que Icicle |
| Frostbite | marca no alvo com cristalização progressiva | snow, fog e veios de gelo localizados |
| Blizzard | campo amplo de vento e neve | snow/fog; vórtice de campo sem projétil isolado |

## Lightning

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Ascension | coluna de descarga ergue o caster | eletricidade e trail vertical |
| Chain Lightning | ramos saltam entre alvos válidos | `TraceParticleOptions`, zap e sparks; número de saltos limitado |
| Charge | investida elétrica do caster | trail em arco e sparks; sem orbe |
| Electrocute | feixe/corrente contínua preso ao alvo | lightning particles e ray adaptado |
| Lightning Bolt | descarga vertical/localizada no alvo | raio e partículas electricity no ponto |
| Lightning Lance | projétil linear de energia | silhueta de lança estreita, zap trail |
| Shockwave | anel de pressão/eletricidade se expande no solo | blastwave e arcs baixos |
| Thunderstorm | nuvem/campo com pulsos de raio | field, fog e raios temporizados |
| Ball Lightning | núcleo lento que carrega descargas à volta | orbe elétrico único com partículas lightning |
| Volt Strike | deslocamento curto seguido de descarga no destino | afterimage/charge e raio de impacto |

## Nature

| Magia | Forma que comunica a ação | Recursos candidatos |
|---|---|---|
| Acid Spit | projétil de ácido com respingo localizado | `acid`, bolhas e trilha curta |
| Blight | mancha orgânica que se alastra de um centro | fog verde, raízes/folhas e área do Ars |
| Poison Arrow | flecha com ponta/cauda de veneno | modelo linear e acid/poison trail |
| Poison Spray | cone de gotículas/névoa contínua | acid bubbles e fog colorida |
| Poison Splash | frasco/impacto que abre em nuvem baixa | bolhas e área circular |
| Root | raízes nascem do chão até o alvo | modelo de root/tentacle adaptado ligado ao solo |
| Aspect of the Spider | aura de patas/seda no caster | linhas de seda e partículas orgânicas |
| Firefly Swarm | enxame luminoso que orbita/segue | firefly particle e wisp; não rajada de projéteis genéricos |
| Oakskin | camada de casca fecha no alvo | folhas/bloco de madeira como material e fissuras |
| Earthquake | fissuras avançam pelo chão e emitem ondas | block debris, poeira e onda baixa |
| Stomp | aviso sob o pé e impacto descendente curto | massa/onda de impacto, referência ao martelo espectral |
| Gluttony | alvo é puxado/consumido em pulsos visuais | tether que converge e dissolve em partículas próprias |
| Touch Dig | broca/linha no ponto de contato | fragmentos de bloco; preservar o comportamento original de mineração do Ars |

## Chronomancy

| Magia | Forma e fases | Recursos candidatos |
|---|---|---|
| Accelerated Zone | volume de tempo acelerado com borda distorcida | `temporal_cloud`, `temporal_rune`, geometria de campo |
| Sands of Time | cone de areia que fecha em estase | `temporal_sand_grain`, `temporal_mote` |
| Time-Piercing Needle | agulha em linha, marcas acumuladas e colapso | modelo `TemporalNeedle`, `needle_wake`, `temporal_crack` adaptados |
| Temporal Stasis Beam | feixe dirigido que fixa o alvo | `temporal_trail`, `temporal_rune` e ray próprio |
| Time Dilation Field | campo circular persistente | `TimeDilationFieldRenderer` como referência; estado pertence ao Ars |
| Rewind | pós-imagem e partículas voltam pelo caminho percorrido | `RewindAfterimageRenderer`, `temporal_trail` |
| Backtrack | projétil/rastro volta ao ponto anterior | `BacktrackBoltRenderer`, `temporal_spark` |
| The World Stop | pulso/overlay temporal global sem projétil | `temporal_crack`, `temporal_cloud`; fase global limitada |
| Borrowed Future | aura acelerada com resíduos que atrasam | `temporal_mote`, `temporal_copper` |
| Chrono Double | duplicata translúcida do conjurador | afterimage e `temporal_wisp`; sem IA emprestada |
| Rift | rasgo temporal com cópia acobreada | `TimeRiftRenderer`, `temporal_copper` e `temporal_crack` |
| Time Walk | deslocamento curto, faseamento e trilha residual | `temporal_trail`, `temporal_wisp` |

## Contrato de integração

Uma tradução entra no adaptador somente depois de identificar: IDs exatos dos glifos Ars que a acionam; forma de conjuração; ação principal; fases e término; recurso visual e seu namespace; modificadores proprietários; caso de fallback; e testes visuais/mecânicos. Os renderizadores do Iron’s/Chronomancy que dependem de uma entidade própria são referência visual, nunca uma autorização para spawnar/tickar a entidade original.
