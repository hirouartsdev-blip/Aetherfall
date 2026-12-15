# Sistema visual semântico do Arcanum

## Princípio de composição

Uma magia é interpretada como **forma de conjuração + ação principal + elemento(s) + modificadores**. Cada parte responde a uma pergunta diferente:

| Parte | Pergunta | Exemplos |
|---|---|---|
| Forma de conjuração | Como o efeito sai do conjurador? | projétil, toque, feixe, canalização, self, alvo, sob os pés |
| Ação principal | O que o efeito faz no mundo? | marcar e esmagar, varrer em cone, criar furacão, atrair, curar |
| Elemento | De que energia/material é feito? | fogo, gelo, vento, água, relâmpago, tempo |
| Modificadores | Como escala ou se comporta? | área, dividir, duração, ricochete, perseguição, perfuração |

**A forma define a silhueta; a ação define a sequência; o elemento compõe a aparência.** O elemento Fogo, sozinho, nunca escolhe uma bola de fogo. Bola de fogo só é correta quando a ação mapeada é um projétil ígneo. Ícones de grimório servem à interface; partículas, geometrias e modelos de entidade servem ao mundo. Não se deve tratar um ícone como se fosse um sprite de projétil.

## Regras de interpretação

1. Ler a receita ordenada do Ars e manter cada modificador ligado ao glifo que o precede, como faz o próprio Ars.
2. Escolher uma única ação principal por receita. Glifos com ação forte, como `Furacão` e `Esmagar`, escolhem a forma e a sequência visual.
3. Aplicar elementos como material, cor e partículas secundárias somente se houver uma regra semântica explícita. `Furacão + Incendiar` vira **um furacão flamejante**; não uma bola de fogo seguida de um furacão.
4. Combinações de ações principais incompatíveis não são improvisadas. Mantêm o comportamento e a apresentação seguros do Ars até receberem uma tradução deliberada.
5. A tradução visual nunca cria uma segunda magia, projétil mecânico, custo de mana ou instância de dano. As regras mecânicas novas precisam de uma decisão explícita e testes próprios.
6. Cada resultado visual tem fases próprias: conjuração, voo/canalização, telegraph, impacto e encerramento. A animação acompanha o tempo real do Ars, exceto quando a magia deliberadamente define uma ação nova com aviso e janela de fuga.
7. Área, intensidade, número de instâncias e duração visuais vêm dos modificadores do glifo proprietário correspondente, com limites. Um modificador de um efeito não aumenta o tamanho de outro efeito.

## Traduções prioritárias

| Receita/ação | Silhueta e fases | Recursos de referência do Iron’s/Chronomancy |
|---|---|---|
| **Projétil + Incendiar** | Núcleo e casca de fogo animada, rastro, impacto | `FireballRenderer`, texturas de núcleo/chama, fogo, brasa, fumaça e onda |
| **Furacão + Incendiar** | Um vórtice nasce pequeno diante do jogador, avança e cresce; fogo aparece dentro dele e pode intensificar o mesmo vórtice | partículas de vento do Minecraft e fogo, fumaça e brasas do Iron’s; corpo do tornado desenhado pelo bridge |
| **Esmagar + Projétil** | Mira marca o alvo; uma massa desce de cima; impacto curto de poeira, fragmentos e onda baixa | modelo/animação do `SpectralHammer` usado apenas para renderização, além de partículas de impacto; nunca executar o tick/dano/mineração da entidade Iron’s |
| **Raio/relâmpago** | Linha dirigida ou corrente entre alvos; sem orbe se a intenção for feixe | texturas de raio e partículas `electricity`, `zap` e faíscas |
| **Feixe/canalização** | Linha contínua do conjurador ao ponto/alvo, com ponto de contato e largura limitada | texturas de ray do Iron’s e partículas da escola; controlador visual próprio |
| **Cone/sopro** | Emissão larga que começa estreita e se abre, contínua enquanto o cast permanecer ativo | partículas de chama, gelo, veneno ou vento apropriadas à escola; geometria e limites próprios |
| **Área/campo** | Centro e borda legíveis, vida útil e pulsos; entidades dentro recebem a forma temática sem projétil genérico | fog, blastwave, snow, ender, temporal e demais providers compatíveis |
| **Invocação** | Aparecimento no local correspondente, leitura da criatura/arma invocada | modelos/ícones de referência; renderizador próprio quando o modelo depende de uma entidade Iron’s |
| **Cura/proteção/aura** | Runas, pulso ligado ao alvo ou esfera/órbita; sem projectile trail | `wisp`, `cleanse`, fog, sparks, portal e partículas temporais |
| **Tempo** | Marca, pós-imagem, rastro reverso, campo de dilatação ou agulha temporal, conforme a ação | partículas e geometrias de Chronomancy; renderizadores próprios quando dependem de entidade ou estado temporal do mod |

