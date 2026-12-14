# Ecologia, ninhos e tesouros — Hiro otimizado

Os dragões selvagens passam a cuidar do próprio ovo, em vez de reagirem ao desaparecimento de qualquer ovo parecido. Um nascimento normal não dispara uma perseguição. O roubo silencioso continua possível: o guardião que está dormindo demora cerca de seis segundos para perceber a coleta. O jogador pode escapar por um grande salto de posição ou teleporte; o dragão não se teleporta atrás dele.

Implementação feita somente nesta cópia isolada. Compilação e testes reais do ciclo completo estavam pendentes no momento da elaboração deste documento; os resultados devem ser registrados pelo teste de ecologia antes da instalação no Minezinho.

O artefato é o mod completo Ice and Fire CE com as alterações privadas Hiro, não um addon separado. Deve substituir a versão anterior de Ice and Fire CE no perfil, preservando as dependências compatíveis; duas versões de Ice and Fire não devem ser carregadas juntas. O projeto original não é alterado por este desenvolvimento.

## Ninhos e filhote

- Fêmeas adultas podem formar um casal com machos compatíveis próximos. O casal migratório também entra nessa sequência ao se aproximar.
- A busca de parceiro fica limitada a 64 blocos na horizontal e 48 na vertical. O planejamento do ninho consulta apenas regiões carregadas e limita tentativas de terreno.
- O ninho tem um centro acolchoado menor, uma borda de pedra irregular e elevada e uma entrada larga. A construção respeita `mobGriefing`, preserva blocos com inventários e aceita apenas um conjunto pequeno de terrenos naturais.
- Os dois pais precisam chegar perto do terreno antes de construir e gerar o ovo. Cada casal guarda a identidade de um único ovo; a sequência não gera outro enquanto aquele ninho existe.
- O ovo selvagem incuba no próprio ninho, sem depender de colocar fogo no centro, congelar o ovo ou esperar chuva. O tempo configurado de incubação continua sendo usado.
- O filhote selvagem nasce sem dono. Ovos colocados por jogadores mantêm as condições de incubação e o vínculo de dono originais.
- A reprodução de dragões domados preserva o dono da mãe, usando o dono do pai como alternativa. Esse ovo não entra na rotina de ninho selvagem nem notifica os pais sobre roubo; o intervalo normal de reprodução doméstica permanece.
- A identidade do filhote substitui o estado de ovo, evitando tratar o nascimento como roubo. Pais alternam guarda e patrulha a cada cerca de 60 segundos. O guardião pode descansar por períodos curtos à noite; a patrulha fica próxima ao ninho e em áreas carregadas.

## Coleta e rastro

- Agachar e interagir com o ovo guarda o item. Se o inventário não tiver espaço, somente o restante é derrubado; a tentativa de inserir parcialmente não duplica o ovo.
- O item guarda a identidade daquele ovo. Um ovo comprado, obtido de outro ninho ou do mesmo elemento não engana os pais.
- Pais acordados percebem o roubo imediatamente. A coleta silenciosa de um ovo vigiado por um pai dormindo tem um intervalo de 120 ticks antes da reação.
- O rastro é amostrado a cada 20 ticks enquanto o jogador carrega o ovo. Pais seguem posições observadas em áreas carregadas, sem carregar chunks ou procurar jogadores globalmente em outras dimensões.
- Se o ovo cair próximo ao último trecho observado, o item identificado passa a ser o ponto seguido. Derrubar o ovo ou não ter espaço no inventário não apaga automaticamente esse rastro físico. A reação de roubo seleciona somente a identidade envolvida, sem escolher outro jogador próximo na espera entre amostras.
- Uma mudança de posição superior a 32 blocos entre amostras, saída do alcance de 160 blocos ou perda do ovo rompe o acompanhamento do jogador. O dragão procura por alguns segundos no último trecho conhecido e depois abandona a perseguição.
- Essa detecção usa a continuidade do movimento, não um evento de todo tipo de teleporte. Deslocamentos curtos abaixo do limite podem continuar parecendo um rastro normal. A troca do ovo entre dois jogadores não transfere automaticamente a identidade da perseguição. Não há teleporte do dragão nesta rotina.
- O rastro termina após no máximo um minuto. Um desaparecimento sem evidência de roubo não escolhe um jogador ou um animal aleatório como culpado.

## Riquezas e transporte

