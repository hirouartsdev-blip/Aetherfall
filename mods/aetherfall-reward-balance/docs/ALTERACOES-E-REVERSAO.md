# Alterações e reversão

## Entregue

- JAR independente `aetherfall_rewards`, fonte Java, scripts de reprodução e política JSON comentada.
- Classificação por ID, classe/interface, etiqueta, componentes, atributos, encantamentos e escola/nível/raridade de magias.
- Redução das novas recompensas fora e dentro de expedições; limites compartilhados 10/5/2, com até 5 menores; persistência por UUID e dimensão.
- Finalização depois de Loot Integrations/GLMs, controle de tabelas aninhadas, preenchimento de inventário e garantia Simply Swords; sorteio adicional usa gerador próprio.
- Integrações de Lootr, contratos Bountiful, comércio e compra rápida, drops tardios/telepatia, chefes Iron's, bolsas Aquamirae e presentes Born in Chaos.
- Proteção permanente das duas essências, conteúdo comum, fabricação e objetos existentes. Não há varredura de inventários.
- Registro de origem de bolsas, proteção contra reinício de orçamento, bloqueio/checksum/gravação durável e tratamento conservador de falha de escrita.
- Adaptador documentado para o projeto separado de expedições e API pública para fontes adicionais.

## O que foi feito na cópia

Foi criada uma instalação de teste dedicada local, porta 25627, modo offline, mundo plano `reward-validation`, sem estruturas e com distância curta. Foram copiados mods e configurações do perfil. Citadel 2.7.1 e Curios 9.1.4 permanecem preservados fora de `mods`, conforme autorização; mods exclusivos de cliente ficam separados do servidor de teste.

Foi criado um datapack de testes com tabelas artificiais para essências/artefatos e uma bolsa Aquamirae. O teste de presentes também usa uma etiqueta de recompensa artificial, identificada na validação. Ele serve para provar mistura, limites e transporte; não deve acompanhar o mod em jogo nem ser usado como medição de fonte natural. Regiões, jogadores de teste, baús e diários foram criados somente nesse mundo.

Nenhuma configuração de shader/recurso visual, mana ou jogador de produção é modificada. O relatório de integridade compara os arquivos de mods/configuração acompanhados na coleta. Não use os scripts de montagem do teste sobre um perfil de produção; eles são ferramentas de desenvolvimento.

## Instalação e retirada

`Instalar.ps1` exige o caminho de uma **cópia** de perfil já existente e um marcador de cópia; não possui destino padrão de produção. Feche essa cópia antes de executar. Ele copia somente o JAR e `config/aetherfall-rewards.json`, salva os arquivos anteriores com data e emite um recibo. Não remove nenhuma biblioteca duplicada. Inspecione os avisos do carregador e mantenha a versão NeoForge compatível.

`Reverter.ps1` exige o recibo criado na instalação, verifica o destino e os hashes atuais e restaura somente os arquivos envolvidos. Se outro programa modificou os arquivos instalados, a reversão recusa sobrescrever. Não apaga mundos, construções, itens ou registros de orçamento.

Para uma futura instalação manual num servidor, faça backup consistente do mundo e da pasta `config`, com servidor parado, e instale o JAR na pasta `mods`. A política vai em `config/aetherfall-rewards.json`. Não há autorização executada para instalar/reiniciar produção neste trabalho.

Ao retirar o mod, preserve `data/aetherfall-rewards.journal` de cada mundo e as marcas dos itens. Apagar o diário para “reverter” permitiria reiniciar limites quando reinstalado. Para recuperar uma falha de disco, restaure um backup consistente de mundo, Lootr e diário em conjunto; não substitua apenas o contador por um arquivo vazio. A remoção não recupera recompensas novas que já foram rejeitadas, nem deve regenerar baús antigos.

## Limites da evidência

A validação usa o servidor dedicado com os mods de conteúdo do perfil e duas identidades `ServerPlayer` criadas no teste, passando pelas APIs reais do Lootr. Não equivale a duas pessoas conectadas em clientes gráficos. A concorrência do diário é testada com solicitações simultâneas; o processamento de inventários Minecraft ocorre normalmente na thread do servidor. O estado do teste conjunto com o JAR final de portais está registrado separadamente. Consulte `reports/VALIDACAO.md` para os resultados finais, e não os logs intermediários de desenvolvimento.
