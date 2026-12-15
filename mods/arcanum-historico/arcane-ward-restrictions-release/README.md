# Arcane Ward 0.4.0 — cristais arcanos de caverna

Atualização do mesmo mod `arcane_ward`, baseada na versão 0.3.1 instalada no Aetherfall 2.0. Minecraft 1.21.1, NeoForge 21.1.257+ e Iron’s Spellbooks 3.16.3. Mantém a integração opcional com Irons Restrictions 5.2.0.

## Três cristais novos

Modelos 3D originais em azul-turquesa, com prismas hexagonais, pontas facetadas claras e cristais menores inclinados para fora. As raízes se juntam e se sobrepõem no centro, abrindo as pontas como uma flor. Pequeno: 3 pontas e 0,95 bloco de altura; médio: 6 pontas e 1,85 bloco; grande: 9 pontas e 2,85 blocos de altura, com aproximadamente 2 blocos de largura. As proporções e inclinações foram preservadas ao ampliar cada formação. As pontas e arestas são emissivas e há pequenas faíscas brancas acima da ponta principal. A aparência final do halo depende dos shaders; o Minecraft padrão conserva as faces luminosas e as partículas.

| Aglomerado | Recompensa sem Fortuna | Luz |
| --- | --- | --- |
| Pequeno | 1–2 Fragmentos de Cristal Arcano | 6 |
| Médio | 3–5 Fragmentos de Cristal Arcano | 9 |
| Grande | 25% de chance de 1 Cristal Arcano inteiro; caso contrário, 6–9 fragmentos | 12 |

Use picareta de ferro ou melhor. Fortuna soma de zero até um fragmento por nível, sem multiplicar o cristal inteiro. Toque Suave recolhe o próprio aglomerado para decoração. Sons nativos de cristal acompanham a mineração e a quebra. Os aglomerados ficam apoiados no chão; retirar o apoio os destrói. Eles não crescem nem regeneram recursos.

Os fragmentos e cristais inteiros são exatamente os itens existentes da barreira. Nove fragmentos continuam formando um Cristal Arcano, e a receita de Cristal de Defesa continua usando esse cristal inteiro. O minério antigo continua existindo.

## Encontrar e testar

Os aglomerados nascem em grupos de até quatro no chão seco de cavernas do Overworld entre Y -56 e -8. A geração faz uma tentativa a cada oito chunks, em média, e só coloca cristais se encontrar chão de pedra ou ardósia adequado. O tamanho é sorteado: 50% pequeno, 30% médio, 20% grande. A geração acontece apenas em regiões novas; cavernas já exploradas não recebem cristais automaticamente.

No Criativo, pesquise “Aglomerado” ou abra a aba Arcanum / Blocos Naturais. O JEI inclui os três itens e uma página explicando obtenção, recompensas e encantamentos.

```text
/give @s arcane_ward:small_arcane_crystal_cluster
/give @s arcane_ward:medium_arcane_crystal_cluster
/give @s arcane_ward:large_arcane_crystal_cluster
```

## Instalação e cópia anterior

O JAR distribuído é `arcane-ward-1.21.1-0.4.0.jar`. Use a mesma versão nos clientes e no servidor. Remova a versão antiga da pasta `mods` antes de iniciar o jogo com a nova.

Perfil desta entrega: `C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0`. A cópia do JAR instalado anteriormente, das fontes, dos scripts e da documentação está em `delivery/0.4.0/before`.

## Implementação e verificação

Os modelos OBJ usam o carregador nativo do NeoForge e materiais com iluminação emissiva nas pontas. São malhas estáticas processadas junto aos chunks; não usam entidades de bloco nem renderizadores executados para cada cristal a cada quadro. A geometria grande é recortada nas células do mundo, com colisão e seleção calculadas a partir das mesmas malhas. Você pode minerar qualquer parte: a formação inteira desaparece e fornece uma única recompensa. A colocação verifica todo o espaço antes de construir a formação e não substitui blocos existentes. Todas as partes emitem luz. As partículas são esparsas e geradas apenas pelo cliente próximo. A geometria, textura pixelada, tabelas de recompensa, traduções, geração e prévia podem ser recriadas por `python scripts/create_cluster_assets.py` (requer Pillow).

Os testes de desenvolvimento ficam fora do JAR final. `scripts/Build.ps1 -Tasks @('build')` compila e executa os 22 testes unitários. Um teste antigo de opacidade ainda esperava o limite 75 anterior à versão 0.3.1; sua expectativa foi corrigida para 195, já usado pela implementação de alto contraste. Nenhum código de opacidade ou proteção foi alterado nesta entrega.

Validação da versão final: 22 testes unitários, 2.976 verificações no servidor e 63.907 verificações de geometria, texturas e luz no cliente passaram. A mineração real foi verificada em cada célula dos três tamanhos, sem peças restantes nem recompensas duplicadas.

