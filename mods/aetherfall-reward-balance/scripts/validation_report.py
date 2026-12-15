from pathlib import Path
import json,datetime
ROOT=Path(__file__).resolve().parents[1]
def load(name):return json.loads((ROOT/'validation'/f'{name}.json').read_text(encoding='utf-8'))
last=load('last-run');assert last['status']=='PASS',last
full=load('full-run');assert full['status']=='PASS',full
sim=load('loot-simulation'); containers=load('container-pity-simulation');exp=load('expedition-simulation')
raw=sim['totals']; fin=containers['totals'];errors=[r for r in sim['rows'] if r.get('error')]
def red(a,b):return f'{100*(1-b/a):.2f}%' if a else 'não amostrado'
villages=[r for r in sim['rows'] if r['table'].startswith('minecraft:chests/village/') and r['luck']==0 and r['worldTier']=='HAVEN' and r['samples']]
vcount=sum(r['samples'] for r in villages);vbefore=sum(r['magicalBefore'] for r in villages)/vcount;vafter=sum(r['magicalAfter'] for r in villages)/vcount
text=f'''# Validação final — Aetherfall Recompensas 0.1.0

Resultado das rotas no build final: **{last['status']}**, {last['checks']:,} verificações. Rodada estatística: **{full['status']}**, {full['checks']:,} verificações automáticas (incluem asserções repetidas por amostra). Java 21, Minecraft 1.21.1, NeoForge 21.1.259; cópia dedicada do perfil em ambiente de desenvolvimento, usando as classes que compõem o JAR. O teste independente do diário passou em 123 verificações, incluindo 100 solicitações concorrentes. Números de verificações não equivalem a testes independentes de jogabilidade. O instalador e a reversão passaram em 6 verificações numa pasta descartável.

## Geração combinada de tabelas

{raw[0]:,} gerações pareadas reais em {len(sim['rows']):,} grupos de tabela/sorte/tier. Dados originais vêm das tabelas, modificadores e Loot Integrations efetivamente carregados. Sorte 0 e 5 e Apotheosis HAVEN/PINNACLE têm grupos explícitos nas tabelas de foco. Tabelas sem tipo declarado usam o contexto natural do chamador (baú, morte, arqueologia ou presente), sem inventar parâmetros de morte em baús.

| Unidades | Antes | Depois | Redução |
|---|---:|---:|---:|
| Magia pronta total | {raw[1]} | {raw[2]} | {red(raw[1],raw[2])} |
| Fortes, incluindo excepcionais | {raw[3]} | {raw[4]} | {red(raw[3],raw[4])} |
| Excepcionais | {raw[5]} | {raw[6]} | {red(raw[5],raw[6])} |

**Essência Arcana: {raw[7]} unidades antes e depois. Essência de Cinzas: {raw[8]} antes e depois.** Houve comparação em cada par, não apenas igualdade de soma. Esta etapa usa resultados de tabelas; a etapa a seguir acrescenta o preenchimento e a garantia posterior de Simply Swords.

Os totais misturam fontes com amostragem dirigida; não são uma previsão da quantidade natural de estruturas no mundo. Contextos usam posição fixa em mundo plano, entidades correspondentes quando disponíveis (Zombie como substituto registrado na linha), sorte especificada e tiers artificiais apenas nos atores descartáveis. Isso verifica o comportamento combinado condicionado a esses contextos, não a frequência de encontrar cada estrutura ou chefe. Ocorrências não amostradas não são apresentadas como chance zero. Grupos com erro/condição não simulável: {len(errors)}. Cada um aparece no CSV e JSON com a causa e zero amostras, fora dos totais.

## Inventários finais e garantia

{fin[0]:,} pares de inventário foram preenchidos pelos métodos reais de embaralhamento/divisão de slots do Minecraft e passaram pela rotina real de garantia do Simply Swords. Usa um banco de loot real misto e uma tabela elegível fixa para a etapa de garantia: é um teste de estresse, não uma estimativa da distribuição natural de baús.

| Unidades finais | Antes | Depois | Redução |
|---|---:|---:|---:|
| Magia pronta total | {fin[1]} | {fin[2]} | {red(fin[1],fin[2])} |
| Fortes, incluindo excepcionais | {fin[3]} | {fin[4]} | {red(fin[3],fin[4])} |
| Excepcionais | {fin[5]} | {fin[6]} | {red(fin[5],fin[6])} |

As duas essências tiveram quantidades idênticas em cada inventário final pareado ({fin[7]} Arcana; {fin[8]} Cinzas nesta amostra). Os contadores nativos de garantia de arma e de tabuleta também permaneceram idênticos em cada par. O teste real de garantia forçada confirmou que rejeitar a arma consome a tentativa bem-sucedida e não a transforma em sucesso garantido em todo próximo baú. Quando a chance do filtro foi forçada a 100% somente no teste, o limite excepcional ainda bloqueou a terceira arma única da mesma expedição.

## Referência de escassez em vilas

Nos {vcount:,} sorteios de tabelas de vila com sorte zero/HAVEN, a média observada passou de {vbefore:.5f} para {vafter:.5f} unidade mágica por geração individual de baú. Num cenário ilustrativo de dez baús com essa mistura de tabelas, isso equivale a cerca de **{vafter*50:.2f} para cinco jogadores** ou **{vafter*100:.2f} para dez jogadores**. Não é quota nem garantia por vila; a mistura amostrada e o número real de baús variam. Simply Swords está configurado originalmente para não acrescentar sua garantia em vilas.

## Expedições

500 expedições simuladas por dificuldade, duas identidades, dez baús por identidade, usando resultados reais mistos. É uma comparação de política sob a mesma distribuição de entrada, sem criar dungeons nem simular sua densidade natural de baús. Todas as 2.500 respeitaram os limites compartilhados 10/5/2; até 5 menores. Materiais não entram na conta.

| Dificuldade | Média por expedição | Fortes por expedição | Excepcionais por expedição | Máximo | Sem magia |
|---|---:|---:|---:|---:|---:|
'''
for r in exp:text+=f"| {r['difficulty']} | {r['mean']:.3f} | {r['strongTotal']/r['expeditions']:.3f} | {r['exceptionalTotal']/r['expeditions']:.3f} | {r['maximum']} | {r['zeroRewards']} |\n"
text+='''
## Rotas e preservação

PASS: duas identidades `ServerPlayer` usam as APIs reais de geração individual Lootr no mesmo baú; novos inventários compartilham o teto e conservam 12 essências arcanas, 7 de cinzas e 9 pães por pessoa na mistura artificial. Reabrir não cobra novamente. Um inventário antigo sem marca permanece intacto. Outro processo do servidor foi iniciado e conferiu UUID, orçamento, conteúdos dos dois jogadores e tentativa de terceiro jogador. A validação não usou dois clientes gráficos conectados.

PASS: armadura com +20 de vida classificada como excepcional; encantamento de armadura entra na redução; essências continuam protegidas mesmo com componente de atributo artificial; recipientes e tabelas aninhadas não duplicam cobrança. Contrato Bountiful real, oferta de comerciante, retirada normal, compra rápida, prévia, cesta de itens e reposição foram exercitados. Drop acrescentado por ouvinte tardio foi filtrado antes do deslocamento telepático real do Apotheosis; equipamento antigo coletado do chão e carga de cavalo domado foram preservados. O método padrão real de abertura de contêiner vanilla também confirmou 10 unidades com teto de qualidade, essências/comida preservadas e reabertura sem nova cobrança.

PASS: geração de inventário de referência Lootr remove a marca apenas da nova cópia e mantém o original. Bolsa Aquamirae foi colocada, quebrada e aberta fora de sua região, mantendo o orçamento; o conteúdo comum e as essências sobreviveram à cota esgotada. Presente Born in Chaos foi aberto pela rotina real fora da origem e respeitou o limite excepcional. Estoque de bolsa/presente conserva origem sem cobrança antecipada.

As tabelas `reward_validation:*`, o conteúdo de `aquamirae:stashes/pirate_pouch` e a etiqueta `born_in_chaos_v1:rareloot` têm definições artificiais exclusivamente no datapack de teste. A tabela artificial Aquamirae é excluída das simulações de frequência; a etiqueta de presentes não é referenciada por outra tabela do perfil, conforme a auditoria. A medição de presentes é aceitação funcional, não frequência natural. Os recursos artificiais não estão no JAR nem na configuração de instalação.

## Limites e integração externa

O contrato de UUID/dimensão/dificuldade e o adaptador foram implementados e confrontados com o código do projeto separado de expedições. O teste conjunto com o JAR final desse projeto e entrada real em portal não foi realizado nesta entrega: o JAR não estava disponível durante a validação. Os testes de orçamento e recompensas são reais na cópia, usando regiões de teste; não constituem prova da sessão gráfica nem do portal futuro. Posição de bolsa após pistão possui implementação e persistência verificadas por código/diário; não foi feito um cenário físico de pistão no cliente.

Os 826 arquivos originais de mods/configuração acompanhados permaneceram byte a byte iguais ao inventário inicial. A verificação não abre bancos de mundo nem afirma uma comparação histórica de arquivos sem hash inicial. Nenhuma instalação, reinício ou alteração de produção foi executada. Logs de tentativas intermediárias são desenvolvimento; os resultados desta página correspondem à rodada final e aos arquivos de validação anexos.
'''
(ROOT/'reports/VALIDACAO.md').write_text(text,encoding='utf-8')
print('Validation summary written:',raw[0],'raw generations +',fin[0],'final containers;',len(errors),'excluded contexts')
