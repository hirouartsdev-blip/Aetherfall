# Hiro Pixie Sit + Bestiary Update - 1.21.1

## Fada sentada no ar

Arquivo alterado:

- `common/src/main/java/com/iafenvoy/iceandfire/entity/PixieEntity.java`

Mudanças:

- Fada no modo sentada não fica mais congelada no ar quando o comando é aplicado durante o voo.
- Adicionado `updateSittingLanding()`:
  - cancela navegação/IA social;
  - desativa no-clip e no-gravity herdados do modo ombro;
  - remove alvo de combate no servidor;
  - trava movimento horizontal;
  - aplica descida suave até tocar o chão;
  - ao tocar o chão, zera a velocidade.
- O `AIMoveControl` agora bloqueia qualquer movimento quando a fada está sentada e fora do ombro.
- Modo ombro continua independente e não foi transformado em pouso automático.

## Bestiário das fadas

Arquivos alterados/adicionados:

- `common/src/main/java/com/iafenvoy/iceandfire/registry/IafBestiaryPages.java`
- `common/src/main/resources/assets/iceandfire/lang/bestiary/pt_br_0/pixie_1.txt`
- `common/src/main/resources/assets/iceandfire/lang/bestiary/pt_br_0/pixie_2.txt`
- `common/src/main/resources/assets/iceandfire/lang/bestiary/en_us_0/pixie_1.txt`
- `common/src/main/resources/assets/iceandfire/lang/bestiary/en_us_0/pixie_2.txt`

Mudanças:

- A página de fadas agora não fala mais que bolo é a única forma de amizade.
- Adicionada explicação sobre domesticação por oferenda completa:
  - esmeralda;
  - diamante;
  - flor compatível com a cor da fada;
  - fruta doce.
- Adicionada explicação sobre afinidade, convivência, medo e respeito.
- Adicionada explicação de que riqueza pesada demais, como diamante/netherita em excesso, pode assustar fadas.
- Adicionadas informações sobre os modos da fada domada:
  - seguir;
  - sentar;
  - cuidar da casa;
  - ombro do dono.
- O capítulo de fadas passou de `register("pixie", 1)` para `register("pixie", 2)` para exibir a nova página.

## Observação

Atualizei os textos em `pt_br` e `en_us`. Outras traduções ainda podem mostrar o texto antigo caso o jogador use outro idioma.
