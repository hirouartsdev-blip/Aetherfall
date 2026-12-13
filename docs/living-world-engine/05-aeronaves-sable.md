# 05 — Aeronaves físicas com Sable e Create Aeronautics

As naves serão **construções do Create Aeronautics** (blocos reais do Create e do Aeronautics simulados pelo Sable). Não haverá entidade gigante fingindo ser nave, nem barcos feitos só de blocos decorativos.

## 1. O que a API real do Sable 2.0.6 permite (verificado no jar)

| Necessidade | API existente |
|---|---|
| Transformar blocos colocados no mundo em nave física | `SubLevelAssemblyHelper.assembleBlocks(level, origem, blocos, caixa)` e `gatherConnectedBlocks` |
| Criar uma nave vazia e colocar blocos nela | `ServerSubLevelContainer.allocateNewSubLevel`, `LevelPlot.getEmbeddedLevelAccessor().setBlock` (já usado pelo `aethergolems`) |
| Pilotar (aplicar empuxo e torque) | `RigidBodyHandle.applyImpulseAtPoint`, `applyLinearImpulse`, `applyTorqueImpulse`, `addLinearAndAngularVelocity`, `QueuedForceGroup` |
| Rodar lógica sincronizada com a física | Eventos `SablePrePhysicsTickEvent` e `SablePostPhysicsTickEvent` |
| Ler a posição e orientação | `ServerSubLevel.logicalPose()` (`Pose3d`: posição e orientação) |
| Divisão da nave ao perder blocos | Existe (`SubLevelHeatMapManager$SplitListener` e a configuração `sub_level_splitting`) |
| Explosões danificando a nave | Existe (mixins de explosão e `ExplosiveBlockCallback`) |
| Sustentação aerodinâmica de blocos | `BlockSubLevelLiftProvider` |
| Schematics com naves | `SubLevelSchematicSerializationContext` |
| Remover uma nave | `ServerSubLevelContainer.removeSubLevel` |

**Limitação central:** quando os chunks de uma nave descarregam, o Sable a move para "holding chunks" (`SubLevelHoldingChunkMap`), onde ela fica **salva e congelada**. Por isso:
- **Frota distante = dado abstrato** no nosso mod (posição, rota, tripulação, dano).
- **Nave física** só existe perto de jogadores. Quando um jogador se aproxima de onde a frota abstrata "está", a nave é **materializada a partir da planta**, com o dano acumulado aplicado.
- Nunca usaremos `addForceLoadTicket` (regra 16).

## 2. Plantas de naves

Cada classe de nave (Batedor, Corsário, Encouraçado, Capitânia) terá **plantas** escolhidas no catálogo aprovado de naves do Create Aeronautics (doc 06). A planta guarda:
- os blocos (incluindo contraptions do Create, como bearings com hélices e balões);
- as **estações de tripulação**: timão, alavanca de aceleração, posições de canhão e casa de máquinas;
- a lista de materiais para construir a nave no hangar (as civilizações também precisam **coletar recursos** para construir naves).

## 3. Tripulação e controle

Há duas formas de pilotar, e as duas são viáveis. A decisão será tomada no protótipo da Fase 7, com medição.

- **(A) Pelos controles do Aeronautics:** o NPC piloto "segura" o timão e a alavanca de aceleração (blocos `steering_wheel` e `throttle_lever` do Simulated), que acionam as hélices e queimadores. É o mais fiel, porque a nave voa pelos mesmos sistemas que a de um jogador, mas depende de detalhes internos do Aeronautics.
- **(B) Forças diretas:** o NPC piloto define um alvo, e o nosso controlador aplica empuxo e torque pelo `RigidBodyHandle`, limitado pela potência real das hélices e queimadores presentes na nave. Usa só a API pública do Sable.

**Morte da tripulação (regra 10):** o controle só funciona enquanto a estação tem um tripulante vivo.
- Sem piloto, o timão fica livre e a nave deriva e inclina.
- Sem o engenheiro, os queimadores apagam e a sustentação cai aos poucos, então a nave desce de verdade, pela física.
- Sem artilheiros, os canhões param.
- Engenheiros reparam blocos danificados se houver materiais no inventário.

## 4. Destruição

Tudo é físico:
- Tiros e explosões removem blocos.
- O Sable **divide** a nave em pedaços desconectados.
- Envelopes destruídos reduzem a sustentação.
- A nave inclina e cai por gravidade e colide com o terreno.

Fumaça e fogo são partículas por cima disso, não um substituto. **Canhões:** o pack só tem o *Mounted Potato Cannon* (veja a decisão D5).

## 5. Destroços e anti-roubo

Os destroços que caem continuam no mundo como blocos e podem ser coletados.

Opções para impedir que o jogador "roube" uma nave inteira (decisão D9):

1. **Peças-chave da facção:** o timão e o núcleo de controle das naves das civilizações quebram ao perder a tripulação ou ao serem desmontados. Sem eles, a nave não é controlável e precisa de reconstrução cara.
2. **Recuperação parcial:** blocos de naves de civilização, quando quebrados, rendem uma **fração** dos materiais (sucata), por exemplo 30%.
3. **Combinar 1 e 2** (minha recomendação).

## 6. Referências técnicas (código aberto, só para estudo)

- O [Create Aeronautics Discovery](https://github.com/Corvinoo/CreateAeronauticsDiscovery) (All Rights Reserved, código público) já gera aeronaves que **são montadas como naves físicas voando**, com mobs pilotos. Ele prova que a abordagem é viável, mas o código não pode ser copiado.
- O [Aeroship Saver](https://github.com/levisnakes/aeroship-saver) (CC BY-NC) salva e carrega naves com contraptions, que é o mesmo problema do nosso sistema de plantas. Também é só para estudo.

## Controles da nave acionados por NPC (verificação no código, 2026-12-12)

Verificado com `javap` no Simulated 1.3.3 (código MIT; os assets são "todos os direitos reservados"
e não são copiados). Ainda **não testado com a nave montada no jogo**.

- **Timão** (`simulated:steering_wheel`, `SteeringWheelBlockEntity`): o pacote que vem do cliente
  (`SteeringWheelPacket`) só confere a distância do jogador e depois chama métodos públicos do bloco:
  grava o ângulo desejado em `targetAngleToUpdate` (limitado pelo `angleInput`) e chama
  `startHolding()` / `stopHolding()`. O `tick()` do bloco tem um contador `inUse` que se esgota
  quando ninguém segura, o que já combina com a regra "saiu do timão, perde o controle".
- **Alavanca de aceleração** (`simulated:throttle_lever`, `ThrottleLeverBlockEntity`): o pacote
  `ThrottleLeverSignalPacket` também só confere a distância e chama o método público `setSignal(int)`.
- **Câmbio direcional** (`simulated:directional_gearshift`): é controlado por redstone (alavanca e
  redstone links da nave), como no Create.
- **Montagem da nave**: o Sable tem `SubLevelAssemblyHelper.assembleBlocks(level, origem, blocos, caixa)`
  e `gatherConnectedBlocks(...)`, públicos.

Conclusão: o capitão pode pilotar chamando, no servidor, os mesmos métodos que o pacote do jogador
chama, sem jogador falso e sem mexer no código do Aeronautics. A nave se move pela física dela
(hélice, queimador, velas). O que falta provar no jogo: montar a nave aprovada, acionar os controles
por código e ver a nave virar, subir, descer e parar; e a queda quando a tripulação morre.
