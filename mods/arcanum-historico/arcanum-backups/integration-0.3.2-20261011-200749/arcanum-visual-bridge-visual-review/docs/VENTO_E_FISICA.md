# Vento e física — versão 0.2.2 validada

Segure o **botão direito** com **Toque → Repulsão** selecionado no grimório do Ars para manter um sopro de vento. Solte para encerrar. O vento consome mana, empurra criaturas e pode mover embarcações do Sable. Outras receitas continuam usando a conjuração original do Ars.

**A 0.2.2 está instalada no Minezinho e passou no teste completo**, incluindo convés inclinado, pressão externa, criaturas, mana, esgotamento e encerramento com código 0. Ela aplica a reação no centro de massa para propulsão sem torque adicional. [Relatório final](validation/0.2.2/wind-tilt-final/wind-smoke-report.json) e [histórico das rodadas anteriores](VALIDACAO_0_2_2.md).

## Usar o canal

1. Abra um mundo com Ars Nouveau e Arcanum Visual Bridge.
2. Crie **Toque → Repulsão** e selecione essa receita no grimório. A tradução portuguesa do glifo é **Repulsão**; em inglês, **Gust**. O identificador real é `ars_nouveau:glyph_gust`.
3. Mantenha o grimório na mão e segure o **botão direito**. O braço permanece estendido e faixas de vento com névoa acompanham a mira.
4. Solte para terminar. Se a mana acabar ou o livro/magia mudar, o servidor encerra o canal. Depois de uma recusa ou esgotamento, solte o botão antes de tentar novamente.

O canal usa a ação normal **Usar item** do Minecraft, inclusive se remapeada. Ao abrir uma tela, a entrada é interrompida.

O canal exige **Toque → Repulsão**, seguido dos modificadores Amplificar, Atenuar, AdE (Área de Efeito) e Perfurar compatíveis. Projétil, Dano, Incendiar, uma segunda Repulsão ou outros efeitos/modificadores seguem o uso original do Ars. O canal não extrai blocos como o Gust original.

## A bordo e fora da embarcação

**A bordo:** fique de pé sobre uma superfície sólida da embarcação Sable. Desligue o voo criativo e não ocupe um assento. Apontar o sopro para a direita aplica força de reação para a esquerda no corpo que sustenta seus pés. O adaptador verifica contato real com o convés; estar próximo da embarcação ou passar acima dela não basta.

A correção 0.2.2 mantém o contato como condição de autorização, mas aplica a propulsão no **centro de massa real**, seguindo a direção oposta à mira. Ela não zera rotação, não trava orientação e não altera gravidade, colisão ou flutuação. Estruturas pesadas respondem mais lentamente à mesma força. No teste com apoio fora do centro, a inclinação permaneceu em **15°**, com variação de orientação e velocidade angular **zero**. A inclinação inicial foi preparada uma única vez antes da conjuração; nenhuma rotina nivelou o convés durante o vento.

**Fora da embarcação:** mire em uma superfície do casco dentro do cone de vento. A pressão atua na direção do sopro e empurra o corpo para longe do conjurador. O adaptador procura colisões reais e considera obstáculos entre a origem e a superfície. O corpo sob seus pés é tratado como apoio, evitando aplicar nele também a pressão direta do mesmo sopro.

**Criaturas:** entidades vivas dentro do cone recebem um empurrão pelo movimento nativo do Minecraft, respeitando alcance, direção e linha de visão. O conjurador é excluído. O canal atual não causa dano adicional. Criaturas que estejam como passageiras são excluídas desta aplicação inicial.

Soltar o botão remove a força continuada. A embarcação e as criaturas ainda podem conservar o movimento adquirido; isso depende da física, do atrito e de suas próprias regras de movimento.

## Mana e modificadores

O consumo usa a capacidade de mana original do Ars, inclusive no modo criativo. Antes de iniciar, a receita passa pelo validador e pelo evento de conjuração do Ars. Durante o canal, o servidor debita uma parcela de mana por tick antes de aplicar o vento.

Com os padrões da configuração:

```text
mana por segundo = máximo(5, custo de resolução da magia selecionada × 0,25)
mana por tick = mana por segundo ÷ 20
```

