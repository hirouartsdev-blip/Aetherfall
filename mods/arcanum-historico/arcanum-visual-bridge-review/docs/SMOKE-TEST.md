# Teste visual isolado — versão 0.1.1

Este teste confere a bola de fogo, a retirada da esfera luminosa antiga, o lançamento visual pelo ombro e o gesto de braço. Também observa cada conjuração real para verificar que mana, efeitos, colisão e movimento continuam sob responsabilidade do Ars. A validação da versão 0.1.1 está em andamento; os critérios abaixo descrevem o que será verificado, sem antecipar aprovação.

No Windows, execute com Java 21:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks runVisualSmoke
```

A execução usa `runs/visual-smoke`, cria um mundo plano novo exclusivo do teste e fecha o Minecraft ao terminar. Não usa mundos ou credenciais de nenhum perfil do launcher. O mod de teste exige `-Darcanum.smoke=true` e recusa qualquer diretório que não termine em `runs/visual-smoke`.

O relatório fica em `runs/visual-smoke/smoke-report.json`; o log deve conter `AVB_SMOKE_RESULT: PASS`. Saída do processo sem esse marcador e sem relatório PASS não constitui aprovação. Capturas reais do framebuffer ficam em `runs/visual-smoke/screenshots`.

São seis casos:

| Caso | Combinação e alvo | Verificação visual |
| --- | --- | --- |
| `baseline_fire` | Projétil + Incendiar, ponte desativada, criatura | Voo e resolução originais do Ars restaurados; sem gesto da ponte |
| `fire` | Projétil + Incendiar, ponte ativada, criatura | Modelo, rastro e impacto de fogo; partículas antigas suprimidas; ombro e gesto |
| `split_fire` | Projétil + Dividir + Incendiar + Estender Tempo, criatura | Dois projéteis originais com visual de fogo e duração interpretada de 100 ticks |
| `fallback_harm` | Projétil + Dano, criatura | Visual original do Ars, sem efeitos de fogo ou gesto da ponte |
| `fire_harm` | Projétil + Incendiar + Dano + Amplificar, criatura | Visual de fogo sem atribuir ao Incendiar o Amplificar pertencente a Dano |
| `fire_block` | Projétil + Incendiar, bloco | Colisão real com bloco, impacto novo e supressão do emitter original |

Todos usam `SpellResolver.onCast` e o `MethodProjectile` original, com um jogador do servidor integrado. Os cinco primeiros casos usam alvos Husk; `fire_block` usa um bloco. O teste observa custo e débito de mana na mesma operação, entidades sincronizadas, interpretação dos glifos, renderizador adaptado, efeitos resolvidos no servidor e impacto recebido no cliente.

Na versão 0.1.1, a instrumentação deve registrar também os contadores de partículas de resolução **suprimidas/restauradas**, o gesto **ativo/liberado** e o deslocamento de ombro **inicial/convergente**. Com a ponte ativa, a origem desenhada deve ficar abaixo dos olhos e convergir para deslocamento zero em 12 ticks. O gesto começa junto ao lançamento real, dura aproximadamente meio segundo e libera sua própria camada de animação; não adia a criação do projétil.

O roteamento cosmético comum preserva `ParticleEmitter.tick()` completo, incluindo idade e posição anterior do emitter. Apenas o envelope do pacote de resolução muda, permitindo que cada cliente escolha entre descartar as partículas antigas ou executar o pacote original. O som original do Ars permanece. `enabled=false` deve restaurar as partículas de resolução, enquanto `shoulderOrigin` e `castGesture` permitem desligar separadamente essas duas apresentações.

Mana e movimento são observados **por conjuração**. O lançamento original do Ars adiciona uma pequena imprecisão gaussiana a cada projétil, inclusive à magnitude da velocidade; duas conjurações independentes não precisam ter vetores ou velocidades numericamente idênticos. O teste verifica a faixa de lançamento esperada e a conservação do vetor de movimento dentro de cada conjuração, além de comparar quantidade, tamanho da colisão, vida do projétil, duração de Incendiar, débito de mana e dano observado por queimadura entre os casos equivalentes com a ponte desativada e ativada.

Os arquivos de `src/smoke` pertencem a um source set independente e **não devem entrar no JAR de produção**. As mudanças de configuração feitas pelo teste valem apenas durante a execução; o valor anterior é restaurado ao finalizar.
