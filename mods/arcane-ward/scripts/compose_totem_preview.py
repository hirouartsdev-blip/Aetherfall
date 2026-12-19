"""Compose the exact geometry renders into a simple powered/unpowered comparison."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

root=Path(__file__).resolve().parents[1]
out=root/'artifacts/0.2.0'
image=Image.new('RGB',(1600,1100),(8,12,19))
draw=ImageDraw.Draw(image)
font=ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf',32)
small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',24)
for offset,state,label,color in [(0,'blue','COM MANA',(155,208,255)),(800,'gray','SEM MANA',(185,192,203))]:
    render=Image.open(out/f'totem-waystone-compact-{state}.png').convert('RGB')
    image.paste(render,(offset,85))
    draw.text((offset+400,28),label,font=font,fill=color,anchor='mm')
    draw.text((offset+400,68),'Totem com 2 blocos de altura',font=small,fill=(151,167,187),anchor='mm')
image.save(out/'totem-waystone-compact-preview.png')
print(out/'totem-waystone-compact-preview.png')
