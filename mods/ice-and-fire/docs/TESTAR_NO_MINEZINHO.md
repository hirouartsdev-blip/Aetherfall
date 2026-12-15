# Testar a revisão privada

O JAR desta cópia é o **Ice and Fire CE completo modificado**. Deve existir apenas um mod com o identificador `iceandfire` no perfil. O código-fonte original do PORT foi preservado fora desta cópia. A instalação pelo script só prossegue quando os relatórios correspondem ao hash compilado.

## Sopro e voo

Em um mundo de teste com comandos, crie um dragão adulto e mantenha a destruição de terreno desligada durante a primeira observação:

```mcfunction
/gamerule mobGriefing false
/summon iceandfire:fire_dragon ~ ~ ~ {AgeTicks:2160000,Hunger:100,Gender:1b,Variant:"red",TamedDragon:0b}
```

`AgeTicks:2160000` representa 90 dias do cálculo do mod (24.000 ticks por dia). O dragão é selvagem. Observe uma presa próxima para conferir a boca aberta, a saída de fogo dentro da boca e a expansão moderada do cone. Uma presa além dos **24 blocos medidos a partir da cabeça** exige aproximação antes do sopro automático. Teste também uma parede sólida entre dragão e presa.

Ataques de carga e seus projéteis permanecem separados do sopro contínuo; suas distâncias não medem o alcance do lança-chamas. O renderer preserva as asas, o esqueleto e as poses originais.

## Casais, ovos e riqueza

O ciclo de ninho é selvagem. A reprodução doméstica preserva a propriedade do jogador. Para observar o ciclo, use um macho e uma fêmea adultos da mesma espécie em uma região já carregada com espaço suficiente; habilite `mobGriefing` se quiser permitir a construção do ninho. A construção é gradual e depende de terreno válido. Os pais alternam guarda e saída; cada casal mantém um único ciclo de ovo nesta revisão.

Agachar e interagir com o ovo retira o item físico. Um guardião adormecido tem uma pequena demora para perceber. Corrida e saltos normais mantêm o rastro; um salto maior que **32 blocos entre amostras** rompe a trilha, representando teleporte. Os dragões não são teleportados até o ladrão nem mantêm regiões descarregadas ativas.

Para observar transporte, prepare um baú de riqueza perto de um dragão adulto selvagem. Os itens capturados devem permanecer visíveis próximos à boca durante o voo e cair no destino; o conteúdo do baú e os itens transportados não devem aumentar. O saque de ovelhas foi espaçado por probabilidade e intervalos persistentes.

## Atraso das criaturas

Compare o mesmo mundo e distância de simulação antes/depois, com número semelhante de dragões. O teste automatizado registra o tempo de ticks com 12 dragões ativos, sem afirmar ganho percentual sem uma medição equivalente do original. Dragões em regiões fora da distância de simulação deixam de ser simulados normalmente; a revisão evita gerar/carregar regiões remotas só por uma decisão da IA.

Os resultados finais e limitações ficam em `RUNTIME_VALIDATION.json` e `ECOLOGIA_E_OVOS.md`. A presença deste procedimento não confirma que a versão já está instalada.
