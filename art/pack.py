"""Crops the rendered frames to what they use and stores them as WebP. python art/pack.py RENDER_DIR"""
import sys, re, glob
from PIL import Image
fs=sorted(glob.glob(sys.argv[1]+"/gun_*.png")); ims=[Image.open(f).convert("RGBA") for f in fs]
bb=[i.getchannel("A").point(lambda v:255 if v>6 else 0).getbbox() for i in ims]
b=(min(x[0] for x in bb),min(x[1] for x in bb),max(x[2] for x in bb),max(x[3] for x in bb))
for n,i in enumerate(ims): i.crop(b).save(f"app/src/main/res/drawable-nodpi/gun_{n:02d}.webp",quality=88,method=6)
p="app/src/main/kotlin/com/thisara/arduel/GameView.kt"; s=open(p).read()
s=re.sub(r"CROP_X = [\d.]+f","CROP_X = %df"%b[0],s); s=re.sub(r"CROP_Y = [\d.]+f","CROP_Y = %df"%b[1],s); open(p,"w").write(s)
print(len(ims),"frames, box",b)
