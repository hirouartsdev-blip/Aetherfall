# Mecânicas de magia: contrato da fatia jogável

## Leitura do Ars Nouveau

O Ars mantém o dono da conjuração: a primeira parte seleciona a forma (Projétil, Toque, Si Mesmo e outras), cada efeito resolve na ordem da receita e os modificadores são lidos para a parte imediatamente anterior. `SpellResolver` monta `SpellStats` por efeito, publica os eventos `EffectResolveEvent.Pre/Post` e cobra o custo total uma vez. O bridge não substitui essa receita nem faz um segundo débito.

O adaptador trata forma, ação, elemento e modificadores como dimensões diferentes:

| Parte | Responsabilidade | Exemplo desta fatia |
| --- | --- | --- |
| Forma de conjuração | Como o efeito começa ou escolhe o alvo | Projétil lança o furacão à frente; Toque/Si Mesmo o centralizam |
| Ação/efeito | O que acontece no mundo | Furacão mantém um campo; Crush marca e conclui com impacto |
| Elemento | Como a mesma ação muda | Incendiar envolve o mesmo campo de vento em fogo |
| Modificador | Altera somente o dono anterior conforme o Ars | Amplificar/Dampen continuam usando os `SpellStats` Ars de Crush |

O parser descritivo reutilizável (`SpellVisualDescriptor`, `SpellSemantics`, `GlyphSemantics`) mantém a ordem e o dono de cada modificador. Só um ID conhecido recebe semântica. Um glifo desconhecido continua sem efeito adaptador e segue o tratamento original do Ars; não é convertido em bola de fogo.

## Esmagar em criaturas

`EffectCrush` do Ars foi conferido em fonte: o ramo de entidade causa dano de imediato, enquanto os ramos de bloco e item executam as receitas `CrushRecipe`; `Sensitive` também processa itens perto do raio. O bridge intercepta somente hits em `LivingEntity`:

1. O servidor cria a marca de chão e envia fase `MARK` durante 12 ticks (0,6 s).
2. Se a criatura continuar dentro do círculo, o servidor envia `FALL` durante 8 ticks (0,4 s).
3. Se continuar no círculo ao fim da queda, o servidor chama a implementação de dano nativa de `EffectCrush` com os `SpellStats` já calculados. Amplificar, Atenuar, dano e imunidade permanecem Ars.
4. Sair lateralmente do círculo durante a marca ou queda cancela a sequência. Não há lentidão, imobilização ou custo adicional.

Área de Efeito amplia o círculo; o tamanho vem da configuração `config/arcanum-crush-server.toml`. O teto evita marcas abusivas e também é configurável. Hits em blocos e itens não entram nesse caminho e continuam usando as receitas nativas do Ars.

O protocolo `CrushMarkPayload` é apenas uma instrução visual server-authored: dimensão, ID do alvo, centro/raio, fase, ticks restantes, máscara elemental e sequência. As fases são estáveis: `MARK=0`, `FALL=1`, `CANCEL=2`, `IMPACT=3`. O cliente não decide dano ou escape.

No cliente, a ação `CRUSH` suprime a esfera genérica do projétil e desenha a marca, a massa descendente e o impacto local. O martelo do Iron's é usado como modelo visual não adicionado ao mundo; sua lógica de mineração/dano nunca roda. A paleta muda com elementos reconhecidos, sem trocar a silhueta da queda por uma bola de fogo.

## Furacão de brasa

`glyph_hurricane` é a ação sustentada/móvel; `Ignite` fornece a camada de fogo. A forma Projétil cria um único campo pequeno à frente do conjurador, que cresce enquanto avança. Toque/Si Mesmo usam o centro resolvido. O impacto do projétil não cria um segundo campo.

Com `Ignite`, o mesmo campo recebe o bit `FIRE` já existente no estado sincronizado. A duração de queima das criaturas vem da configuração e dos modificadores do próprio glifo Ars `Ignite`; cada criatura dentro do volume recebe um pulso espaçado de fogo vanilla. Um projétil Ars de `Ignite` que atravessa um campo de vento que ainda não é ígneo é absorvido uma vez: ele é consumido, o campo existente ganha a camada `FIRE` e não aparece um segundo furacão.

O rastro de fogo só tenta colocar fogo normal sobre piso de toras/pranchas. O limite por furacão, o intervalo, `mobGriefing` e `BlockUtil.destroyRespectsClaim` controlam essas tentativas. Proteção de claims e regras do mundo continuam valendo. O rastro não remove blocos nem coloca fogo em qualquer combinação desconhecida.

