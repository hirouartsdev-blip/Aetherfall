# Arcanum Visual Bridge

Addon privado **0.3.5** para **Minecraft 1.21.1 / NeoForge 21.1.257 / Java 21**. Incendiar mantém o visual de fogo; Furacão + Fogo é um único vórtice que cresce e avança com chamas; Esmagar marca o alvo e faz cair um martelo com cabeça e cabo. O Ars controla os glifos e o custo de mana, e o Iron's fornece recursos visuais em runtime.

Bastião de Estratos acrescenta uma meia-lua temporária de placas de pedra. O aviso aparece no chão e as placas sobem com colisão real, desgaste e rachaduras individuais. Criaturas, obstáculos, inventários, fluidos e proteção são revalidados durante a subida. A pedra e a colisão acompanham os mesmos dados do servidor; poeira e lascas reutilizam partículas do Iron's. A conferência no jogo permanece pendente. Consulte [o contrato e os limites](docs/BASTIAO_HANDOFF.md).

Esta versão corrige a captura pelo Furacão móvel: o vento considera a velocidade do centro, atrai criaturas próximas com força limitada e recupera a densidade/legibilidade das nuvens animadas. O martelo substitui a bigorna visual, conservando as fases, o dano e o som existentes. Inclui também a geomancia e os ícones originais da 0.3.3. O build final é compilado; os seis testes focados de força passaram na frente mecânica com fontes idênticas. A apresentação e o comportamento no Minezinho precisam do teste do usuário. Veja [o diagnóstico e os limites do Furacão](docs/FURACAO_HOTFIX.md) e o [registro da instalação](docs/INSTALACAO_MINEZINHO.json).

Use `/arcanum testar set01` para receber um grimório com Esmagar, Furacão e Incendiar; `/arcanum testar geomancia` entrega Fenda de Basalto, Dentes do Abismo e Bastião de Estratos. Os comandos exigem permissão de operador. A receita do Bastião é Sob os Pés → Fundação → Erguimento → Bastião → Estender Tempo. Área em Erguimento aumenta a altura; Área em Bastião amplia a barreira, Amplificar/Atenuar mudam sua resistência e Estender Tempo amplia sua duração.

A magia ganha uma bola de fogo volumosa, núcleo incandescente, chamas animadas, fumaça, brasas, rastro e impacto. A versão 0.1.1 também apresenta o lançamento a partir do ombro e um breve gesto de braço na direção da mira. A conjuração acontece imediatamente: o gesto de aproximadamente meio segundo não acrescenta espera ou recarga.

O projétil de fogo continua sendo a entidade original do Ars, com a mesma trajetória, colisão, mana e efeitos. A origem no ombro é apenas desenhada: ela converge para a trajetória original em 12 ticks, aproximadamente 0,6 segundo a 20 ticks por segundo. Os JARs originais e seus recursos não são alterados nem embutidos no addon.

O vento consome mana do Ars enquanto o botão permanece pressionado, move criaturas e, quando Sable está presente, exerce pressão sobre estruturas físicas. De pé em um convés real, soprar para a direita aplica uma reação para a esquerda na embarcação. Fora dela, apontar o vento contra a estrutura a empurra na direção do sopro. A animação mantém o braço estendido, acompanhada de faixas de vento e névoa. Outras receitas continuam usando a conjuração original do Ars.

## Estado

- **Fogo validado:** seis casos reais `PASS`, repetidos com os mods do perfil na [0.2.0](docs/validation/0.2.0/core/smoke-report.json), incluindo partículas originais suprimidas/restauradas, ombro, gesto, mana, movimento, colisão e impacto. Há também 14 testes da interpretação de glifos.
- **Vento 0.2.1 validado:** uso normal do grimório pelo botão direito, mana, reação no convés, pressão externa, criaturas, encerramento e esgotamento passaram no [teste real](docs/validation/0.2.1/wind/wind-smoke-report.json). O teste usa dois pequenos conveses físicos; não cobre todos os projetos de aeronaves.
- **Vento 0.2.2 validado e instalado no Minezinho:** o [teste completo final](docs/validation/0.2.2/wind-tilt-final/wind-smoke-report.json) passou com convés inclinado em 15°, jogador fora do centro e variação de orientação/velocidade angular zero a bordo. A pressão externa moveu o casco e produziu torque legítimo; criaturas, mana, esgotamento e encerramento passaram. As estruturas temporárias foram removidas e o jogo encerrou com código 0. O JAR instalado permanece o mesmo. [Histórico e limites](docs/VALIDACAO_0_2_2.md), [instalação e backup](docs/INSTALACAO_MINEZINHO.json).
- **Ações Furacão/Esmagar e ícones radiais da árvore:** código e testes de compilação concluídos nesta revisão. A sequência visual ainda precisa ser conferida dentro do cliente; a tentativa Gradle de executar os testes JUnit não encontra a classe de teste no worker, embora `compileTestJava` passe. O JAR desta revisão ainda não foi instalado no Minezinho.

