# Fireball original do Iron's — entrega para integração

## Escopo

Branch isolada: `compat-native-irons-fireball`. Base preservada: `3e9a8dc`, cópia de leitura do core 0.4.0, com hashes em `NATIVE_FIREBALL_BASELINE.json`.

Esta entrega adapta **`irons_spellbooks:fireball`**, lançada pelos grimórios já existentes do Iron's. Não substitui seu registro, sua entidade `MAGIC_FIREBALL`, nem os IDs próprios aprovados de Arcanum. Não deve ser instalada diretamente: o integrador deve incorporar os arquivos abaixo ao core e gerar uma versão conjunta.

Dependência de integração: backend congelado **1.3**, fornecido separadamente pelo seu responsável. A cópia `tuning/**` usada para compilar esta revisão não faz parte da entrega.

## Comportamento implementado

- Grimório: congela livro, revisão, nível e parâmetros `size`, `speed`, `range` no início; valida novamente antes de executar. Trocar o grimório ou alterar sua revisão durante a carga cancela esta conjuração.
- A tentativa de conjuração, carga, evento `SpellOnCastEvent`, débito, som, cooldown e pacotes continuam usando as operações originais do Iron's. Não há executor copiado, segunda cobrança, alteração do custo da magia singleton nem contexto de custo Arcanum neste caminho.
- O escopo de parâmetros abre apenas na chamada original de `onCast`, depois do débito nativo. Reentrada de `castSpell` durante a confirmação não executa uma segunda operação original.
- Tamanho: multiplica o modelo nativo, dimensões da entidade, margem nativa de colisão contra criaturas e raio original de explosão. O dano base continua sendo calculado pelo Iron's.
- Velocidade: multiplica o getter original de velocidade antes do lançamento. Homing e movimento permanecem nativos.
- Alcance: orçamento de distância real `345 × range`, com recorte do último segmento após homing. Um watchdog permite completar o alcance com velocidade menor. Terminar o orçamento remove o projétil sem criar um impacto extra. A contagem também atua no cliente, seguindo o estilo da expiração nativa.
- Origem: desloca somente a Fireball ajustada 0,35 bloco abaixo da posição original, preservando a direção da mira.
- Os parâmetros são sincronizados por campos da entidade e persistidos em NBT com chave própria. Não acrescentam dados ao fluxo de spawn usado pelo módulo de cor.
- Pergaminhos, armas, criaturas e Fireballs sem parâmetros seguem a operação original. O pergaminho não recebe os parâmetros do livro equipado.
- Sable e Create Aeronautics não são referenciados nem exigidos por esta fatia. Cor pessoal vem da entrega separada do responsável por cor; este pacote não define RGB nem muda seus arquivos.

**Destruição e fogo em blocos seguem as configurações nativas do Iron's.** A explosão não recebeu uma nova regra de destruição nesta revisão.

## Arquivos alterados

Novos fontes, relativos a `src/main/java/dev/arcanum/irons/nativefireball/`:

1. `NativeFireballBridge.java` — metadados transitórios, escopo pós-débito e limpeza.
2. `NativeFireballTuningCarrier.java` — contrato de dados da entidade original.
3. `NativeFireballData.java` — campos sincronizados, validação e orçamento de viagem.
4. `mixin/NativeSpellLifecycleMixin.java` — preparação, validação, operação nativa única e encerramento.
5. `mixin/NativeFireballSpawnMixin.java` — captura do projétil original e parâmetros antes do lançamento.
6. `mixin/NativeMagicFireballMixin.java` — velocidade, dimensões e snapshot imutável.
7. `mixin/NativeFireballMotionMixin.java` — alcance, colisão e NBT.
8. `mixin/NativeFireballSizeRendererMixin.java` — escala única do modelo original, somente no cliente.

Recursos:

- Novo `src/main/resources/arcanum.native-fireball.mixins.json`, com a entrada do renderer em `client`.
- **Um hunk** em `src/main/resources/META-INF/neoforge.mods.toml`, adicionando `[[mixins]] config="arcanum.native-fireball.mixins.json"`. Mesclar esse hunk; preservar os demais metadados e configurações de outros responsáveis.

