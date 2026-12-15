# Validação — 0.2.2

A pedido de Alan, a revisão atual foi compilada e instalada no Minezinho em 10/10/2026 às 17:28, sem aguardar novas rodadas longas. O JAR instalado e o compilado têm o mesmo SHA256: `75F4D2FDD7F32F37F001AAB830F0F0E148A446E185B4A8B5E8A6830E400F9736`.

## Mudança

O contato real sob os pés continua determinando qual corpo Sable sustenta o conjurador. A reação do vento a bordo passa a ser aplicada no centro de massa desse corpo, na direção oposta à mira. Não há correção de orientação, nivelamento, amortecimento angular novo, alteração de gravidade ou atribuição direta de velocidade. Pressão externa conserva seu ponto de colisão real e pode provocar rotação.

## Evidência e limites

- Compilação e os 14 testes de interpretação de glifos aprovados.
- A rodada completa de 10/10/2026 às **20:27** terminou com **PASS**, sem falhas. O mesmo JAR instalado foi testado; seu hash permanece o registrado acima.
- A bordo, com conjurador fora do centro e contato real confirmado, a velocidade Z variou até **−27,294** unidades simuladas. A inclinação começou e terminou em **15°**, com variação de orientação e de velocidade angular **zero**. A inclinação foi configurada uma única vez antes da conjuração; não houve correção durante o vento.
- Fora do convés, a pressão externa produziu variação de velocidade Z de até **+4,475**. Esse caso também produziu rotação legítima pelo ponto de aplicação no casco; a propulsão a bordo não acrescenta esse torque.
- Criaturas foram empurradas sem dano adicional. Botão direito, débito de mana, encerramento, esgotamento e bloqueio de reinício até soltar também passaram. O débito registrado por tick é distinto do saldo da barra, que inclui regeneração normal do Ars.
- As duas estruturas temporárias foram removidas pelo container Sable e o Minecraft salvou/encerrou com **código 0**. Isso não substitui um teste de salvar/reabrir uma aeronave persistente, vários conjuradores ou todos os projetos de barcos.

As rodadas anteriores retornaram `FAIL` porque a transição por teleporte deixou contexto de apoio/movimento do Sable no jogador da fixture. Uma delas também ficou presa no encerramento. A preparação dos cenários de teste foi corrigida nos dois lados, sem alterar a física de produção. Esses registros permanecem como histórico: [primeira rodada](validation/0.2.2/wind/wind-smoke-report.json) e [primeira rodada inclinada](validation/0.2.2/wind-tilt/wind-smoke-report.json). A rodada final aprovou também o caso externo e o encerramento.

[Relatório final](validation/0.2.2/wind-tilt-final/wind-smoke-report.json), [log final](validation/0.2.2/wind-tilt-final/launch.log), [instalação](INSTALACAO_MINEZINHO.json). Backup da 0.2.1: `C:/Users/Alan/curseforge/minecraft/Instances/Minezinho/arcanum-backups/20261010-172820-698`.

## Teste do usuário

Reabra o Minezinho. Selecione **Toque → Repulsão**, fique de pé no barco com voo criativo desligado e segure o botão direito mirando para trás. Observe propulsão para a frente; solte para encerrar. Repita fora do barco apontando para o casco. Uma inclinação ou rotação já existente deve continuar sujeita à física normal.

## Ice and Fire

As otimizações e correções de ecologia estão na cópia `ice-and-fire-optimized`, preservando o PORT original. O teste inicial confirmou limite de 24 blocos, dano próximo, bloqueio por parede e aproximação da IA; falhou na apresentação/continuidade do sopro. A origem na boca animada foi implementada na retomada e está em teste. **O Ice modificado e suas dependências ainda não foram instalados no Minezinho.**
