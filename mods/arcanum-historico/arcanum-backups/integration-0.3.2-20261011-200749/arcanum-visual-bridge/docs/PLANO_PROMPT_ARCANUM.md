# Continuidade do pedido principal de Arcanum

Este quadro liga o pedido em [Texto colado.txt](<C:/Users/Alan/.codex/attachments/38b8f348-010b-48c0-86ef-a10b6c78ca0d/Texto colado.txt>) e as correções enviadas depois a um projeto já iniciado. Serve para não confundir uma etapa compilada com a reformulação inteira.

## Implementado nesta linha de trabalho

- Ars Nouveau continua dono dos grimórios, glifos, custos e resolução. Os visuais consultam Iron's e Chronomancy instalados em execução; os assets desses mods não entram no JAR.
- Regras visuais semânticas para Projétil e combinações de fogo, gelo, natureza, sagrado, vazio e temporal, mais o alicerce para outras escolas. A etapa atual está sendo verificada com 19 combinações/casos de teste por execução.
- Origem própria e persistente de mana, cor e afinidade. Reserva variável; categoria sem mana não recebe magia nem evolução de mana. Os valores administrativos extremos do teste não são valores por categoria.
- 19 árvores do Passive Skill Tree com 301 nós incrementais, bônus verificados em atributos e descobertas após os níveis 3, 6 e 9. A árvore não inventa glifos que não existem no catálogo do Ars.
- Interface de teste com seleção de afinidade/cor e ferramentas administrativas de mana e espírito. O espírito Allay corrigido tem olhos, escala menor, acompanha o dono e usa um único par de asas.
- Vento sustentado por uso normal do grimório, com custo contínuo, alvo travado, esfera contra ataques externos, aliados presentes na ativação e queda lenta. Há também o canal de cura sustentada.
- Recuo de vento para criaturas e estruturas Sable e compatibilidade com colisões e movimento nativos. A esfera e o furacão existentes permanecem separados de futuras versões elementais do furacão.
- Glifo de estase temporal nativa quando Chronomancy está instalado, com custo/resolução Ars e limite finito. Isso não equivale a importar as demais magias temporais.
- Só uma barra de mana continua visível no perfil; a barra nativa de Iron's usa a opção `Never` e o Ars permanece como referência.

Ver os detalhes e limites atuais em [Como testar 0.3.1](COMO_TESTAR_0_3_1.md), [Núcleo visual](NUCLEO_VISUAL_0_3_1.md), [Talentos](TALENTOS_0_3_1.md), [Sustentação](SUSTENTACAO_0_3_1.md) e [Chronomancy](CHRONOMANCY_0_3_1.md). Só relatórios guardados com o manifesto de validação confirmam uma aprovação em Minecraft.

## Próxima implementação principal: editor de magias por propriedades reais

O editor expansivo pedido ainda **não foi construído**. Não anunciar 40 controles até que cada opção mostrada tenha efeito real e custo autoritativo do servidor. Desenvolver em incrementos verificáveis:

1. Auditar como o Ars 5.13.3 salva e resolve uma receita em grimório, faz prévia do custo e sincroniza o slot ativo. Definir uma extensão de dados por receita sem trocar o Grimório do Ars nem aceitar estatísticas confiadas pelo cliente.
2. Entregar um primeiro editor para propriedades que possam ser aplicadas de verdade ao Projétil + Fogo: variante visual, escala visual, velocidade real e custo/viabilidade com prévia. Manter colisão segura em velocidades altas e provar que o addon calcula/cobra no servidor uma vez, sem débito duplicado do Ars.
3. Adicionar opções apenas quando houver mecanismo servidor demonstrável por família. Distinguir propriedade visual de tamanho real de área, dano, duração, quantidade, direção, atração/repulsão e repetição. Mostrar indisponíveis com motivo em vez de botões sem efeito.
4. Dividir os 40 itens originais por forma compatível e liberar um grupo de cada vez, incluindo teste multiplayer; não inventar controles para autocura ou formas instantâneas.

## Demais frentes mantidas no pedido

- Ampliar formas e famílias visuais do Ars; raios elétricos, água, terra, sangue e veneno só após confirmar glifos/regras existentes ou registrar implementações próprias. Personalizações cosméticas continuam separadas do resultado mecânico.
- Futuros glifos de laser e magias sustentadas, Sopro da Vida e Concentração de Mana, com gasto por segundo e alvo/lifecycle de servidor.
- Variantes de furacão de fogo, água, gelo e eletricidade sobre a mesma física básica, adicionando efeitos coerentes uma vez, sem duplicar dano por camada. Tornados ajustáveis por tamanho, duração, intensidade, peso e fuga permanecem uma frente de balanceamento e teste.
- Expansão além dos 301 talentos: cura/suporte, invocação, precisão, crítico, condições ambientais, resistência a efeitos, classes de arma e bônus híbridos; nenhum bônus entra antes de ter atributo/efeito real e limite definido.
- Maestria por magia que progride por resultado efetivo, perfil completo, aura de mana, novas etapas visuais do Allay e integração temporal mais ampla.
- Teste dedicado de multiplayer e verificação por família/shader antes de declarar compatibilidade abrangente. O atual smoke integrado com personagens administrativos não o substitui.

Esta lista registra trabalho pendente, não cria um cronograma nem declara que os exemplos do pedido já existem. O artefato e as instruções de uso só devem avançar quando os relatórios da versão candidata passarem.