O servidor compõe a camada somente quando há um `EffectIgnite` real e um campo do mesmo `SpellResolver`. O projeto não assume que uma lista de elementos, sozinha, cause dano. Se outro efeito de fogo for adicionado depois, ele precisa declarar sua regra mecânica antes de participar desta composição.

`SpellActionRegistry` associa IDs completos de glifos a formas visuais de ação. Essa associação escolhe a silhueta; elementos reconhecidos só a colorem ou complementam quando há regra. Composições desconhecidas mantêm o renderer original do Ars em vez de selecionar o Fireball do Iron's.

## Dependências opcionais e extensão

O vento sobre criaturas e entidades vanilla e o furacão nativo do bridge não dependem de Sable ou Create Aeronautics. A integração Sable só é carregada quando `ModList` confirma o mod; quando não há Sable, os métodos de campo/pressão vanilla continuam sendo chamados. Aeronautics não é referenciado por classe obrigatória: sua física é atendida pelo backend Sable quando o veículo realmente usa esse backend. Não há correção de inclinação nem escrita de orientação do veículo.

Novas ações devem usar um adaptador específico por efeito e uma tabela explícita de IDs/elementos. Novos elementos transformam uma ação existente somente quando há implementação server-side para o resultado; metadata visual não inventa dano ou física. Reações futuras devem carregar dono, duração e identificador de sequência, ter limites determinísticos e não reprocessar a mesma conjuração.

Limites desta fatia: o absorvedor de fogo só reconhece projéteis Ars com `EffectIgnite` explícito; não converte bolas de fogo de outros mods. A trilha só tenta acender toras/pranchas no chão, com regras do mundo e proteção de claims. A aplicação atrasada de Crush chama o ramo nativo de dano com os `SpellStats` já calculados, mas não repete os callbacks de capacidade de resolução da entidade nem o evento `EffectResolveEvent.Post`; integração futura com mods que dependem desses callbacks precisa de adaptação própria.

## Teste manual no perfil

- **Canalização de vento:** selecione Toque → Gust, mantenha o uso e mire uma criatura/objeto. Confira empurrão enquanto há mana; teste dentro e fora de um veículo Aeronautics com Sable instalado. Em veículo, compare impulso no sentido oposto ao jato e confirme que a inclinação não é zerada.
- **Furacão:** selecione Projétil → Furacão e dispare para uma área aberta. Observe que ele começa junto ao conjurador e cresce à frente; teste criaturas perto da borda, itens e blocos soltos. Em madeira, repita com Incendiar e com `mobGriefing` ligado/desligado.
- **Absorção de fogo:** crie um furacão de vento e lance Projétil → Incendiar através dele. O projétil deve sumir dentro do campo e o mesmo campo deve ganhar as partículas/fogo; nenhum segundo funil surge.
- **Esmagar:** use Projétil → Esmagar num alvo. Espere a marca de 12 ticks e a queda de 8; em outra tentativa, mova o alvo para fora do círculo antes do fim. O primeiro caso aplica dano de Crush no impacto; o segundo não aplica esse dano. Teste Área de Efeito e confirme que conversão de blocos/itens Ars continua funcionando.
- **Escudo de vento:** teste Si Mesmo → Escudo de Vento, depois uma forma de alvo em um aliado. Quem estiver dentro na criação pode ficar; alguém que tentar entrar depois é repelido. Teste queda, ataque corpo a corpo, projétil simples, manutenção e custo maior por impacto.

Esses passos descrevem a validação necessária; não são evidência de execução. A compilação e os testes automatizados são reportados separadamente.

## Smokes jogáveis em mundo isolado

Os testes de integração a seguir abrem um cliente de desenvolvimento e criam um mundo plano novo sob `runs/visual-smoke`. Eles não apontam para os saves do Minezinho:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks runCrushGameplaySmoke
powershell -ExecutionPolicy Bypass -File .\scripts\Build.ps1 -Tasks runHurricaneFireGameplaySmoke
```

O smoke de Crush dispara `MethodProjectile + glyph_crush` pelo `SpellResolver`, verifica a cobrança Ars, as fases da marca/queda/impacto, o evento de dano único, o som de bigorna no impacto real e a fuga sem dano. O smoke do furacão conjura `MethodProjectile → glyph_hurricane → glyph_ignite`, observa um único campo crescer e avançar, e verifica fogo em uma criatura; em seguida, conjura vento e envia um projétil Ars `Ignite` para validar que ele converte o mesmo campo sem criar outro.

Cada execução grava seu relatório JSON em `runs/visual-smoke`. Esse resultado valida a combinação de mods carregada pelo cliente de desenvolvimento. Ainda é necessário conferir manualmente a apresentação no Minezinho e testar uma aeronave real do Create Aeronautics; não instale o addon de teste no perfil para executar esses smokes.
