# Correção delimitada do Furacão

## Sessão e diagnóstico

O `latest.log` lido do Minezinho identifica a sessão iniciada em 11/10/2026 às 17:17 (São Paulo) com `arcanum_visual_bridge-1.21.1-0.3.2.jar`. O servidor dessa sessão terminou às 17:29. A pasta de mods já havia recebido a 0.3.3 quando foi inspecionada; isso não comprova que essa nova versão tenha sido executada. Esta cópia partiu dos fontes integrados da 0.3.3 e não modificou o perfil.

A leitura da força anterior mostra um campo avançando aproximadamente 0,697 bloco/tick, enquanto o vento orbital ignora a velocidade desse centro. Na altura central de um humano, o cone físico tem raio aproximadamente 1,50, apesar de o raio declarado e o fogo usarem 3. Um encontro curto podia acender o alvo sem mantê-lo no vento tempo suficiente para subir.

A apresentação também caiu de cerca de 14 para 6 nuvens por tick no raio padrão. Tamanho/opacidade foram reduzidos e a subida das nuvens acelerou. Além disso, escolher um sprite aleatório permanente entre os 12 frames `big_smoke` podia selecionar um frame final já quase transparente.

## Alteração

- Atração próxima usa um halo com raio entre 1,1 e 1,3 vezes o raio do funil, com queda de força na borda. A consulta de entidades acompanha esse volume; paredes continuam bloqueando a influência.
- O arrasto recebe a velocidade do centro do campo. A implementação acrescenta aceleração limitada, ponderada por peso/resistência, e preserva a velocidade própria do alvo. A integração Sable converte esse deslocamento de blocos/tick para blocos/segundo antes de solicitar força real ao backend.
- `travelSpeed` é uma nova configuração física, padrão 0,35 bloco/tick. O teto de tempo de viagem aceita campos maiores sem voltar a acelerá-los pelo limite antigo.
- Os controles existentes de topo, permanência, arremesso, intervalo de nova captura e fuga permanecem no controller. A camada de fogo conserva seu raio anterior; o halo de atração não amplia a área de queimadura.
- Nuvens recuperam tamanho/opacidade/densidade legíveis, mantendo o orçamento global configurado. Os sprites Iron's agora animam pela idade da partícula. O corpo continua feito de nuvens irregulares, sem parede ou cone sólido.

Nenhum dado, limite, custo ou classe de mana foi alterado. Esmagar e Bastião não fazem parte deste patch.

## Receita → base Iron's → adaptação

| Receita Ars | Base verificada | Modificadores | Custo | Resultado adaptado |
| --- | --- | --- | --- | --- |
| Projétil → Furacão | `irons_spellbooks:gust`, `GustSpell`, `GustCollider`: vento direcional com impulso; `GustRenderer` é seu renderer de rajada | Área/Amplificar/Estender Tempo pertencem ao índice do Furacão; os stats são calculados nesse índice | `SpellResolver` Ars cobra a receita uma vez; na configuração do smoke anterior foram 90 mana | Campo próprio `TornadoController` + `HurricaneFlow`, crescendo/avançando e atraindo, girando, erguendo e soltando alvos por força |
| Projétil → Furacão → Incendiar | Mesma referência de vento; sprites reais `irons_spellbooks:big_smoke_0` até `big_smoke_11`, `SparkParticleOptions` e seu provider Iron's | Stats de Incendiar são lidos no seu índice; duração de queimadura vem do glifo/config Ars | Mesmo fluxo Ars; no smoke anterior foram 105 mana | O mesmo campo ganha fogo e partículas quentes; não cria uma bola de fogo nem uma segunda magia no impacto |

Não foi encontrado um equivalente direto de tornado persistente nesse catálogo Iron's. A adaptação é própria e explícita em `HurricaneSpellProfile.IRON_ADAPTATION`: `GustCollider`/`GustRenderer` são referências verificadas, não entidades/renderers nativos invocados pelo Furacão. O renderer de nuvens é `VortexCloudParticle`, com recursos Iron's reais. Não se chama `GustSpell.onCast`, não se usa sua mana e não se empilha seu dano com a receita Ars.

## Evidência desta revisão

`assemble` e **somente `HurricaneFlowTest`** passaram: 6 testes, zero falhas, erros ou pulos. Cobrem halo, transporte no referencial móvel, menor levantamento para peso maior, limite de aceleração, borda permeável e um modelo discreto aproximado de uma criatura comum.

Nesse modelo, o alvo recebeu influência por 152 ticks, alcançou aproximadamente 10,03 blocos de altura central e manteve o critério de topo por mais de 16 ticks. O modelo verifica a condição de soltura, não executa o arremesso nativo. Gravidade/atrito são aproximações; ele não substitui Minecraft, a IA, rede ou física de um veículo.

**Nenhum Minecraft foi aberto nesta rodada.** Não houve nova captura, teste em Aeronautics ou instalação por este chat. O PASS anterior do furacão de fogo com Sable valida a versão daquela execução, não este hotfix.

## Como conferir no jogo

1. Reabra o Minecraft após o integrador instalar o pacote final e confira a versão carregada no log.
2. Use Projétil → Furacão numa área aberta, com criaturas comuns no caminho e um pouco ao lado. Observe nuvens claras, atração antes do contato com o núcleo, deslocamento junto ao campo, giro e subida.
3. Compare uma criatura comum com um golem e itens/blocos soltos. O alvo pesado deve subir menos. Ao alcançar o topo, os alvos comuns devem ser arremessados; tente escapar pela borda.
4. Repita com Incendiar: deve continuar o mesmo funil, agora com fogo. Confira que o fogo não se estende ao halo externo de atração.
5. Teste uma parede entre criatura e campo, uma segunda conjuração e a expiração. Não deve haver influência através da parede ou sobra de campo após encerrar.

## Arquivos para integração seletiva

- `src/main/java/dev/arcanum/visualbridge/common/spell/HurricaneFlow.java` (novo)
- `src/main/java/dev/arcanum/visualbridge/server/HurricaneConfig.java`
- `src/main/java/dev/arcanum/visualbridge/server/HurricaneLaunchBridge.java`
- `src/main/java/dev/arcanum/visualbridge/server/HurricaneSpellProfile.java`
- `src/main/java/dev/arcanum/visualbridge/server/TornadoController.java`
- `src/main/java/dev/arcanum/visualbridge/physics/SableVortexAdapter.java`
- `src/main/java/dev/arcanum/visualbridge/client/TornadoVisuals.java`
- `src/main/java/dev/arcanum/visualbridge/client/VortexCloudParticle.java`
- `src/test/java/dev/arcanum/visualbridge/common/spell/HurricaneFlowTest.java` (novo)

O integrador deve unir esses arquivos ao snapshot atual, preservar os demais trabalhos e compilar o JAR final com sua versão própria. O JAR nesta cópia tem a versão herdada da baseline e não foi instalado.