`scripts/Build.ps1 -Tasks @('runCrystalSmoke')` executa os testes de minério, receitas, recompensas dos três tamanhos, Fortuna, Toque Suave, suporte e geração num servidor separado. `scripts/Build.ps1 -Tasks @('runCrystalClient')` abre um cliente de desenvolvimento separado e oculto, confere modelos, texturas, iluminação e traduções e salva capturas dos três itens 3D e dos cristais iluminando uma sala escura. Confere também a propagação real da luz nos blocos vizinhos, sem luz do céu. Esses ambientes não abrem os mundos do perfil Aetherfall.

O modpack completo com seus shaders não foi usado para esta verificação. As funções de proteção, painel, formato e aprendizado são herdadas da 0.3.1; os testes específicos desta atualização concentram-se nos cristais.

---

## Histórico da versão 0.3.1 — barreira com alto contraste

Minecraft 1.21.1, NeoForge 21.1.257+, Iron's Spellbooks 3.16.3 e integração opcional com Irons Restrictions 5.2.0.

Substitua o JAR antigo de Arcane Ward pelo novo nos clientes e no servidor. Não deixe duas versões desse mod em `mods`. Nenhum outro mod precisa ser substituído por este pacote.

Para aprender no Survival: coloque o Manuscrito de Ender de Irons Restrictions na mão principal e o pergaminho Transferência de Mana na secundária; clique com o botão direito no ar. O estudo usa a raridade do próprio jogador, aprende e salva pela API nativa do Iron's, consome um manuscrito e preserva o pergaminho. É necessário ter conhecimento de magia comum ou superior. Depois inscreva a magia no grimório, selecione Transferência de Mana e segure a tecla configurada no Iron's para usar a magia selecionada. Soltar essa tecla interrompe a transferência. Não há combinação fixa com Ctrl ou botão direito.

Os manuscritos e upgrades mantêm seu uso normal. Com uma tecla de conjuração diferente do botão de interação, o botão direito continua servindo para blocos e itens. A magia selecionada no Iron's tem prioridade sobre pergaminhos ou livros segurados. A autorização nativa para conjurar é reavaliada antes de cada depósito, incluindo aprendizado e raridade.

O painel tem fundo opaco, informações centralizadas e todos os botões na coluna direita. As seis direções têm campos numéricos e botões de aumentar e diminuir, incluindo Cima e Baixo. O formato mantém uma superfície arredondada e permite ajustar, separadamente, as distâncias para leste, oeste, cima, baixo, sul e norte a partir do cristal. A distância mínima por direção é um bloco e a máxima segue a configuração do servidor. A área usada no consumo é recalculada apenas ao criar, carregar ou ajustar a barreira. Totens antigos conservam o formato esférico, mana, dono e permissões.

A prévia de 30 segundos tem azul/violeta saturado e opacidade de 165 a 242/255, com contorno reforçado pelo ângulo de visão. A malha passa a 48 por 96 segmentos. Um passe de posição/cor evita o caminho de luz e névoa do shader de entidades emissivas usado anteriormente; a superfície continua visível pelos dois lados e respeita a profundidade do terreno. Não há uma segunda casca ou partículas extras. O aviso de aproximação e os impactos também têm contraste maior. A visibilidade automática mantém o limite de 15 blocos, reduzido nas áreas menores. A prévia acompanha alterações de formato. Pacotes de shaders ainda podem alterar a apresentação; não houve verificação visual em jogo.

As colisões usam o mesmo formato arredondado do desenho. A proteção intercepta projéteis e eventos de impacto, incluindo a trajetória ajustada dos projéteis do Iron's, e reposiciona invocações externas com conjurador identificado para fora da casca. Entidades de outros mods que não exponham origem, dono ou evento de invocação continuam dependendo da compatibilidade desses mods.

Esta versão mantém o protocolo 3 da versão 0.3.0 e os mesmos dados salvos. Para distribuir a atualização completa, use o JAR 0.3.1 nos clientes e no servidor.

As correções de aprendizado são específicas de Transferência de Mana e não substituem o patch global de manuscritos mantido pelo outro chat. A árvore de habilidades do Arcanum permanece com seu próprio sistema de progressão.

Esta fonte foi isolada de `arcane-ward` para preservar o trabalho simultâneo do outro chat. O JAR mantém o mesmo mod ID `arcane_ward` e todos os recursos anteriores.

Esta versão foi apenas compilada. Nenhum teste, servidor local ou Minecraft foi executado, conforme solicitado. Os resultados de testes das versões anteriores não são validação desta versão.

Compilar sem executar testes:

```powershell
./scripts/Build.ps1 -Tasks @('assemble', '-x', 'test')
```

O JAR de Irons Restrictions usado para compilar deve ficar em `local-mods/_compile-only`; ele não é incluído no arquivo distribuído.
