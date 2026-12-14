# Preservação da mana durante a restauração dos equipamentos

Conferência em 18/10/2026: Minecraft 1.21.1, NeoForge 21.1.259, Curios 9.5.1, Iron's Spells 3.16.3 e Arcanum 0.4.18. Foram usados os fontes locais da versão de desenvolvimento e o bytecode do Curios instalado. Os extratos internos não devem acompanhar a distribuição do mod.

## Problema confirmado pelos caminhos de execução

Os modificadores de atributos adicionados por equipamentos são transitórios. O NBT salva o equipamento, mas `AttributeInstance.save` só inclui os modificadores permanentes. Assim, um jogador com reserva 400 e máximo básico 100 pode reaparecer temporariamente com máximo 100, mesmo com sua armadura e seus anéis presentes no inventário.

O Curios restaura os modificadores em seu tratamento normal de `EntityTickEvent.Post`; seu tratamento de login sincroniza informações, sem restaurar os atributos. A armadura é reconciliada por `LivingEntity.detectEquipmentUpdates`, dentro do ciclo completo do jogador. No servidor, `ServerPlayer.tick` e o ciclo completo chamado pela conexão não são a mesma fase. Abrir a conta somente em uma delas pode observar uma restauração parcial.

O Arcanum ainda executa `ManaBirthController.apply` no login e limita a mana pelo máximo disponível naquele momento. Capturar somente em outro listener com a mesma prioridade não garante executar antes desse limite.

## Integração implementada

- A captura ocorre no início do próprio método de login do Arcanum, antes de seu limite temporário. O evento normal de login também solicita essa preparação de forma idempotente.
- A abertura espera observar ambas as fases posteriores: evento de entidade e evento de jogador, em prioridade final.
- Enquanto aguarda, a reserva fica indisponível para gastos. As conjurações recebem mensagem de espera; doações e transferências do Ward verificam tanto o doador quanto o receptor.
- A recuperação de poções permanece pendente e é aplicada na abertura, depois da recuperação offline, respeitando o máximo final. Sair antes da conclusão salva esse crédito no mesmo registro do jogador.
- Comandos de consulta ou alteração de mana recebem falha explícita durante a preparação, permitindo repetir a operação depois, sem alterar um saldo incompleto.
- A importação inicial usa a mana nativa capturada; reconexões posteriores usam o registro da economia. A leitura nativa de NBT pelo Iron's atribui o campo diretamente, portanto sua reserva ainda está disponível antes do método de login do Arcanum.

## Teste de aceitação

`ManaLoginTimingChecks` constrói jogador real com máximo básico 100, armadura com +200 e anel com +100. Salva seu NBT com mana 400, carrega outro jogador com o mesmo UUID e verifica a sequência real: máximo 100 após carregar; 200 após a fase Curios; 400 após a atualização da armadura. A abertura deve preservar a reserva 400.

O teste repete o caso conservando o registro e removendo somente o registro do UUID aleatório do mundo de teste, para simular a primeira instalação. A saída executada deve constar em `runtime-login-timing-tests.json`; a existência deste documento, isoladamente, não representa aprovação dos testes de runtime.

Nenhum dado ou configuração do perfil de produção foi alterado para essa correção.
