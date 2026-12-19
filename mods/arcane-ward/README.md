# Totem da Barreira Arcana — Minezinho 0.2.2

Mod para Minecraft 1.21.1, NeoForge 21.1.257 ou mais recente e Iron’s Spellbooks 3.16.3. Clientes e servidor precisam do mesmo JAR. A integração de cor de mana foi validada com Arcanum 0.4.10.

O perfil ativo do CurseForge fica em `C:\Users\Alan\curseforge\minecraft\Instances\Minezinho`. A pasta `C:\Users\Alan\OneDrive\Área de Trabalho\Minezinho` é uma cópia separada. Reinicie o jogo/servidor depois de atualizar o JAR.

## Totem e painel

O totem ocupa exatamente dois blocos de altura. Usa a aparência de pedra do Waystones, com cristal azul flutuante e giratório. Sem mana, o cristal fica cinza. Desligar manualmente a barreira conserva a mana e a cor do cristal.

Clique com o botão direito para abrir o painel. Se a magia de transferência estiver selecionada, use **Shift + botão direito** para inspecionar o totem. O painel mostra porcentagem, mana, raio, estado e duração. Ele permite ligar/desligar a defesa, ajustar a área, administrar jogadores e **mostrar a barreira por 30 segundos**.

A prévia aparece apenas para quem apertou o botão e desaparece automaticamente. Funciona também com a barreira desligada ou sem mana, para conferir a cobertura. Não ativa a proteção nem consome mana. A esfera é calculada uma vez e desenhada pelo cliente.

## Visibilidade

A barreira é uma esfera centrada no cristal: cobre o terreno e fecha o acesso subterrâneo. Fica invisível em repouso. A aproximação revela uma pequena superfície curva; impactos produzem uma onda local lisa, sem emissão contínua de partículas.

A distância normal de aviso é **no máximo 15 blocos da superfície**, igual para quem anda, voa ou está em um veículo. Ela diminui proporcionalmente em áreas menores: `min(15, raio × 15 / 96)`.

| Raio da barreira | Distância de aviso |
| --- | --- |
| 8 blocos | 1,25 bloco |
| 48 blocos | 7,5 blocos |
| 96 a 256 blocos | 15 blocos |

Essa regra vale nos dois lados da superfície. O botão de prévia e os impactos são efeitos separados do aviso por aproximação.

## Magia Transferência de Mana

O abastecimento acontece pela magia **Transferência de Mana**, registrada como `arcane_ward:mana_transfer`. Não há depósito pelo painel.

1. Fabrique o pergaminho com papel, fragmento de ametista, pérola do End e tinta comum do Iron’s, em uma receita sem formato.
2. Inscreva a magia no grimório pela mesa do Iron’s. Equipe o grimório e selecione a magia na roda. Um livro com apenas essa magia também pode ser usado na mão.
3. Mire no cristal do totem ou em outro jogador a até 12 blocos e **segure o botão direito**. Partículas de mana saem do seu corpo para o alvo usando a sua cor pessoal do Arcanum.
4. Soltar o botão interrompe a transferência. Ela também para se o alvo ficar cheio, sua mana acabar, você perder o alvo ou trocar de item. Um pergaminho usado diretamente segue o consumo normal do Iron’s; o grimório pode ser reutilizado.

Segurar um bloco em qualquer mão dá prioridade à colocação de blocos pelo botão direito. A Transferência de Mana selecionada no livro equipado não intercepta esse clique. Guarde os blocos para usar a transferência; itens de conjuração e mãos vazias continuam funcionando normalmente.

A transferência usa mana real, até 40 de mana por segundo, sem criar ou multiplicar saldo. A magia é comum e tem um nível. O desbloqueio pela árvore de habilidades do Arcanum fica para uma integração posterior; o identificador da magia já está disponível para isso.

## Minério e fabricação

O minério raro do Overworld fornece **Fragmentos de Cristal Arcano**, entre Y −56 e −8. Há, em média, uma tentativa a cada oito chunks, com veios de até três blocos. Pode aparecer exposto em cavernas. Exige picareta de ferro ou melhor, aceita Fortuna/Toque Suave e concede de 3 a 7 pontos de experiência. Gera em chunks novos, sem substituir terreno já explorado. Sem Fortuna, cada minério fornece um fragmento.

Preencha os **nove espaços da bancada com fragmentos** para formar um Cristal Arcano inteiro. O Cristal de Defesa exige esse cristal inteiro; fragmentos não podem substituir o cristal na receita.

A fabricação tem três etapas:

**1. Totem de Pedra:** cinco tijolos de pedra-negra polida (`B`) e três ardósias polidas (`D`). É o componente de pedra usado na receita final.

```text
BBB
B B
DDD
```

**2. Cristal de Defesa:** um Cristal Arcano bruto (`C`), quatro pérolas do End (`P`) e quatro Essências Arcanas do Iron’s (`E`).

```text
EPE
PCP
EPE
```

**3. Totem da Barreira Arcana:** combine Totem de Pedra e Cristal de Defesa, sem formato. Coloque o resultado no mundo. A receita antiga foi substituída por essa sequência.

## JEI e inventário Criativo

Na aba **Arcanum** do Criativo estão o totem, o Totem de Pedra, o Cristal de Defesa, o fragmento, o cristal inteiro, os dois minérios e o pergaminho de Transferência de Mana nível 1.

No JEI, pesquise “Totem da Barreira Arcana” ou “totem de defesa”. Passe o mouse sobre o item e pressione **R** para ver a receita. Pressione **U** sobre um componente para ver onde ele é usado; os ingredientes das receitas permitem acompanhar todas as etapas. As receitas usam a categoria normal da bancada, incluindo a receita do pergaminho com sua magia correta.