## Catálogo por famílias para a expansão

O Iron’s possui 111 magias ativas distribuídas por Blood, Eldritch, Ender, Evocation, Fire, Holy, Ice, Lightning e Nature; Chronomancy fornece uma família separada de 12 magias temporais. Elas não se reduzem a 111 bolas/projéteis: os tipos `INSTANT`, `LONG` e `CONTINUOUS` descrevem o ritmo, não a forma visual. O adaptador deve classificar a intenção de cada uma.

| Família de ações | Exemplos de referência | Forma apropriada no Ars |
|---|---|---|
| Projéteis/rajadas | Fireball, Icicle, Blood Needles, Magic Arrow | projétil temático, com um renderizador adequado à sua ação e camada elemental |
| Raios/correntes | Ray of Frost, Sunbeam, Siphoning Ray, Chain Lightning | feixe, corrente ou chicote dirigido |
| Cones/sopros | Cone of Cold, Poison Spray, Fire Breath, Dragon’s Breath | cone contínuo com origem, alcance e abertura visíveis |
| Marcação/queda | Spectral Hammer, Stomp, Starfall, Divine Smite | marca no alvo/solo, aproximação vertical, impacto localizado |
| Vórtices/campos | Black Hole, Ball Lightning, Blizzard, tornado | volume persistente que move/atinge pelo campo, sem disparar uma esfera separada |
| Barreiras/zonas | Wall of Fire, Fang Ward, Ice Block, Time Dilation Field | linha, parede, casulo ou borda espacial, de acordo com o efeito |
| Invocação/entidade | Vex, Horse, Polar Bear, undead, Firefly Swarm | entidade adequada ou uma representação visual; não importar a mecânica do Iron’s |
| Movimento/teleporte | Blood Step, Frost Step, Teleport, Time Walk, Recall | movimento do próprio conjurador, com pós-imagem/rastro e sem projétil |
| Controle/telecinese | Throw, Gust, Roots, Arcane Shackle, tentáculos | vetor, vínculo ou área de força visíveis na direção que a ação exerce |
| Cura/estado | Heal, Cleanse, Fortify, Invisibility, Wither | efeito aplicado ao alvo ou aura temporária, escolhido pelo propósito |

O mapeamento de produção deve ser por identificador exato de glifo e por contexto de conjuração. A tabela é o catálogo de projeto; efeitos ainda sem associação devem continuar no fallback apropriado até que exista uma tradução coerente. Isso é preferível a criar um resultado visual enganoso.

## Reações planejadas para o Furacão

O Furacão é uma ação contínua única. A versão neutra cria o vórtice de vento; o primeiro elemento compatível determina uma infusão do **mesmo campo**, em vez de disparar um novo efeito independente. Uma máquina de estados explícita mantém isso legível:

