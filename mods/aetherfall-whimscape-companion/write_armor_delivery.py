from pathlib import Path
import json, shutil, html

root=Path(__file__).resolve().parent
receipt=json.loads((root/'dist/installation-receipt-0.2.0.json').read_text('utf-8'))
assert receipt['status']=='installed_verified'
panels=[('Piromante, Criomante, Eletromante e Arqui-invocador','1','015aac78ab61'),
        ('Sacerdote, Andarilho das Sombras, Cultista e Traje da Peste','2','a48994478479'),
        ('Mago Viajante, Mago da Abóbora, Mago e Mago de Netherita','3','7017a6d3c538')]
body=[]
for title,number,sha in panels:
    body.append(f'<section><h2>{html.escape(title)}</h2><img src="catalog/final-suits-{number}-new-{sha}.png" alt="{html.escape(title)}"><details><summary>Comparar com os originais</summary><img src="catalog/final-suits-{number}-comparison-{sha}.png" alt="Originais acima e versões novas abaixo"></details></section>')
body.append('<section><h2>Peças avulsas</h2><img src="accessories-pixel/all-accessories-original-new.png" alt="Cinco acessórios: original acima, novo abaixo"></section>')
for n,label in [('pyromancer','Piromante'),('electromancer','Eletromante')]:
    body.append(f'<details><summary>Capa do {label}: original e nova</summary><img src="catalog/reviews/{n}-cape.{n}_cape-final.png" alt="Revisão da capa do {label}"></details>')
