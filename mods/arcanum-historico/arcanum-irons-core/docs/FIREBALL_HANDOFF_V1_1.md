# Piloto Fireball própria — Arcanum / Iron's

## Escopo e integração

Esta revisão entrega somente `src/main/java/dev/arcanum/irons/spells/**` (9 fontes).
O backend `tuning/**` copiado nesta revisão é dependência de compilação: integrar a entrega congelada do responsável pelo backend, não esta cópia.
Esta revisão final requer backend **1.1.1**, com `TuningService.rejectEffect(player, snapshot)`.
O JAR desta revisão é uma biblioteca de verificação, **não um mod instalável**. O módulo central `arcanum-irons-core` fornece bootstrap, grimório, comandos, editor e metadados.

Registros no construtor central, uma vez:

- `ArcanumEntities.register(modBus)`
- `ArcanumSpellRegistry.register(modBus)`
- `TuningBackend.register(modBus)` (entrega separada)
- Apenas no cliente: `ArcanumSpellClient.register(modBus)`

Magia: `arcanum:fireball`; entidade: `arcanum:fireball_projectile`. A Fireball nativa Iron permanece registrada com sua identidade original.
O ícone derivado pelo método final Iron é resolvido pelo alias de runtime pertencente ao módulo central; modelo/texturas/partículas/som do projétil usam recursos do Iron instalado. Não registrar novamente sua model layer.

## Comportamento

- Preparação `LONG` nativa, padrão 40 ticks, respeitando configuração/atributos Iron. Partículas de fogo e fumaça crescem diante do conjurador; nenhuma entidade ou dano durante a preparação. Carga e projétil usam a mesma origem, 0.35 bloco abaixo dos olhos e um bloco adiante na direção da mira, na altura aproximada dos ombros/mãos.
- Segundo comando de conjuração durante o preparo usa o cancelamento nativo, antes de criar novo snapshot.
- Snapshot de livro, magia, nível e size/speed/range é congelado no servidor no início. Cotação e execução recebem o mesmo snapshot. O backend valida livro, revisão, estado nativo e saldo no término.
- A execução pelo grimório usa exclusivamente `TuningService.executeNativeCast`; uma postagem de `SpellOnCastEvent` e uma chamada de débito nativo, sem segunda conta de mana ou fórmula de preço no spell.
- Tamanho: modelo, hitbox de entidade e raio de impacto multiplicados pelo size. Dano base permanece configurado pelo Iron.
- Velocidade: velocidade base 1.15 bloco/tick multiplicada pelo speed.
- Alcance: distância percorrida máxima de 345 blocos multiplicada pelo range; não reduzido quando se diminui speed. O último segmento de colisão é recortado ao orçamento restante. Expira sem explosão ao terminar o alcance.
- Impacto em criatura/bloco causa uma explosão visual e dano de área por `DamageSources.applyDamage`, com escola/damage source próprios, proteção de aliados e linha de visão.
- Não cria fogo nem destrói blocos nesta fatia. Não carrega chunks para prolongar voo. Antimagia remove o projétil sem explosão.
- Replay/reentrada não pode aplicar uma segunda cobrança ou um segundo projétil. Chamadas diretas de término durante o preparo são rejeitadas.

## Arquivos próprios

1. `spells/ArcanumFireballSpell.java` — ponte da conjuração nativa ao snapshot/efeito.
2. `spells/FireballCastController.java` — estado transitório de confirmação/replay/cancelamento.
3. `spells/FireballPreparation.java` — carga visual crescente.
4. `spells/FireballMotion.java` — alcance por distância e duração suficiente para o percurso.
5. `spells/ArcanumFireballEntity.java` — movimento, colisão, impacto e sincronização.
6. `spells/ArcanumEntities.java` — registro da entidade transitória sem persistência/summon.
7. `spells/ArcanumSpellRegistry.java` — registro próprio na registry Iron.
8. `spells/client/ArcanumFireballRenderer.java` — modelo/texturas nativos com escala correta.
9. `spells/client/ArcanumSpellClient.java` — registro do renderer apenas no cliente.

## Verificação realizada

- `assemble --offline`, NeoForge 21.1.257, Java 21, Iron's 1.21.1-3.16.3: PASSOU, primeiro build 42 segundos, revisão final 28 segundos.
- Revisão backend 1.1.1 com rejectEffect: recompilação PASSOU em 16 segundos; compilação final da origem comum PASSOU em 12 segundos.
- Revisão de APIs contra JAR real 3.16.3 e fontes locais: configuração própria usa SpellRegistry/getDefaultConfig; anotação obsoleta AutoSpellConfig é dispensável.
- Compilação foi feita com dependências Iron/Curios/Geckolib/IronLib/player-animation, sem Ars, Sable ou Create Aeronautics.
- Nenhum teste automatizado novo, cliente, servidor Minecraft ou alteração do perfil Minezinho nesta rodada.

## Limitações conhecidas

- Crescimento na preparação é composto por partículas; não há modelo sólido da bola durante a carga.
- Colisão com terreno usa o segmento central; size amplia hitbox/contato com entidades e área do impacto, não o raio de colisão com paredes.
- O caminho nativo cobra mana antes de adicionar a entidade. Se outro mod cancelar `addFreshEntity`, a conclusão é rejeitada e o backend 1.1.1 suprime recarga/confirmação cliente. Esta revisão não introduz reembolso.
- `ChangeManaEvent` nativo pode modificar/cancelar o débito. O backend 1.1.1 exige o saldo solicitado antes de aplicar o efeito; alterações parciais impostas por outro mod não podem ser revertidas atomicamente pela API Iron. Não se afirma que outros mods não alterem o saldo.
- Esta fatia não implementa maestria, compras/progressão, conversão completa Ars, furacão, esmagar, canalização ou escudo. Os trabalhos Ars anteriores permanecem separados.
- Comportamento visual, multiplayer, colisão e alcance ainda não verificados dentro do jogo.

## Roteiro manual após a integração central

Em uma instalação de teste autorizada pelo responsável, usar `/arcanum testar fireball`, equipar o grimório na posição spellbook do Curios e selecionar a própria Fireball na roda Iron.

1. Conjurar com parâmetros 1/1/1: verificar carga crescente, lançamento ao término, um impacto, mana/recarga nativas.
2. Conjurar e repetir a tecla antes do término: carga desaparece, sem projétil, dano ou cobrança de término.
3. Abrir editor, alterar separadamente size, speed e range; salvar. Comparar tamanho/área, tempo de voo e distância de expiração em terreno carregado.
4. Comparar speed baixo/alto mantendo range fixo: alcançar a mesma distância, em tempos distintos.
5. Trocar/remover o grimório durante preparo ou ficar sem mana antes do término: nenhum projétil.
6. Atingir criatura, parede, aliado e alvo atrás da parede: conferir dano/linha de visão e ausência de alteração no terreno.
7. Testar antimagia e dois jogadores no servidor. Repetir em instalação sem Ars/Sable/Aeronautics.

Os passos acima são roteiro proposto, não resultados de teste já executado.