| Estado/entrada | Mudança no mesmo campo | Leitura de combate |
|---|---|---|
| Vento neutro | vórtice branco, arrasto e elevação em espiral | força centrípeta/vertical limitada; a zona externa permite escapar |
| Incendiar/Projétil de Fogo absorvido | faixa de chama e brasa no vórtice; fogo em criatura e trilha de madeira somente sob limites e regras de terreno | calor em pulsos curtos dentro da coluna; nunca uma bola de fogo à frente do funil |
| Água absorvida | chuva/espuma e coluna azul; deixa alvos encharcados e aplica pressão/afogamento apenas sob condição de exposição | líquidos e vapor; não cria um projétil novo |
| Gelo absorvido | redemoinho de neve e fragmentos de gelo | resfriamento e lentidão graduais; sem congelamento permanente gratuito |
| Relâmpago absorvido | arcos elétricos conectando pontos da própria coluna e alvos próximos | descargas intervaladas e limitadas; sem corrente infinita entre entidades |
| Outro elemento compatível | usa sua camada sem trocar a forma do Furacão | precisa de regra registrada antes de alterar status ou dano |
| Elemento incompatível com a infusão atual | executa uma reação nomeada e curta, então retorna ao vento neutro | ex.: água contra fogo produz vapor e cancela o fogo restante; não mantém dois resultados conflitantes por acidente |

As entradas devem ser absorvidas no máximo uma por intervalo e por campo. Repetições do mesmo elemento podem reforçar a infusão dentro de um teto, nunca criar campos sobrepostos. Saída por bordas, massa efetiva, distância ao centro, teto do vórtice e maestria continuam sendo partes diferentes do modelo de física: peso regula quanto um alvo sobe; o enfraquecimento na borda permite escapar; atingir o topo libera o alvo enquanto o campo ainda existe. A maestria amplia gradualmente os limites configuráveis, não concede um tamanho máximo gratuito a todo conjurador.

Essas reações são a direção de design para as próximas etapas; só a regra Fogo/Furacão que passar nos testes atuais deve entrar como comportamento. Cada nova infusão precisa de uma intenção, um visual no mesmo corpo, um intervalo de aplicação, uma rota de escape e limites mecânicos documentados.

## Compatibilidade e verificação

- Recursos de Iron’s e Chronomancy são resolvidos pelo namespace do mod original em tempo de execução; os JARs e assets originais não são alterados nem empacotados.
- Renderizadores presos a entidades do mod só podem ser reutilizados se forem isolados de tick, colisão, dano, custo e destruição de blocos. Caso contrário, a geometria/animação é adaptada.
- Shaders e camadas translúcidas precisam ser testados com a renderização de partículas normal e com Iris/Oculus do perfil.
- A matriz de regressão inclui ao menos: projétil de fogo, projétil de gelo, Harm sem fogo, Crush em criatura, Crush em bloco, Hurricane, Hurricane+Ignite, Hurricane atravessado por um projétil Ignite, múltiplos projéteis/Dividir, conjuração contínua e uma receita desconhecida.
- Um relatório automatizado pode demonstrar parser, seleção de ação, limites e ausência de fallback ígneo. Só uma execução visual dentro do Minecraft confirma partículas, modelo, shader e sincronização de rede.

## Ordem de desenvolvimento

1. Fechar o roteamento orientado por ação e o pacote Furacão/Esmagar, com testes de regressão que provem que nenhuma dessas ações chama o visual de Fireball.
2. Adicionar módulos para `Projectile`, `Beam`, `Cone`, `Impact`, `Field`, `Aura`, `Summon` e `Movement`; cada módulo aceita uma composição elemental sem decidir sozinho a ação.
3. Migrar as combinações do Ars por famílias, usando o catálogo acima como manifesto e validando cada ID contra o código do Ars 5.13.3.
4. Cobrir Chronomancy e as famílias restantes do Iron’s, sempre distinguindo partícula reutilizável de renderer/entity acoplado.
5. Testar combinações cruzadas e regras de reação deliberadas. Só combinações com relação clara entre si produzem uma magia híbrida; efeitos independentes não devem ser empilhados por acidente.