page='''<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Aetherfall · Armaduras 0.2.0</title><style>body{margin:0;background:#182020;color:#e7e4cf;font:17px/1.6 system-ui,sans-serif}main{max-width:1500px;margin:auto;padding:32px}h1{font-size:32px;margin:0}h2{font-size:20px;margin:0 0 12px}p{max-width:950px;color:#bcc8b8}section{margin:32px 0}img{display:block;width:100%;height:auto}details{margin:16px 0;padding:12px;border:1px solid #445248;border-radius:10px}summary{cursor:pointer;font-weight:600}a{color:#d8c188}footer{color:#bcc8b8;margin-top:32px}</style><main><h1>Aetherfall · Armaduras em pixel art</h1><p>Versão0.2.0 instalada no Aetherfall2.0. Os12conjuntos completos do Iron’s, cinco peças avulsas e duas capas. Piromante e Criomante aprovados foram preservados; os demais seguem a revisão com cores chapadas e sombras em blocos.</p><p>Estas são prévias fora do Minecraft. Cabeças lisas são manequins; as máscaras e aberturas pertencem ao modelo original. O pontilhado entre algumas botas vem de superfícies sobrepostas na pose estática desta prévia. O jogo e os shaders ainda não foram testados.</p>'''+''.join(body)+'''<footer>Ícones de inventário, dragões e armaduras dos outros mods ainda não foram redesenhados nesta etapa. <a href="../LEIA-ME.txt">Entrega, fontes, prompts e reversão</a>.</footer></main></html>'''
(root/'preview/armaduras-0.2.0.html').write_text(page,encoding='utf-8')
old=root/'LEIA-ME.txt'; history=root/'dist/LEIA-ME-0.1.0-history.txt'
if old.exists() and not history.exists(): shutil.copyfile(old,history)
notes=f'''AETHERFALL WHIMSCAPE COMPANION 0.2.0
INSTALADO E SELECIONADO NO AETHERFALL 2.0

Perfil: {receipt['profile']}
Minecraft 1.21.1 / NeoForge 21.1.259 / Iron's Spells 3.16.3.
Pacote: {receipt['new_pack']}
SHA256: {receipt['new_sha256']}

COBERTURA DESTA ETAPA
12 conjuntos vestidos: Piromante, Criomante, Eletromante, Arqui-invocador,
Sacerdote, Andarilho das Sombras, Cultista, Traje da Peste, Mago Viajante,
Mago da Abobora, Mago e Mago de Netherita. Inclui o chapeu alternativo do Mago.
5 pecas avulsas: peitoral de Paladino, botas de velocidade, peitoral do
Feiticeiro Infernal, coroa Tarnished e coroa dourada.
2 capas: Piromante e Eletromante. Total:19atlas de textura.
Nao inclui icones de inventario, dragoes ou armaduras de outros mods.
O projeto global do modpack continua parcial.

DIRECAO VISUAL E METODO
Referencia: Whimscape de Kavast, mantido separado, e Piromante aprovado.
https://modrinth.com/resourcepack/whimscape/gallery
O lote com dobras arredondadas foi rejeitado pelo usuario e nao foi instalado.
A nova leva usa blocos de cor e sombras em degraus, sem o tratamento realista.
Piromante e Criomante marfim aprovados preservados sem mudar seus PNGs.
Arte nova feita com ImageGen integrado. Exportacao nearest-neighbor e
restauracao tecnica dos recortes originais, autorizada pelo usuario.
Eletromante/capa: registro do unico retangulo no atlas nativo, sem filtro de cor.
Nao foi aplicado filtro global de paleta. Pequenas variacoes de RGB do gerador
permanecem; nao se alega um numero exato de cores.

FOTOS E COMPARACOES
preview/armaduras-0.2.0.html - galeria com todos os conjuntos, acessorios e capas.
preview/catalog/final-12-suits-review-bd64509076e8.json - modelos e hashes finais.
preview/accessories-pixel/all-accessories-original-new.png - cinco pecas avulsas.

VALIDACAO
19PNGs nativos, caminhos do mod, metadados, conteudo e CRC do ZIP conferidos.
18novos atlas preservam alfa original byte a byte. Piromante aprovado retido:
seus3pixels extras ficam fora de todas as facesUV; nenhuma perda visivel.
Modelos revisados em quatro vistas; teste offline de tingimento do Mago e
Netherita, incluindo chapeu alternativo. Capas verificadas em pose aproximada.
Oito testes do instalador/reversao passaram. Perfil fechado na instalacao.
{len(receipt['protected_hashes_verified'])} arquivos protegidos mantiveram os hashes: mods, outros pacotes e
configuracoes monitoradas. Somente o companion e sua entrada de selecao mudaram.
Minecraft, animacoes e BSL ainda nao testados. Instalacao nao equivale a teste no jogo.

BACKUP E REVERSAO
{receipt['backup']}
Contem o ZIP0.1.0, options anterior, recibo e helper de reversao.
A reversao retira apenas a versao0.2.0 e restaura a selecao do companion antigo,
preservando outros ajustes posteriores. Com Minecraft fechado, executar na
pasta de backup: python release_update.py rollback --receipt receipt.json
Recibo atual: dist/installation-receipt-0.2.0.json

PROMPTS E FONTES DE PRODUCAO
Modo: image_gen integrado; nao foi usada API/CLI externa de geracao.
generated/armor-pixel/prompts.json
generated/armor-pixel/netherite-v3-prompt.json - substitui o primeiro netherite.
generated/accessories-pixel/*.prompt.txt e *.generation-prompt.txt
generated/capes-pixel/prompts.json
generated/prompts.json - Piromante aprovado anterior.
generated/cryomancer-revision-prompts.json - Criomante marfim aprovado anterior.
reviewed-assets-0.2.0.json - selecao exata instalada, hashes e base de revisao.

Uso pessoal. Complemento nao oficial. Modelos/layouts pertencem aos mods;
nao se atribui nova licenca de redistribuicao a arte derivada.
Os cinco complementos de terceiros ja instalados permanecem separados.
'''
old.write_text(notes,encoding='utf-8')
(root/'dist/ENTREGA-0.2.0.txt').write_text(notes,encoding='utf-8')
prompts=root/'generated/armor-pixel/prompts.json';data=json.loads(prompts.read_text('utf-8'))
data['state']='Production-reviewed and installed as companion0.2.0; exact installed selections in reviewed-assets-0.2.0.json. First netherite entry superseded by netherite-v3-prompt.json. No runtime test.'
prompts.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps({'gallery':str(root/'preview/armaduras-0.2.0.html'),'delivery':str(root/'LEIA-ME.txt'),'protected_files':len(receipt['protected_hashes_verified'])}))
