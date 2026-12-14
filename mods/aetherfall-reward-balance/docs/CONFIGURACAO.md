# Configuração comentada

Arquivo: `config/aetherfall-rewards.json`, criado a partir de `default-policy.json` na primeira inicialização. Reinicie somente a cópia/servidor que pretende configurar. O formato é JSON: as chaves `_comment` funcionam como comentários sem usar sintaxe incompatível.

| Categoria | Fora | Dificuldade 1 | 2 | 3 | 4 | 5 |
|---|---:|---:|---:|---:|---:|---:|
| Comum / material de progressão | 100% | 100% | 100% | 100% | 100% | 100% |
| Magia pronta menor (`PROGRESSION`) | 3% | 5% | 8% | 12% | 18% | 24% |
| Forte (`STRONG`) | 2% | 6% | 12% | 25% | 40% | 60% |
| Excepcional (`EXCEPTIONAL`) | 0,5% | 1% | 2% | 5% | 10% | 20% |

Cada coluna representa a fração mantida do resultado original, depois das injeções aplicáveis. `PROGRESSION` é o nome interno de recompensas mágicas prontas menores, incluindo pergaminhos básicos e equipamento encantado simples; ingredientes, tintas, essências e livros vazios permanecem comuns. A categoria final pode ser elevada por um componente real do exemplar. Os índices do vetor `retention` são: fora, 1, 2, 3, 4, 5.

`expeditionCap=10` conta unidades, incluindo itens empilhados. `strongCap=5` inclui os excepcionais; `exceptionalCap=2`; `lesserCap=5` evita gastar todo o orçamento em pergaminhos fracos. A configuração pode reduzir esses tetos, mas os limites 10/5/2 também existem no código. Nenhuma dessas cotas é por jogador.

`items` contém IDs reais conferidos no registro do perfil. `classes` permite categorias por classe e herança; `interfaces` cobre acessórios Curios. Regras explícitas de ID substituem a classificação por classe/interface. `tags` acrescenta as etiquetas configuráveis `aetherfall_rewards:strong` e `aetherfall_rewards:exceptional`. Componentes, encantamentos, atributos e magias podem elevar a categoria. As duas essências protegidas retornam antes de todas essas verificações, mesmo se uma configuração tentar classificá-las como raras.

`components` aceita ID do componente, categoria e `contains`, que compara o valor serializado real: um objeto exige os campos informados, uma lista exige os elementos informados e um valor exige igualdade. `nonEmpty=true` impede que afixos vazios sejam tratados como magia; `nonEmpty="parts"` exige partes reais de joia. A classificação não usa cor do nome.

Apotheosis: afixos preenchidos e gemas começam como magia menor; raridade rara sobe para forte; épica/mítica sobe para excepcional. Gemas flawless/perfect recebem patamares maiores. Encantamentos presentes, inclusive livros encantados, também entram na redução; nível 5 sobe para forte e 8 para excepcional. Encantamentos específicos como Mending podem elevar o patamar por ID. Mesas, bigornas e fabricação continuam funcionando normalmente.

`attributeThresholds` lê os modificadores efetivos do item, incluindo os publicados pelo Apotheosis. Vida adicional de 4 pontos já é forte; **20 pontos, equivalentes a 10 corações, é excepcional**. Também há limiares para dano, velocidade, armadura, resistência, poder mágico, roubo de vida, crítico e esquiva. Atributos são apenas consultados; nenhuma alteração é feita no jogador. Modificadores percentuais de vida são avaliados com referência de 20 pontos de vida.

`spells` consulta o recipiente de magias do Iron's. A regra considera nível, raridade e escola; Ender e Wind têm limiares próprios. Receitas e aprendizado permanecem acessíveis. Não existe alteração de custo de mana, dano de magia ou progressão de jogador.

Um equipamento comum convertido pelo Apotheosis pode continuar como equipamento comum quando o bônus é rejeitado: são retirados os componentes de afixo e os encantamentos daquele novo exemplar, e ele só é mantido se passar a ser comum. Equipamento mágico próprio, como uma relíquia, é removido daquela nova recompensa quando perde o sorteio. Isso preserva parte do equipamento básico sem trocar uma relíquia por uma nova tentativa.

O exemplo de um raro por vila para cinco pessoas é uma referência de escassez. Não foi implementada uma quota geográfica de vila: vilas variam em número e tipo de baús, e Lootr cria conteúdo individual. As medições por tabela e jogador permitem ajustar a retenção depois de observar o servidor; garantir exatamente um raro por vila exigiria outro modelo e contrariaria a possibilidade de não encontrar nenhum.
