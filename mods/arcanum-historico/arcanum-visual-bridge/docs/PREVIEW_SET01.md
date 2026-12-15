# Prévia de ações mágicas — Set 01

Esta entrega reúne duas ações completas: **Esmagar** e **Furacão**, com composição de fogo. A interpretação considera primeiro o que a magia faz; o elemento define as camadas secundárias. Incendiar não transforma uma ação de vento ou impacto em bola de fogo.

## Receitas para conferir

| Receita | Resultado esperado |
| --- | --- |
| Projétil → Incendiar | Bola de fogo do Iron’s adaptada ao projétil do Ars. |
| Projétil → Esmagar | Marca de carga no alvo, massa que cai e impacto. Sair da marca permite escapar. |
| Projétil → Furacão | Um único campo nasce pequeno, cresce e avança; criaturas próximas entram em espiral e podem escapar pelas bordas ou sair pelo topo. |
| Projétil → Furacão → Incendiar | O mesmo furacão leva fogo em seu corpo e incendeia criaturas alcançadas. |
| Projétil → Incendiar atravessando um Furacão de vento | O campo existente absorve esse projétil e passa a carregar fogo. |
| Projétil → Furacão → Fundir | Continua sendo um furacão de vento; Fundir conserva sua resolução própria no Ars. Fundir não significa Incendiar. |

Amplificar, Atenuar, Área de Efeito e Estender Tempo pertencem ao glifo em que foram colocados. Seus limites efetivos vêm da configuração do servidor e da maestria. A interpretação visual não transfere um modificador de uma ação para outra.

## Recursos e mecânica

O addon lê modelos, animações e partículas originais em tempo de execução. O JAR distribuível do addon não contém recursos copiados do Iron’s. O renderer de bola de fogo é usado para Incendiar. Para Esmagar, o modelo de martelo emissivo original mostrou problemas de escala e legibilidade: uma massa adaptada usa o material sólido de bigorna do Minecraft, com partículas do Iron’s no acabamento. Marca e onda são geometria do addon e continuam desenhadas com partículas no mínimo.

Esmagar acrescenta uma janela de reação antes do dano nativo do Ars. O custo continua pago uma vez pelo Ars. Receitas Sensível e entidades com callbacks próprios de resolução precisam manter o caminho nativo; a prévia deve documentar essa exceção e evitar ignorar proteções. Cancelar, morrer, trocar de dimensão ou sair da área encerra a sequência sem impacto sonoro. O som de bigorna ocorre uma vez quando o dano nativo realmente acontece.

Furacão não extrai blocos do terreno. Ele movimenta criaturas, itens soltos e blocos já em queda; o adaptador opcional atende estruturas Sable. O fogo no terreno tem limite por campo e respeita `mobGriefing` e a verificação de proteção disponível pelo Ars. A absorção deve respeitar o primeiro obstáculo da trajetória.

## Evidência e instalação

**Estado deste documento: integração em andamento; nenhuma aprovação de instalação é implícita.** O manifesto específico da prévia deverá registrar o JAR final, as dependências exatas, testes unitários, conjurações reais pelo Ars e capturas revisadas. Relatórios antigos dos ramos de trabalho não certificam um JAR recompilado.

`scripts/Install-Minezinho-Preview.ps1` será o caminho de instalação desta prévia. Ele deve substituir somente o addon, guardar backup e validar o hash do pacote testado. O instalador de lançamento completo permanece separado e conserva suas exigências de compatibilidade, shaders, progressão e demais sistemas.

Uma prévia validada em cliente isolado não certifica automaticamente todas as combinações do Ars, todos os shaders, aeronaves reais ou multiplayer. Esses limites devem acompanhar o resultado, sem declarar como concluído o catálogo inteiro do Iron’s e Chronomancy.

## Próximas famílias

O [catálogo Iron’s/Chronomancy](CATALOGO_VISUAL_IRONS_CHRONOMANCY.md) e o [sistema semântico](SISTEMA_VISUAL_SEMANTICO.md) orientam a expansão. Cada família precisa de ação, fases, recursos, custo e interação definidos antes de ganhar uma adaptação:

- Geomancia: massas, rupturas, espinhos e barreiras sólidas.
- Gelo: lanças, congelamento e áreas que alteram movimento.
- Eletricidade e feixes: raios, saltos entre alvos e canais contínuos.
- Vida e natureza: cura dirigida, vínculo contínuo, crescimento e invocações.
- Tempo e espaço: marcação temporal, suspensão, deslocamento e retorno.
- Familiares, grimórios e progressão: habilidades que consultam o mesmo modelo de magia e a reserva de mana do Ars.

Nenhuma família sem adaptação recebe uma bola de fogo como substituto genérico.
