# Furacão no Arcanum 0.3.0

Use um grimório Ars de aprendiz ou arquimago e selecione **Projétil → Furacão**. O glifo é tier 2 e custa 80 de mana antes da forma de conjuração e dos aprimoramentos. Também aceita as formas Toque e Si Mesmo; a conjuração usa a ação normal do Ars. O campo de Projétil começa pequeno à frente do conjurador e cresce enquanto avança, sem depender de colisão para afetar criaturas próximas.

O vento é formado somente por partículas brancas que giram, sobem e deformam seu volume. Nenhum cone, casca ou funil sólido é desenhado. Densidade e orçamento de partículas são cosméticos e configuráveis no cliente.

Criaturas, itens soltos (inclusive blocos) e blocos em queda recebem aceleração limitada em direção a uma órbita. Sobem em espiral sem congelar no eixo. A contenção enfraquece progressivamente na parte superior; ao permanecer perto do topo por um breve intervalo, o alvo recebe uma força de saída enquanto o furacão ainda está ativo. Uma proteção curta impede que o mesmo campo o recapture imediatamente. O término natural também libera alvos que ainda estejam na parte superior. Encerrar por morte, logout, mudança de dimensão ou descarregamento não aplica arremesso. A magia não remove blocos do terreno, não teleporta vítimas, não fixa sua velocidade e não expulsa passageiros de assentos.

Minecraft não fornece massa para criaturas: o peso efetivo usa volume corporal e resistência ao empurrão. Itens consideram quantidade e material; madeira pesa menos que metal. Aeronaves e blocos montados pelo Sable usam a massa e a inércia reais do próprio motor. Um corpo pesado pode resistir à sustentação. O vento não nivela nem escreve a orientação de uma aeronave.

A atração é forte no interior e enfraquece no quinto externo do volume. Um impulso contrário suficiente pode atravessar essa borda. Paredes bloqueiam influência, e nenhum campo mantém chunks carregados.

## Tamanho, duração e maestria

AdE aumenta raio e altura. Amplificar aumenta força e um pouco de altura. Atenuar reduz força. Estender Tempo aumenta duração. A receita continua no Ars, que cobra seus glifos uma única vez. Não há segundo débito pelo controlador.

| Maestria | Raio máximo | Altura máxima | Potência máxima | Duração máxima |
| --- | --- | --- | --- | --- |
| 1–4 | 6 | 16 | 2 | 15 s |
| 5–8 | 9 | 22 | 2,5 | 25 s |
| 9–12 | 12 | 28 | 3 | 40 s |
| 13–16 | 18 | 38 | 3,5 | 60 s |
| 17–20 | 24 | 48 | 4 | 120 s |

Esses são limites desbloqueados, sem aumento automático de cada magia. A configuração e os glifos escolhidos definem o resultado dentro deles. Uma receita que ultrapassa sua maestria é recusada no evento Ars anterior à conjuração e ao débito; o jogador recebe o nível exigido.

`/arcanum hurricane` mostra a experiência e o nível. Um alvo precisa sofrer influência por dois segundos e se deslocar pelo menos dois blocos para produzir experiência. Há no máximo oito créditos por conjuração; o mesmo alvo não concede novo crédito durante cinco minutos. Itens não geram experiência. Vítimas e corpos Sable usam UUID persistente. Nível e proteção contra repetição são salvos no mundo, sobrevivem à morte e são separados por jogador. Para testes administrativos, `/arcanum hurricane mastery 20` exige permissão de operador.

O servidor configura dimensões base, incrementos dos glifos, atração, rotação, sustentação, capacidade de peso, força Sable e limites de trabalho em `config/arcanum-hurricane-server.toml`. A mesma configuração agora limita pulsos de fogo e tentativas de incêndio em trilha. Configuração por mundo, quando existente, tem precedência. Os dados individuais ficam em `data/arcanum_hurricane_mastery.dat` no mundo.

## Continuidade dos prompts

Talentos nativos de força e duração do vento participam dos parâmetros reais do Furacão, preservando os limites da maestria e a cobrança Ars. Furacão de Brasa usa o mesmo campo: o glifo Incendiar acrescenta pulsos de queima às criaturas e tentativas limitadas de fogo normal sobre madeira, respeitando `mobGriefing` e claims. Um projétil Ars de Incendiar pode transformar uma vez um campo de vento já ativo. Água, gelo e eletricidade ainda não têm reação mecânica neste campo; sem regra explícita, continuam efeitos separados. O contrato `HurricaneParameters` fornece parâmetros reutilizáveis pelo futuro editor. O núcleo físico é compartilhado entre criaturas, objetos soltos e Sable. Origem, espírito de mana e primeiros talentos estão documentados em `MANA_E_TALENTOS.md`; o roteiro completo permanece em `EXPANSAO_ARCANUM.md`.

Veja [Mecânicas de magia](MECANICAS_DE_MAGIA.md) para o contrato de composição, janela de Esmagar, limites de Fogo e passos manuais de validação. Os novos comportamentos ainda precisam de teste dentro do jogo.
