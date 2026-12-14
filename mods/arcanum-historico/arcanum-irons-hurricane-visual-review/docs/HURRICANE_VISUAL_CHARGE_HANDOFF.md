# Furacão: handoff visual de carga

## Escopo

Este delta contém somente apresentação no cliente. A conjuração, o débito de mana, a força, a captura e a entidade de campo continuam sob controle da mecânica e do servidor.

A carga recebe os estados `PREPARING`, `READY`, `RELEASED` e `CANCELLED`. Ela desenha um redemoinho compacto junto à mão, cresce até ficar pronto e permanece saturado enquanto espera a soltura. A tela não cria um campo durante a carga. Em `RELEASED`, o sinal acompanha a chegada do `HurricaneFieldEntity` indicado pelo servidor e então desaparece; em cancelamento, dissolve sem lançar.

Os eventos de alvo são consumidos apenas quando o servidor confirma `CAPTURED`, `RELEASED_TARGET`, `ESCAPED_EDGE` ou `STOPPED_CAPTURE`. O primeiro mantém pequenas faixas de vento orbitando o alvo; `RELEASED_TARGET` sobe com a ejeção, `ESCAPED_EDGE` sai pela borda e `STOPPED_CAPTURE` dissolve a marca sem sugerir um lançamento. `fieldUUID`, `targetUUID`, dimensão e sequência evitam atribuir o evento a entidades recicladas ou reabrir um marcador encerrado.

## Recursos e renderização

- Usa os frames `irons_spellbooks:textures/particle/big_smoke_0..11.png` já carregados pelo renderer do campo através do `ResourceManager` do Minecraft. Se os frames do Iron’s não estiverem disponíveis, o renderer existente fornece fumaça neutra do Minecraft.
- Usa `SparkParticleOptions` do Iron’s como acento do Furacão de Fogo durante a carga; a silhueta principal continua sendo fumaça espiralada, sem projétil ou esfera de fogo.
- Não copia nem empacota recursos do Iron’s.
- As faixas usam `RenderType.entityTranslucent`, teste de profundidade normal e iluminação do renderer. O corpo não depende da quantidade global de partículas; as faíscas são apenas complementares.
- Os eventos de carga e captura são estados visuais autorizados pelo servidor. A animação não aplica força, dano ou seleção de alvos.

## Arquivos deste delta

- `src/main/java/dev/arcanum/irons/hurricane/client/HurricaneChargeVisuals.java` — guarda estado visual por sessão e desenha a carga, captura, fuga e ejeção.
- `src/main/java/dev/arcanum/irons/hurricane/client/HurricaneFieldRenderer.java` — expõe ao pacote cliente a mesma lista de texturas runtime usada pelo corpo do campo.
- `src/main/java/dev/arcanum/irons/hurricane/client/HurricaneVisualClient.java` — liga os consumidores cliente dos payloads e registra os eventos de renderização.

## Validação e limites

Esta branch é uma revisão isolada baseada no snapshot 0.4.5. Não compilei, não executei testes automatizados e não abri o Minecraft, conforme o limite desta frente visual. Não houve instalação ou alteração do perfil Minezinho. A coordenação ainda precisa integrar o commit mecânico antes do build final.

O sinal de carga expira se não recebe keepalive por 90 ticks; o emissor do estado usa keepalive a cada 30 ticks. O renderizador limita a carga a 8 sessões próximas e o feedback de alvos a 48 alvos próximos; mantém até 512 estados de alvo. A ejeção/fuga só aparece quando chega o evento correspondente do servidor.

## Roteiro visual após a integração

1. Conjure `arcanum:hurricane` e `arcanum:fire_hurricane` segurando por mais de 12 ticks. Observe o redemoinho pequeno na mão crescer e permanecer pronto enquanto o botão continua pressionado.
2. Solte. Deve aparecer um único Furacão viajante e crescente; a indicação na mão deve sumir quando a entidade correspondente chegar.
3. Cancele uma carga antes de soltar ou interrompa-a por morte/troca de grimório. A indicação deve se dissolver e nenhum campo deve nascer.
4. Dentro do campo, observe as pequenas faixas orbitais somente nas criaturas confirmadas pelo servidor. Compare a dissipação quando uma criatura escapa pela borda e quando é lançada do topo.
5. Repita a variante de fogo com Iris/BSL e partículas no mínimo. O corpo deve continuar legível; as faíscas podem variar com as opções de partículas.