## Dependências usadas

| Mod | Versão |
| --- | --- |
| Ars Nouveau | 5.13.3 |
| Iron's Spells 'n Spellbooks | 1.21.1-3.16.3 |
| Iron's Lib | 1.21.1-2.2.0 |
| GeckoLib | 4.9.3 |
| Curios | 9.5.1+1.21.1 |
| Player Animator | 2.0.4+1.21.1 |
| Sable, integração opcional | 2.0.6 |
| Aeronautics, incluído no pacote Sable examinado | 1.3.2 |

As dependências internas do Ars e do Sable são carregadas dos seus próprios JARs. Sable não é uma dependência obrigatória: o vento sobre criaturas e a apresentação do fogo funcionam pela integração comum. As APIs físicas foram examinadas no JAR Sable 2.0.6 e nas fontes extraídas em `references/Simulated-Project-main`; a fonte auxilia o estudo, enquanto a versão do JAR determina a API utilizada. Atualizar versões exige repetir a validação.

## Testar no Minezinho

O instalador `scripts/Install-Minezinho.ps1` valida Minecraft/NeoForge, verifica dependências, registra hashes e guarda backup das versões substituídas. Ele recusa versões duplicadas do Ars ou da ponte. A instalação da 0.2.2 foi concluída em 10/10/2026, com relatório em `docs/INSTALACAO_MINEZINHO.json` e backup no diretório `arcanum-backups` do perfil.

Para o **vento**, depois de carregar um mundo com o addon:

1. Monte **Toque → Repulsão** no grimório do Ars e deixe essa magia selecionada. O nome em português é **Repulsão**; seu identificador é `ars_nouveau:glyph_gust`, chamado **Gust** em inglês.
2. Segure o grimório e mantenha o **botão direito** pressionado. Solte para encerrar. O canal usa a ação normal **Usar item** do Minecraft, inclusive se ela for remapeada.
3. Mire em uma criatura para observar o empurrão. Confira a mana durante o canal; ela também é consumida no modo criativo.
4. Com Sable, fique realmente apoiado no convés, com o voo criativo desligado e sem ocupar um assento. Sopre para a direita e observe a reação da embarcação para a esquerda.
5. Saia do convés e aponte para o casco dentro do alcance: a pressão deve empurrar a embarcação para longe na direção da mira. Soltar o botão encerra a força; o movimento já adquirido continua conforme a física.

O canal aceita **Toque → Repulsão**, seguido de Amplificar/Atenuar/AdE/Perfurar compatíveis. Projétil, Dano, Incendiar, outra Repulsão ou outros efeitos seguem o uso original do Ars. O canal não executa a extração de blocos do Gust original.

Para o **fogo**:

1. Abra **Minezinho** pelo CurseForge e crie um mundo de teste em modo criativo.
2. Pegue um grimório do Ars e crie a receita **Projétil → Incendiar**.
3. Conjure contra um bloco e contra uma criatura. Observe a bola de fogo, o rastro, o impacto e o gesto de braço. Em terceira pessoa, confira o lançamento visual pelo ombro.
4. Experimente **Projétil → Dividir → Incendiar → Estender Tempo**.
5. Experimente **Projétil → Furacão → Incendiar**. Deve aparecer um furacão só: nasce pequeno no conjurador, avança aumentando, com chamas e fumaça no mesmo corpo.
6. Experimente **Projétil → Esmagar** contra uma criatura. A magia marca o alvo, carrega e faz cair um martelo; um som de bigorna acompanha o dano confirmado.
7. Experimente **Projétil → Dano** para conferir o fallback original do Ars nas combinações ainda não adaptadas.

Fogo nesta etapa significa o glifo `ars_nouveau:glyph_ignite`. A receita simples mantém o comportamento de incendiar do Ars; acrescentar uma aparência explosiva não cria dano de explosão ou destruição adicional.

## Configuração visual

Após a primeira abertura, edite `config/arcanum_visual_bridge-client.toml` com o Minecraft fechado.

