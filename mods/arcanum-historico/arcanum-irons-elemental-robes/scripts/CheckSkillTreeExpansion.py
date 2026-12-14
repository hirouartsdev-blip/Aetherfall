"""Validate packaged tree resources and draw a preview from the actual layout and native art."""
from pathlib import Path
import io
import json
import random
import sys
import zipfile
from PIL import Image, ImageDraw, ImageFont

root = Path(__file__).resolve().parents[1]
resources = root / 'src/main/resources'
data = resources / 'data/arcanum_visual_bridge'
out = root / (sys.argv[1] if len(sys.argv) > 1 else 'delivery/candidate-0.4.8-skill-trees')
out.mkdir(parents=True, exist_ok=True)
lang = {l:json.loads((resources/f'assets/arcanum_visual_bridge/lang/{l}.json').read_text(encoding='utf-8')) for l in ['pt_br','en_us']}
archives = [zipfile.ZipFile(root/'build/moddev/artifacts/neoforge-21.1.257-client-extra-aka-minecraft-resources.jar'),
            zipfile.ZipFile(next((root/'local-mods').glob('skilltree-*.jar'))),
            zipfile.ZipFile(root/'local-mods/irons_spellbooks-1.21.1-3.16.3.jar')]
cache = {}
def art(location):
    if location in cache: return cache[location]
    namespace,path = location.split(':',1)
    key=f'assets/{namespace}/{path}'
    local=resources/key
    if local.exists(): raw=local.read_bytes()
    else:
        raw=None
        for archive in archives:
            try: raw=archive.read(key);break
            except KeyError: pass
        if raw is None: raise AssertionError('Missing texture: '+location)
    cache[location]=Image.open(io.BytesIO(raw)).convert('RGBA')
    return cache[location]

count=0;new=0
for f in (data/'skill_trees').glob('*.json'):
    tree=json.loads(f.read_text(encoding='utf-8'))
    assert len(tree['skillIds'])==61
    for sid in tree['skillIds']:
        node=json.loads((data/'skills'/f'{sid.split(":")[1]}.json').read_text(encoding='utf-8'))
        for key in ['iconTexture','borderTexture','backgroundTexture']: art(node[key])
        if sid.split(':')[1].startswith('exp_'):
            name='skill.'+sid.replace(':','.')+'.name'
            assert all(name in values for values in lang.values()),name
            new+=1
        count+=1
assert count==1159 and new==858

tree=json.loads((data/'skill_trees/arcanum_element_fire.json').read_text(encoding='utf-8'))
nodes={sid:json.loads((data/'skills'/f'{sid.split(":")[1]}.json').read_text(encoding='utf-8')) for sid in tree['skillIds']}
im=Image.new('RGBA',(1100,980),(8,9,20,255));draw=ImageDraw.Draw(im)
rng=random.Random(4)
for _ in range(450):
    x=rng.randrange(1100);y=rng.randrange(980);v=rng.randrange(35,85)
    draw.point((x,y),fill=(v,v,v+15,255))
font=ImageFont.truetype('C:/Windows/Fonts/arial.ttf',30)
small=ImageFont.truetype('C:/Windows/Fonts/arial.ttf',19)
draw.text((550,15),'Escola do Fogo',font=font,fill=(248,204,136),anchor='mt')
draw.text((550,55),'61 habilidades · caminhos ramificados · maestrias',font=small,fill=(189,177,161),anchor='mt')
scale=1.65
def position(node): return (550+node['positionX']*scale,490+node['positionY']*scale)
for sid,node in nodes.items():
    for destination in node['directConnections']:
        start=position(node);end=position(nodes[destination])
        draw.line((start,end),fill=(89,54,19),width=6)
        draw.line((start,end),fill=(199,145,50),width=2)
for sid,node in nodes.items():
    x,y=position(node);size=round(node['buttonSize']*scale)
    frame=art(node['backgroundTexture']);tile=frame.height
    tile_image=frame.crop((0,0,tile,tile)).resize((size,size),Image.Resampling.NEAREST)
    im.alpha_composite(tile_image,(round(x-size/2),round(y-size/2)))
    own_art = node['iconTexture'].startswith('arcanum:textures/skill_tree/icons/')
    icon=art(node['iconTexture']);icon_size=round(size*(.625 if own_art else .375 if node['buttonSize']==32 else .5))
    icon=icon.resize((icon_size,icon_size),Image.Resampling.NEAREST)
    im.alpha_composite(icon,(round(x-icon_size/2),round(y-icon_size/2)))
draw.text((550,931),'Prévia dos dados e sprites reais; o jogo mantém zoom, pontos e descrições.',font=small,fill=(176,175,192),anchor='mt')
im.convert('RGB').save(out/'fire-tree-layout-preview.png')
result={'trees':19,'nodes':count,'newNodes':new,'allTexturesPresent':True,'newNamesLocalized':True,
        'preview':'fire-tree-layout-preview.png','previewType':'layout-render-from-real-json-and-native-assets'}
(out/'resource-check.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
for archive in archives: archive.close()
print('PASS: all 1159 node textures resolve; 858 new names localized; layout preview written.')
