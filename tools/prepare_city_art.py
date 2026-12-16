"""Generate calibrated, aligned City backgrounds once at build time."""
import math
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

S = 3
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed-BoldOblique.ttf"

def point(cx, cy, radius, angle):
    a = math.radians(angle)
    return ((cx + math.sin(a)*radius)*S, (cy - math.cos(a)*radius)*S)

def face(img, cx, cy, maximum, major, minor, light, rpm):
    radius = 164
    size = 2*radius*S
    tile = Image.new("RGB", (size, size))
    pix = tile.load()
    for y in range(size):
        # Subtle vertical shading, without a soft or blurred scale.
        f = y/(size-1)
        shade = round((234-22*f) if light else (21-13*f))
        col = (shade, min(255, shade+2), min(255, shade+6))
        for x in range(size):
            pix[x,y] = col
    mask = Image.new("L", tile.size, 0)
    ImageDraw.Draw(mask).ellipse((0,0,size-1,size-1), fill=255)
    img.paste(tile, (int((cx-radius)*S), int((cy-radius)*S)), mask)
    draw = ImageDraw.Draw(img)
    fg = (23,25,29) if light else (243,245,248)
    font = ImageFont.truetype(FONT, (22 if rpm else 20)*S)
    for i in range(round(maximum/minor)+1):
        value = i*minor
        angle = -125 + 250*value/maximum
        big = abs(value/major-round(value/major)) < 1e-7
        color = (213,21,33) if rpm and value>=6.5 else fg
        draw.line([point(cx,cy,159,angle),point(cx,cy,144 if big else 151,angle)],fill=color,width=(3 if big else 1)*S)
        if big:
            draw.text(point(cx,cy,125,angle),str(round(value)),font=font,fill=fg,anchor="mm")
    # Static central hub, precisely aligned to the dynamic needle pivot.
    for r,color in [(22,(42,46,53)),(20,(142,147,155)),(18,(37,42,48)),(15,(18,22,27))]:
        draw.ellipse(((cx-r)*S,(cy-r)*S,(cx+r)*S,(cy+r)*S),fill=color)

def main(src, dst, light):
    src = Image.open(src).convert("RGB")
    if src.size != (1280,720):
        raise ValueError("Unexpected City artwork dimensions: "+str(src.size))
    # Desaturate only the baked telemetry pictograms; remove red highlights
    # while retaining the original panel and accent lighting.
    for x0,y0,x1,y1 in [(286,472,326,529),(490,475,539,520),(678,471,723,525),(880,472,923,525)]:
        for y in range(y0,y1):
            for x in range(x0,x1):
                r,g,b=src.getpixel((x,y))
                if r>g+18 and r>b+12:
                    a=min(1,(r-max(g,b))/120)
                    target=25 if light else 240
                    q=round((1-a)*((r+g+b)/3)+a*target)
                    src.putpixel((x,y),(q,q,q))
    img=src.resize((1280*S,720*S),Image.Resampling.LANCZOS)
    face(img,191,270,220,20,5,light,False)
    face(img,1100,270,8,1,.25,light,True)
    # Restore the RPM unit as static scale text; speed unit is dynamic.
    draw=ImageDraw.Draw(img)
    font=ImageFont.truetype(FONT,20*S)
    draw.text((1100*S,191*S),"x1000 RPM",font=font,fill=(23,25,29) if light else (243,245,248),anchor="mm")
    # Replace the baked settings gear with a precise eight-tooth silhouette.
    # Reuse the adjacent tile's vertical gradient as the background.
    for y in range(574*S,624*S):
        sample=img.getpixel((1113*S,y))
        draw.line((1126*S,y,1178*S,y),fill=sample,width=1)
    cx,cy=1152,598
    coords=[]
    for i in range(8):
        a=-math.pi/2+i*math.pi/4
        for off,r in [(-.32,15),(-.22,15),(-.22,21),(.22,21),(.22,15),(.32,15)]:
            coords.append(((cx+math.cos(a+off)*r)*S,(cy+math.sin(a+off)*r)*S))
    draw.polygon(coords,fill=(25,29,35) if light else (245,245,245))
    draw.ellipse(((cx-8)*S,(cy-8)*S,(cx+8)*S,(cy+8)*S),fill=img.getpixel((1113*S,cy*S)))
    dst=Path(dst)
    dst.parent.mkdir(parents=True,exist_ok=True)
    img.resize((1280,720),Image.Resampling.LANCZOS).save(dst,"PNG",optimize=True)

if __name__=="__main__":
    main(sys.argv[1],sys.argv[2],sys.argv[3]=="light")
