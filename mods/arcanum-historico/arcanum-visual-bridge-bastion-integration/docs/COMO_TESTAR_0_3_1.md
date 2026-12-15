# Testar Arcanum 0.3.1 no Minezinho

Feche e abra novamente o Minecraft depois da instalação. Use primeiro um mundo de testes com comandos disponíveis.

## Esfera de vento e cura

No grimório do Ars, monte **Pessoal + Esfera de Vento**. Segure o botão direito para sustentar; solte para encerrar. **Toque + Esfera de Vento** fixa outro jogador que você mire ao começar. Depois pode olhar para outro lado e continuar segurando, ficando a até 32 blocos do alvo.

O custo base da esfera é 3 mana por segundo, ajustado pelos aprimoramentos e descontos do Ars. Área aumenta o raio e seu custo; os impactos consomem mana adicional. Sem mana suficiente, a proteção termina. Espadas e machados usados de fora, ataques de criaturas e projéteis simples reconhecidos são interceptados. Ataques iniciados dentro e fogo ambiental continuam funcionando.

Jogadores aliados presentes na ativação podem acompanhar a esfera e caem lentamente enquanto permanecem dentro. Se você usa equipes, precisam pertencer à mesma equipe; sem equipe, são admitidos os jogadores presentes. Sair e voltar não recupera a admissão. Quem chega depois é repelido, respeitando o PvP do mundo. A esfera acompanha seu alvo central.

**Toque + Cura** sustenta a cura do alvo escolhido ao começar. Você pode desviar a mira e continuar segurando, dentro do limite de distância. **Pessoal + Cura** cura o próprio conjurador. Trocar de magia ou slot também encerra o canal.

## Vento, talentos e temporal

O vento contínuo existente usa o botão normal do grimório. Sobre uma estrutura física com contato real dos pés, aplica recuo no centro de massa, sem endireitá-la. De fora, empurra a estrutura na direção do vento. Criaturas leves recebem mais resposta que criaturas pesadas; não existe imobilização por posição fixa.

Abra a seleção de árvores do Passive Skill Tree: vida e defesa, agilidade, armas, mana, controle do vento e cada escola aparecem separadas, totalizando 19 árvores e 301 talentos. Aprenda os incrementos da escola antes de seu nó de descoberta: os marcos ficam depois dos níveis 3, 6 e 9. A descoberta concede os glifos existentes do tier correspondente; não promete um glifo onde ainda não existe catálogo. Furacão mantém sua progressão própria.

**Toque + Estase Temporal** usa a mana e resolução do Ars com a estase do Chronomancy instalado. O prazo inicial é curto, o dano fica acumulado pelo sistema nativo e é liberado quando termina. Reaplicar não reinicia uma estase ativa. Área temporal global e as demais magias do Chronomancy ainda não foram importadas.

## Ferramenta de testes

Com permissão de operador, use **`/arcanum debug`** para receber a Bússola de Testes de Arcanum. Ela também aparece na aba de ferramentas do Criativo. Segure o item e clique com o botão direito.

- **Afinidade e cor:** escolhe a escola e a cor para comparar efeitos e o espírito.
- **Mana e espírito:** aplica ou limpa um bônus administrativo, enche a reserva e revela ou oculta o espírito.

O bônus não troca a categoria nem a reserva de nascimento. Quem nasceu sem mana continua sem acesso a melhorias de mana e a conjuração, inclusive no Criativo. Limpar o bônus restaura a reserva calculada com os demais modificadores legítimos.

## Escopo desta etapa

Projéteis de fogo, gelo, natureza, sagrado, vazio e temporal recebem apresentações próprias; combinações compatíveis compõem essas apresentações. Os efeitos originais, custo, trajetória e colisões continuam no Ars. Os recursos do Iron's e Chronomancy são consultados nos mods instalados, sem redistribuição de suas texturas.

O editor completo de configuração de magias, lasers sustentados, grimórios personalizados, Sopro da Vida, Concentração de Mana e furacões elementais são próximas etapas do projeto. Não fazem parte desta entrega. Os relatórios de execução e as limitações efetivamente verificadas ficam em `VALIDACAO_0_3_1.md` após o fechamento dos testes.