O custo de resolução inclui os descontos e o cálculo oferecido pelo Ars no início do canal. Por exemplo, uma receita cujo custo calculado seja 25 consome 25 de mana por segundo, em parcelas de 1,25 por tick. A regeneração normal de mana pode ocorrer ao mesmo tempo; o valor da barra mostra o saldo entre consumo e regeneração.

Os modificadores são lidos apenas quando pertencem ao glifo **Repulsão** utilizado pelo canal. Um Amplificar ligado a outro efeito não aumenta o vento.

| Modificador | Alteração do canal | Limite atual |
| --- | --- | --- |
| Amplificar (`glyph_amplify`) | Soma 0,5 ao multiplicador de força por ocorrência | Multiplicador entre 0,25 e 3 |
| Atenuar (`glyph_dampen`) | Subtrai 0,5 do multiplicador de força por ocorrência | Multiplicador entre 0,25 e 3 |
| AdE / Área de Efeito (`glyph_aoe`) | Soma 0,6 bloco ao raio final por ocorrência | Raio entre 0,25 e 6 blocos |
| Perfurar (`glyph_pierce`) | Soma 2 blocos de alcance por ocorrência | Alcance entre 2 e 32 blocos |

O perfil é calculado ao iniciar o canal. Trocar a receita encerra a sessão; reinicie para aplicar o novo perfil. Outros modificadores e efeitos não recebem uma interpretação física adicional nesta prova de conceito.

## Configuração do servidor

O arquivo padrão é **`config/arcanum-physics-server.toml`**, dentro do diretório do perfil em jogo local ou do diretório do servidor dedicado. No **NeoForge 21.1.257/FML 4.0.45**, a configuração de servidor usa esse caminho global por padrão. Se já existir um arquivo **`<mundo>/serverconfig/arcanum-physics-server.toml`**, esse override do mundo tem precedência; em jogo local, o caminho será `saves/<mundo>/serverconfig/arcanum-physics-server.toml`. As opções estão na seção `[windChannel]`.

| Opção | Padrão | Intervalo permitido | Função |
| --- | --- | --- | --- |
| `enabled` | `true` | `true` / `false` | Permite ou desliga o canal de vento |
| `baseForce` | `500.0` | 100 a 1.000.000 | Força de referência em unidades simuladas Sable, chamadas pixel-newtons (pN) |
| `baseReach` | `12.0` | 2 a 32 | Alcance base, em blocos |
| `baseAperture` | `2.0` | 0,25 a 6 | Raio base na extremidade do cone, em blocos |
| `minimumManaPerSecond` | `5.0` | 1 a 1.000 | Piso do consumo de mana por segundo |
| `manaCostMultiplier` | `0.25` | 0,1 a 20 | Multiplicador do custo de resolução Ars por segundo |
| `mobForceMultiplier` | `4.0` | 0,25 a 16 | Força contra criaturas, independente da força Sable |

O raio final define a largura do cone, não um ângulo em graus. Os limites dos modificadores permanecem aplicados mesmo após alterar os valores base.

**Escala e calibração:** as fontes Sable/Create descrevem sua escala de força como **pixel-newtons (pN)**. O padrão 500 deve ser interpretado nessa simulação, sem assumir uma conversão direta para newtons do SI. Comece com esse valor em um mundo de teste e compare uma embarcação leve com outra pesada. Observe deslocamento e rotação antes de aumentar `baseForce` gradualmente. Uma força aplicada fora do centro de massa pode produzir rotação legítima; a resposta também depende da geometria, da inércia e do ponto de apoio.

A configuração cliente **`arcanum_visual_bridge-client.toml`** controla a apresentação. Desligar `enabled` no cliente retira os visuais da ponte e restaura o visual original do projétil de fogo; **a força física e o consumo de mana do vento permanecem iguais**. A opção cliente `castGesture` permite desligar o gesto de braço. O orçamento de partículas é compartilhado com os demais visuais.

## Dependências e implementação