- Diamantes, netherita e recursos especiais continuam usando a pontuação de ressonância existente. Baús duplos são avaliados pelo inventário combinado.
- Baús observados são lembrados num conjunto limitado. A descoberta periódica nova examina até 512 posições por passagem, em vez de verificar aproximadamente 14 mil blocos de uma vez. Abertura de baús ainda permite reconhecimento imediato pelas rotinas existentes.
- A retirada exige alcançar o baú a até 24 blocos, região carregada e `mobGriefing` habilitado. Não há retirada garantida apenas porque passaram cinco segundos desde o início do ataque.
- Até três pilhas valiosas viram entidades de item junto à boca e são levadas fisicamente. O inventário original só é reduzido depois de criar o item com sucesso.
- O dragão procura um destino carregado, preferindo o próprio ninho. Os itens são soltos ao chegar, após no máximo 40 segundos ou se o destino deixar de estar carregado.
- O transporte salva as identidades dos itens; um item ausente nunca é recriado. Gravidade permanece habilitada e a proteção de coleta é temporária, para que a morte ou o descarregamento do transportador deixem itens recuperáveis.
- Somente o baú escolhido é destruído pela retirada. Baús vizinhos independentes e a outra metade de um baú duplo não são destruídos automaticamente por essa rotina.

## Abduções e loot

- O sorteio natural de abdução de ovelha passou de 1/3 para 1/16 por passagem lenta. A ecologia considera um jogador por mundo a cada cinco minutos, com escolha alternada.
- Depois de uma abdução natural bem-sucedida, há uma espera de uma hora na região e de meia hora no mundo. Essas esperas persistem após salvar e reiniciar; os registros têm tamanho limitado.
- Ovelhas filhotes, montadas ou com nome não entram nessa busca. Comandos de depuração podem ignorar a espera para testar o evento.
- A extração de cadáveres de fêmeas adultas não gera ovo. As três tabelas de loot de fêmeas foram corrigidas e a leitura de loot também filtra itens de ovo. Ovos passam a vir do ciclo dos ninhos selvagens.

## Validação necessária

O teste real deve observar um ovo incubando e gerando exatamente um filhote selvagem, confirmar que o estado dos pais não entra em roubo nesse nascimento, coletar outro ovo agachado, acompanhar caminhada e depois fuga por salto de posição, verificar persistência do estado ao salvar, contar os itens antes/depois de uma retirada de baú e verificar ausência de ovos na extração de cadáver.

A nova borda do ninho, o posicionamento dos itens na boca, o equilíbrio dos intervalos naturais e a alternância de patrulha/repouso também precisam de inspeção visual em um mundo real. A existência do código não substitui essa avaliação.

Procedimento manual, em um mundo separado com comandos:

1. Habilitar `mobGriefing` e, em Criativo, executar `/iaf_dragon_debug migration_pair fire`. Acompanhar a aproximação do casal e a construção natural. Deve existir um só ovo. Repetir com gelo ou relâmpago para conferir incubação no ninho sem fogo, água ou chuva adicionais.
2. Observar um nascimento e verificar que o filhote está selvagem e que os pais não entram em estado de roubo. Salvar e reabrir o mundo para conferir a identidade persistida.
3. Em outro ninho, à noite, observar quem está guardando e quem patrulha. Em Sobrevivência, coletar o ovo agachado quando o guardião estiver dormindo, caminhar/correr e depois escapar com um teleporte maior que 32 blocos. A perseguição deve usar o último trecho conhecido, sem transportar o dragão para o destino.
4. Montar um baú com diamantes e netherita, executar `/iaf_dragon_debug hoard_scan` e `/iaf_dragon_debug hoard_attack fire`. Verificar aproximação, até três pilhas visíveis na boca e soltura no destino. Contar os recursos que ficaram no baú, caíram e foram levados; salvar/reabrir durante o transporte e repetir a contagem.
5. Extrair os recursos de um cadáver de fêmea adulta. Coração, escamas e demais recursos existentes podem aparecer; ovos não devem aparecer. Confirmar também que um baú vizinho independente não é destruído pela retirada.

O teste automatizado usa `HiroNestLifecycle.registerNest` para preparar uma família identificada, acelera apenas a idade de incubação na área de teste e chama as interações reais de ovo e retirada. Esse teste de ciclo não substitui a observação do planejamento natural do terreno e do visual do transporte.