As páginas de informação do JEI explicam a fabricação, o abastecimento e a obtenção do cristal em cavernas. A integração é opcional: o mod também funciona sem JEI, inclusive em servidor dedicado.

## Permissões e proteção

Na aba Jogadores, **acesso** permite atravessar a barreira. **Administrador** também pode convidar/remover jogadores, nomear outros administradores, mudar o raio, ligar/desligar e desmontar o totem. O dono original mantém sua autoridade. Permissões são salvas por UUID, com limite de 128 pessoas entre acesso e administração.

Desligue a barreira para permitir a passagem das aeronaves e ligue novamente depois. Enquanto estiver desligada, a reserva não diminui. A prévia de 30 segundos ajuda a conferir a área, mas não muda as colisões.

Criaturas que já estavam dentro podem ficar e sair; depois de saírem, não conseguem voltar pela borda. Spawns hostis novos são impedidos. Criaturas existentes recarregadas do disco são preservadas. Jogadores autorizados atravessam. Flechas, projéteis, TNT acesa e blocos em queda vindos de fora são interceptados. Teleportes, explosões e as rotas normais de dano, efeitos e alteração de blocos também são verificados no servidor.

Totens não podem sobrepor áreas, mesmo descarregados. Cada dono pode ter inicialmente quatro por dimensão. Totens antigos de três blocos são compactados ao carregar, preservando dono, convites e mana.

## Área e duração

O raio inicial é 96 blocos, ajustável de 8 a 256. O consumo cresce com o quadrado do raio. Não há custo adicional por impacto na configuração inicial.

| Raio | Duração com 200 de mana |
| --- | --- |
| 48 blocos | 32 horas |
| 96 blocos | 8 horas |
| 128 blocos | 4 horas e 30 minutos |
| 192 blocos | 2 horas |
| 256 blocos | 1 hora e 7 minutos |

“Duas barras completas” equivalem a oito horas no raio inicial quando somam 200 de mana. Personagens do Arcanum podem ter reservas diferentes; o painel calcula a duração do saldo real. A capacidade inicial é 1600, equivalente a cerca de 64 horas no raio de 96.

Com a defesa ligada, o relógio real continua contando em chunks descarregados e durante desligamentos do servidor. Não é necessário manter o chunk carregado. Desligar manualmente a defesa pausa o consumo; religar usa a reserva preservada.

Após abrir o mundo, ajuste `arcane-ward-server.toml` em `world/serverconfig`: `defaultRadius = 96`, `maxRadius = 256`, `manaCapacity = 1600.0`, `referenceMana = 200.0`, `referenceHours = 8.0`, `maxTotemsPerOwnerPerDimension = 4`. Configure o equilíbrio antes de distribuir o mod; aumentar a área não repõe mana.

## Testar no jogo

Com comandos habilitados:

```text
/arcaneWard give
/arcaneWard spell
/give @s arcane_ward:arcane_crystal
/give @s arcane_ward:arcane_crystal_shard
/give @s arcane_ward:stone_totem
/give @s arcane_ward:defense_crystal
```

O primeiro comando entrega o totem; o segundo entrega um grimório com a magia pronta para uso. Esses comandos administrativos exigem permissão de operador. No Criativo, pesquise “Totem da Barreira Arcana” ou use a aba Arcanum.

## Desempenho e validação

Um índice espacial separa os totens por regiões de 64 blocos. Movimento e eventos consultam candidatos próximos, sem percorrer todas as criaturas nem forçar chunks. O saldo é atualizado uma vez por segundo. Geometria próxima é sincronizada a cada dois segundos, com intervalo de meio segundo durante deslocamento rápido. O cliente limita superfícies e partículas da transferência.

Esta entrega passou em **22 testes unitários e 334 verificações dentro de um servidor isolado**, incluindo transferência contínua, conservação de mana, Arcanum 0.4.10, receitas com nove fragmentos, minério, permissões delegadas, pausa e migração. Os módulos de teste são excluídos do JAR distribuído.

A integração foi compilada contra a API do JEI 19.51.0.418. A verificação automática completa da interface JEI no cliente ficou pendente; os cinco crafts foram carregados e fabricados no servidor de teste.

Renderização usa camadas padrão do Minecraft. O pacote completo com Iris/Colorwheel, Ice and Fire e Aeronautics ainda precisa de avaliação visual e de jogo no ambiente final. Mods que escrevem diretamente nos chunks ou substituem a movimentação normal exigem testes individuais. Não houve ensaio de carga com dezenas de jogadores reais.

## Compilar

Use Java 21. Dependências externas ficam em `local-mods` e não são incluídas no JAR.

```powershell
./scripts/Build.ps1 -Tasks @('build')
./scripts/Build.ps1 -Tasks @('runSmoke')
./scripts/Build.ps1 -Tasks @('runJeiClient')
```

O servidor de teste é separado e usa `127.0.0.1:25576`. O teste opcional de JEI usa um cliente e uma cópia separados desse mundo de teste; não abre o perfil real. Para executá-lo, coloque o JAR completo de JEI em `local-mods/_jei-test`. Ambos os módulos de teste são excluídos do JAR distribuído. A API JEI é usada apenas na compilação, e o mod JEI completo é carregado apenas no teste de cliente. A arte do Waystones é consultada no mod instalado; não é redistribuída no JAR. O fallback e as novas geometrias/texturas estão no próprio projeto.