| Opção | Padrão | Uso |
| --- | --- | --- |
| `enabled` | `true` | Desliga os visuais da ponte e restaura o voo/resolução originais do fogo; não muda a força ou a mana do canal de vento |
| `sizeMultiplier` | `1.0` | Ajusta somente o tamanho desenhado |
| `shoulderOrigin` | `true` | Desenha a saída pelo ombro, convergindo para a trajetória original em 12 ticks |
| `castGesture` | `true` | Ativa o gesto breve de braço, sem atrasar a conjuração |
| `trailParticlesPerTick` | `96` | Limite global de partículas de voo por tick |
| `impactParticlesPerTick` | `160` | Limite global de partículas de impacto por tick |
| `particleDistance` | `64` | Distância máxima de emissão de partículas |

As preferências de partículas do Minecraft também são respeitadas. A iluminação máxima do núcleo não adiciona luz física ao mundo.

O vento tem configuração própria do servidor em **`config/arcanum-physics-server.toml`**, no diretório do perfil ou servidor. Esse é o caminho global padrão do NeoForge 21.1.257/FML 4.0.45; se já existir **`<mundo>/serverconfig/arcanum-physics-server.toml`**, esse arquivo do mundo tem precedência. Os padrões são **500 unidades de força simulada**, **12 blocos de alcance** e **2 blocos de raio no fim do cone**. A unidade de força usada nas fontes Sable/Create é chamada **pixel-newtons (pN)**. O consumo por segundo é o maior entre **5 de mana** e **0,25× o custo de resolução da magia selecionada**, debitado em parcelas por tick. Amplificar, Atenuar, AdE (Área de Efeito) e Perfurar ligados ao glifo Repulsão ajustam força, largura e alcance dentro de limites. Veja [as opções e seus limites](docs/VENTO_E_FISICA.md).

Para calibrar, comece no padrão 500 e compare cascos de massas diferentes em um mundo de teste. O deslocamento depende da massa; aplicar força fora do centro de massa também pode produzir uma rotação legítima. Ajuste `baseForce` gradualmente conforme essa resposta simulada.

## Compilar e repetir os testes

