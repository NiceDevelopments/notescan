import sys,os
from PIL import Image
langs=sys.argv[2:]; out=sys.argv[1]
names=['01_hero','02_scan','03_play','04_fix','05_pencil','06_practice','07_library']
w=216;h=384
c=Image.new('RGB',(w*7+60,h*len(langs)+10*len(langs)),'white')
for r,l in enumerate(langs):
    for i,n in enumerate(names):
        im=Image.open(f'out/{l}/{n}.png').convert('RGB').resize((w,h)); c.paste(im,(i*(w+8),r*(h+10)))
c.save(out); print(c.size)