O canal comum usa **Ars Nouveau 5.13.3**, **Minecraft 1.21.1** e **NeoForge 21.1.257**. **Sable 2.0.6 é opcional**: sem ele, criaturas continuam recebendo vento pelo serviço comum. O pacote Sable examinado inclui **Aeronautics 1.3.2**. O estudo também consultou as fontes extraídas de Simulated Project em `references/Simulated-Project-main`; o adaptador deve acompanhar as APIs do JAR efetivamente instalado.

`WindChannelController` mantém a sessão do servidor e `MagicPhysics` compartilha a entrada de vento entre criaturas e o adaptador Sable. A mensagem de entrada contém apenas **ativo/inativo e a mão**. Livro, receita, posição, direção, alcance, força e débito de mana são determinados no servidor.

O cliente envia manutenção a cada 10 ticks. Sem atualização por mais de 30 ticks, a sessão termina. O servidor também cancela ao soltar o botão, perder mana, trocar livro/slot/receita, morrer, desconectar, virar espectador ou mudar de dimensão. O adaptador físico encerra seus pulsos quando a sessão é parada.

A animação usa o clip **`irons_spellbooks:continuous_thrust_one_handed`** diretamente dos recursos do Iron's instalado, mantendo uma camada própria do braço. A névoa e as faixas de vento são desenhadas no cliente. Os JARs e os recursos originais permanecem nos mods instalados; não são copiados para o JAR privado da ponte.

## Verificação manual e automatizada

O teste isolado pode ser iniciado com Java 21:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks runWindSmoke
```

Ele usa `runs/visual-smoke` e um mundo próprio. O [teste final 0.2.2](validation/0.2.2/wind-tilt-final/wind-smoke-report.json) terminou com **PASS**: mediu propulsão no convés a 15° sem torque adicional, pressão externa, empurrão de criatura sem dano, débito por tick, encerramento e esgotamento com bloqueio de reinício enquanto o botão permanece pressionado. A pressão externa variou a velocidade Z em até **+4,475** unidades simuladas e produziu rotação pelo ponto real de aplicação. A limpeza das estruturas temporárias e o encerramento terminaram com código 0, registrados no [log final](validation/0.2.2/wind-tilt-final/launch.log).

As falhas anteriores da transição entre convés e terreno pertenciam à preparação da fixture e foram resolvidas; seus relatórios permanecem no [histórico](VALIDACAO_0_2_2.md). A cobertura ainda não inclui todas as aeronaves, vários conjuradores, multiplayer ou salvar/reabrir uma aeronave persistente.

Para conferir manualmente após carregar o addon:

| Caso | Ação | Resultado esperado |
| --- | --- | --- |
| Entrada básica | Segurar botão direito com Toque → Repulsão selecionado | Canal ativo, braço e vento apresentados, mana consumida |
| Encerramento | Soltar botão direito | Novas forças e novos débitos da sessão cessam |
| Criatura | Mirar em uma criatura dentro do alcance | Empurrão na direção da mira, sem dano extra do canal |
| Convés real | De pé no convés, sem voo/assento, soprar à direita | Reação à esquerda no corpo de apoio |
| Sem apoio | Permanecer fora do convés e mirar no casco | Pressão na direção do sopro, sem reação atribuída a um apoio inexistente |
| Voo criativo | Voar acima/próximo da embarcação e soprar | Nenhuma reação de apoio; ainda pode haver pressão se o cone atingir o casco |
| Obstáculo | Colocar uma parede sólida entre sopro e alvo | O alvo oculto não recebe pressão através da parede |
| Visual desligado | Repetir com `enabled=false` na configuração cliente | Mesmo consumo e física, sem os visuais da ponte |
| Receita diferente | Selecionar uma magia sem Repulsão, com Repulsão + Dano ou com Repulsão + Incendiar | Canal recusado; clique direito original permanece disponível |
| Mana insuficiente | Manter até a sessão esgotar a mana | Canal encerrado; exige soltar o botão antes de reiniciar |

O canal é a primeira aplicação física. O [Furacão](FURACAO.md) acrescenta contenção, sustentação, maestria em 20 níveis e influência sobre estruturas Sable. Ilhas, propulsão por outros glifos e resposta física ao impacto de fogo continuam no [roadmap de física](ROADMAP_FISICA.md).