As dependências originais ficam em `local-mods`, fora do JAR do addon. Para reconstruir este checkout, conserve os arquivos listados acima nesse diretório. O wrapper Gradle acompanha o projeto.

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks build
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks runVisualSmoke
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks runWindSmoke
powershell -ExecutionPolicy Bypass -File .\scripts\Install-Minezinho.ps1
```

`Build.ps1` cria um alias temporário de unidade para contornar a leitura de caminhos acentuados em arquivos de argumentos Java no Windows. Ele trabalha no mesmo projeto, sem copiar o checkout, e remove o alias ao terminar.

Os testes do jogo usam um mundo plano novo dentro de `runs/visual-smoke` e não acessam mundos do Minezinho. Seu mod de teste pertence ao source set `smoke`, não ao JAR de produção. O teste visual exige relatório `PASS`, capturas reais e marcador de log correspondente. Veja [o procedimento visual](docs/SMOKE-TEST.md) e [o teste do vento](docs/WIND-SMOKE-TEST.md), incluindo seus limites e evidências separadas.

## Arquitetura e estado da adaptação visual

`VisualProfiles` lê a receita sincronizada e mantém um cache fraco por identidade, evitando tocar o contexto do conjurador ou os timelines do Ars. `SpellVisualDescriptor` conserva a ordem e associa modificadores ao glifo proprietário. `VisualRuleRegistry` escolhe regras por prioridade; `VisualProfile.visualKey` identifica o adaptador visual. As ações reconhecidas agora incluem `projectile_fire`, `spell_hurricane_<elementos>` e `spell_crush_<elementos>`.

Dividir é lido na forma de conjuração; Área de Efeito e duração são lidos no Incendiar. Amplificar em Dano não aumenta falsamente a intensidade do Incendiar. Duração do efeito e vida do projétil são distintas. A leitura da receita não representa bônus de equipamentos ou configurações efetivas do servidor; uma expansão que precisar desses dados deverá sincronizar apenas o perfil cosmético calculado no servidor.

O renderer delega combinações não reconhecidas ao Ars, mas não inventa uma bola de fogo para elas. Incendiar simples usa `FireballRenderer`, seu núcleo iluminado e a casca animada. Furacão e Esmagar são ações que controlam a silhueta; Fogo fica como camada secundária. O furacão nasce no lançamento do projétil no servidor e acompanha seu trajeto como um único campo crescente. Se a entidade de projétil entrar tarde ou sem contexto, o evento de resolução usa a trajetória até o alvo como recuperação visual. O gesto reutiliza em tempo de execução o clip `irons_spellbooks:continuous_thrust_one_handed`, aplicado a uma camada própria de animação e limitado ao braço/item de conjuração.

Um mixin cliente substitui `playParticles()` nos projéteis elegíveis. Para retirar também a pequena esfera luminosa no impacto, dois mixins comuns envolvem apenas o pacote emitido pelo `resolveEmitter`: o `ParticleEmitter.tick()` original continua executando sua atualização completa. O cliente descarta essas partículas antigas somente para Projétil + Incendiar com a ponte ativa; ao desativar a ponte, reproduz o pacote original usando o próprio codec e handler do Ars. O som original permanece.

Na apresentação do fogo, o evento oficial do Ars transmite o impacto em uma mensagem **servidor → cliente**. Outra mensagem informa um lançamento real para iniciar o gesto imediatamente. O deslocamento de ombro atua no modelo e no rastro, sem mover a entidade ou sua colisão. Essa adaptação conserva dano, mana e resolução mecânica do Ars e não cria uma entidade `MagicFireball`.

O canal de vento é uma extensão mecânica explícita iniciada na 0.2.0; a 0.2.1 usa a ação normal do grimório. A mensagem **cliente → servidor** contém apenas segurar/soltar e a mão; o servidor lê livro, receita, mira e mana. `WindChannelController` mantém o canal e chama `MagicPhysics`, que atende criaturas e o adaptador opcional Sable. A apresentação recebe estados **servidor → cliente**. Soltar, trocar receita/livro, perder mana, morrer, desconectar ou mudar de dimensão encerra o canal. Após esgotamento, é necessário soltar antes de reiniciar. O gesto contínuo acessa o clip do Iron's em tempo de execução.

O mapeamento de Furacão/Esmagar também atende as variantes de projétil arcano e perseguido registradas pelo Ars; outras magias e entidades ainda usam o renderer original até receberem uma regra semântica específica. Esmagar usa a sequência existente de marcação, carga e queda: o controlador retoma o efeito Ars no contato confirmado, sem cobrar a receita novamente. Esta revisão altera a forma desenhada para um martelo e mantém essa execução.

A tela de seleção do Passive Skill Tree usa os próprios ícones de glifo do Ars e coloca árvores elementais e gerais em anéis separados. O ajuste substitui as texturas ausentes no botão de seleção e depende do mixin cliente opcional quando Skill Tree está presente.

O [estudo de integração](docs/ESTUDO_DE_INTEGRACAO.md) detalha o reuso de partículas, modelos, texturas, animações e renderizadores. O [roadmap visual](docs/ROADMAP_VISUAL.md) prepara gelo, eletricidade, natureza/vida, mana/arcano, espaço/tempo, outras formas, grimórios, **Sopro da Vida** e **Concentração de Mana**. O [roadmap de física](docs/ROADMAP_FISICA.md) organiza furacões, progressão, propulsão, ilhas e o futuro registro físico por glifo. Essas expansões permanecem planejadas; o canal atual não implementa todas as combinações do Ars.

O [sistema visual semântico](docs/SISTEMA_VISUAL_SEMANTICO.md) define como traduzir cada conjuração por forma, ação, elemento e modificadores, com um catálogo de famílias do Iron’s e Chronomancy. Ele guia a expansão sem transformar glifos sem associação em bolas de fogo genéricas.

O [catálogo de ações do Iron’s e Chronomancy](docs/CATALOGO_VISUAL_IRONS_CHRONOMANCY.md) registra uma proposta visual para as 111 magias ativas do Iron’s e as 12 temporais, separando recursos diretamente reutilizáveis de entidades que exigem adaptação.

O glifo **Furacão** usa partículas brancas, contenção e subida em espiral, peso de criaturas/objetos soltos e forças Sable. A contenção enfraquece no topo e lança alvos enquanto a magia ainda existe. A maestria tem 20 níveis persistentes e libera limites de tamanho/força/duração. [Uso e limites](docs/FURACAO.md).

A etapa **0.3.0** acrescenta origem de mana persistente em cinco categorias, ausência permanente e rara de mana, potencial individual contínuo com grandes reservas raras, espírito visual Allay e os primeiros **81 talentos** no Passive Skill Tree nativo. [Mana, atalhos, árvores e limites da etapa](docs/MANA_E_TALENTOS.md). O instalador exige o manifesto aprovado dos testes desta versão. Editor avançado, versão ampla de 150 nós e demais conteúdos do prompt continuam no roteiro.
