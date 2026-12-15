from pathlib import Path
import json,re

root=Path(__file__).resolve().parents[1]
receipts={tag:json.loads((root/'dist'/('installation-receipt-'+tag+'-0.1.3.json')).read_text(encoding='utf-8'))
          for tag in ('aetherfall','epic-fight')}
assert all(r['version']=='0.1.3' for r in receipts.values())
readme=(root/'revisions/0.1.2/LEIA-ME.txt').read_text(encoding='utf-8')
readme=readme.replace('0.1.2','0.1.3').replace('60fc44d3fc0abf103ca5bfdd1924ce6036c9b5098d38e058aaf8542685da4527',receipts['aetherfall']['sha256'])
readme=readme.replace('complemento de fadas 0.1.1','complemento de fadas 0.1.2').replace('o JAR 0.1.1 guardado','o JAR 0.1.2 guardado')
readme=readme.replace('REVISAO DAS ASAS E COSTAS','ACABAMENTO DAS COSTAS 0.1.3\nSombras maiores em blocos e costura central mais legivel. Os dois ajustes\nde UV usam a mesma paleta da roupa; a frente e as asas continuam iguais.\nApenas backPanel e backSeam mudaram em relacao a 0.1.2.\n\nCORRECOES DAS ASAS E COSTAS MANTIDAS')
readme=re.sub(r'Teste real de animacao em pote verificou dobra Y variando de 0\.1269 a\n0\.6941 radianos em quatro instantes, com X estavel em zero e ritmo nativo\.',
              'O teste real da animacao em pote confirmou a dobra com X estavel\nem zero e o ritmo nativo preservado.',readme)
for tag,label in [('aetherfall','Aetherfall'),('epic-fight','Epic Fight')]:
    r=receipts[tag];backup=str(Path(r['backupDirectory']).relative_to(Path(r['profile']))).replace('\\','/')
    readme=re.sub(r'(?m)^'+label+r': backups/.*$',label+': '+backup,readme)
readme=readme.replace('wings-back-before-after-0.1.3.png','back-cloth-before-after-0.1.3.png')
(root/'LEIA-ME.txt').write_text(readme,encoding='utf-8')
gallery=root.parent/'aetherfall-whimscape-companion/preview/pixie-remaster/index.html'
html=gallery.read_text(encoding='utf-8').replace('0.1.2','0.1.3')
html=html.replace('asas e costas revisadas','costas com mais textura').replace('Asas com contorno completo e encaixe corrigido. Costas com tecido e costura próprios, e cinto sem repetir a fivela frontal.',
    'Tecido das costas com sombras em blocos e costura central mais legível, usando as mesmas cores suaves da roupa.')
html=html.replace('wings-back-before-after-0.1.3.png','back-cloth-before-after-0.1.3.png')
html=html.replace('five-remastered-fairies-0.1.3.png','five-rear-colors-0.1.3.png')
html=html.replace('<h2>As cinco cores</h2>','<h2>Acabamento nas cinco cores</h2>')
html=html.replace('wing-motion-review-0.1.3.png','remaster-uv-review.png?v=0.1.3').replace('Asas abertas e recolhidas','Frente e costas')
gallery.write_text(html,encoding='utf-8')
