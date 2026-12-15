# Hiro Event Tuning 1.21.1

## Ajustes desta rodada

- Corrigido o balanceamento dos raids de dragões jovens em ovelhas: agora o evento ficou menos raro, como solicitado.
- Reduzido o cooldown local do evento de ovelha de cerca de 40 minutos para cerca de 24 minutos por área.
- Adicionado flyby ambiente ocasional: dragões podem só passar voando e ir embora, sem atacar, se ninguém mexer com eles.
- Altura de flyby/migração ajustada para não forçar todos os dragões a voarem alto demais o tempo todo.
- Bandos continuam preferindo altitude mais alta para reduzir colisão e travamento, mas sem desaparecerem sempre da visão do jogador.
- Raids de ovelha começam em altura mais moderada e miram uma aproximação aérea menos exagerada.
- A posição visual da ovelha carregada voltou para o anchor baixo/original, que ficava melhor.
- Adicionado anti-enterro na presa carregada: se o anchor cair dentro de bloco/terreno, só a posição da presa é empurrada para cima até ficar livre.
- Mantido o comportamento de falha: se o dragão jovem falhar ao pegar a ovelha ou ficar tempo demais rondando, ele vai embora.

## Arquivos alterados

- `common/src/main/java/com/iafenvoy/iceandfire/entity/DragonBaseEntity.java`
- `common/src/main/java/com/iafenvoy/iceandfire/entity/ai/HiroDragonEcologyManager.java`
