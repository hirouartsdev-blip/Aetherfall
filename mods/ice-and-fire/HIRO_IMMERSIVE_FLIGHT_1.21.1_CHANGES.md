# Hiro Immersive Flight - 1.21.1 Port

## Arquivo alterado

- `common/src/main/java/com/iafenvoy/iceandfire/entity/DragonBaseEntity.java`

## Mudanças feitas

1. O modo de glide do dragão montado agora só ativa quando:
   - o controle por pitch do mouse está liberado;
   - o jogador está sprintando;
   - o jogador está pressionando movimento para frente.

2. Adicionado voo estilo elytra/pássaro:
   - olhar para baixo entra em mergulho e converte altitude em velocidade;
   - olhar para cima converte velocidade acumulada em subida;
   - puxar muito para cima sem velocidade suficiente causa perda de sustentação.

3. Adicionado cálculo de impulso de mergulho:
   - `diveFactor` aumenta conforme o jogador olha para baixo;
   - o dragão ganha bônus de velocidade ao cair/mergulhar;
   - esse bônus é guardado em `glidingSpeedBonus`.

4. Adicionado cálculo de subida:
   - `climbFactor` aumenta conforme o jogador olha para cima;
   - subir consome parte do bônus de velocidade;
   - isso impede subida infinita sem embalo.

5. Adicionado auxílio de batida de asas:
   - segurar o controle de subir durante o glide ajuda o dragão a ganhar sustentação;
   - a batida de asas consome impulso;
   - serve como recuperação quando o dragão está lento.

6. Adicionada correção de velocidade pós-movimento:
   - depois do `updateVelocity` e do `move`, o código aplica força extra para mergulho, subida e batida de asas;
   - a direção horizontal usa o olhar do jogador com `rider.getRotationVec(1.0F)`.

7. Ajustado damping do impulso:
   - durante glide, o impulso decai devagar;
   - fora do glide, o impulso decai mais rápido para evitar bônus sobrando no voo normal.

## Observação de build

Não foi possível gerar o `.jar` neste ambiente porque o Gradle Wrapper tentou baixar `gradle-8.14-bin.zip` em `services.gradle.org`, mas o ambiente não tem acesso externo.

Comando para compilar localmente:

```bat
.\gradlew build -x test
```

O jar deve sair em:

```txt
common/build/libs/
fabric/build/libs/
neoforge/build/libs/
```