Documentação desta entrega: este arquivo, o baseline e o resultado de compilação. Nenhuma mudança em registros, comandos, traduções, arquivos de cor, progressão ou perfil Minezinho integra este pacote.

## Integração

1. Integrar primeiro o backend 1.3 do seu responsável e seu registro de componentes/rede já existente no core.
2. Copiar somente os oito fontes próprios, o novo JSON e mesclar o hunk TOML. Manter o módulo de cor como uma entrega independente.
3. O editor deve selecionar a entrada **nativa** `irons_spellbooks:fireball`. Seus parâmetros são distintos de `arcanum:fireball`; não migrar nem juntar automaticamente os dois IDs.
4. Para comprovar o piloto, colocar a magia original em um grimório existente do Iron's e equipá-lo no slot nativo de grimório. O comando de teste e a interface são responsabilidade do integrador.
5. Compilar o core conjunto e validar a aplicação dos mixins no Minecraft antes de liberar um JAR para jogo.

## Verificação realizada e limites

A primeira compilação de sete fontes e recursos passou em **31 segundos**, com `assemble --offline`. A compilação final com o renderer e a margem de colisão está registrada em `NATIVE_FIREBALL_BUILD.txt`.

Foi realizada revisão dos fontes locais do Iron's e dos descritores/variáveis locais do JAR instalado 3.16.3. O pacote de dependências de compilação contém Iron's, Iron's Lib, Curios, GeckoLib e Player Animation; **não contém Sable nem Create Aeronautics**. Isso comprova que esta fatia compila sem os dois mods opcionais.

Nesta rodada **não foram executados testes automatizados, cliente, servidor Minecraft ou capturas**. Compilação e inspeção de código não comprovam bootstrap dos mixins, aparência, sincronização multiplayer nem interação com outros mods em execução.

O desbloqueio exclusivamente pela árvore PST e o bloqueio de compras da classe sem mana não foram implementados por este pacote; pertencem à frente de progressão. Não considerar essa parte pronta porque um grimório contém a magia. Canalização de vento, escudo e furacão pertencem às entregas separadas de mecânicas; esta revisão não afirma concluí-los.

## Roteiro de teste manual, após integração

Usar um mundo de teste, registrar a mana antes/depois e verificar as configurações nativas de destruição:

1. **Fireball original:** inserir `irons_spellbooks:fireball` em um livro Iron existente, equipar e conjurar com valores 1/1/1. Confirmar carga, som, entidade original, um único débito e um único impacto.
2. **Tamanho:** comparar 0,5, 1 e 2. Confirmar modelo, margem contra criaturas e raio de explosão coerentes; dano base mantém o nível/configuração Iron.
3. **Velocidade e alcance:** comparar o mesmo alcance com velocidades 0,5 e 2 em terreno aberto. Ambos devem completar o orçamento de distância; no fim do alcance, não deve surgir uma explosão artificial. Confirmar que paredes e alvos dentro do último segmento ainda recebem o impacto nativo.
4. **Cancelamento e revisão:** cancelar durante a carga; repetir trocando o livro ou editando seus parâmetros antes do término. Não deve surgir um projétil ajustado nem débito de término após a invalidação.
5. **Pergaminho:** manter o livro com parâmetros diferentes de 1 e conjurar a Fireball de um pergaminho. Confirmar velocidade, tamanho, alcance e consumo nativos do pergaminho.
6. **Multiplayer:** observar o mesmo projétil por outro jogador; conferir tamanho e cor quando o módulo de cor estiver integrado. Reconectar e testar outra conjuração para confirmar limpeza de estado.
7. **Mods opcionais ausentes:** repetir lançamento, colisão e cancelamento sem Sable/Aeronautics. A presença desses mods não é necessária para esta Fireball.

O perfil Minezinho não foi alterado por esta revisão.
