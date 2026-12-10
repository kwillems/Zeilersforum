#!/usr/bin/env python3
"""
Maakt van de schermafbeeldingen in art/store/schermen/ de afbeeldingen voor de Google Play Store:
- telefoon: 1080 x 1920 (9:16), het scherm in een telefoonrand
- tablet:   1920 x 1080 (16:9), het scherm in een tabletrand
met een korte tekst erboven, op het blauw van zeilersforum.nl. Uitvoer in art/store/play/.

Gebruik (vanuit de hoofdmap van het project):
    python3 art/store/maak_schermen.py            alle schermen
    python3 art/store/maak_schermen.py recent     alleen de schermen waarvan de naam zo begint
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
SRC = HERE / "schermen"
OUT = HERE / "play"

TOP, BOTTOM = "#729DC1", "#5388B4"  # kopbalk van zeilersforum.nl
FRAME = "#1F2B38"
AVENIR = "/System/Library/Fonts/Avenir Next.ttc"

# naam van het scherm -> tekst erboven
CAPTIONS = {
    "recent": "Zien wat er nieuw is",
    "forum": "Alle categorieën van het forum",
    "reageren": "Reageren met foto's en bestanden",
    "instellingen": "Kies je eigen stijl",
}


def gradient(size):
    w, h = size
    col = Image.new("RGB", (1, h))
    a = [int(TOP[i:i + 2], 16) for i in (1, 3, 5)]
    b = [int(BOTTOM[i:i + 2], 16) for i in (1, 3, 5)]
    for y in range(h):
        t = y / (h - 1)
        col.putpixel((0, y), tuple(round(a[c] + (b[c] - a[c]) * t) for c in range(3)))
    return col.resize(size)


def rounded_mask(size, radius):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius, fill=255)
    return m


def compose(shot, canvas_size, screen_box, bezel, radius, caption, caption_size, caption_y):
    """Zet het scherm (geschaald naar screen_box = (breedte, hoogte)) in een rand op het canvas."""
    canvas = gradient(canvas_size)
    sw, sh = screen_box
    screen = shot.convert("RGB").resize((sw, sh), Image.LANCZOS)
    fw, fh = sw + 2 * bezel, sh + 2 * bezel
    fx = (canvas_size[0] - fw) // 2
    # rand onder de tekst, verticaal gecentreerd in de ruimte die overblijft
    space_top = caption_y + caption_size // 2
    fy = space_top + (canvas_size[1] - space_top - fh) // 2
    # zachte schaduw
    shadow = Image.new("L", canvas_size, 0)
    ImageDraw.Draw(shadow).rounded_rectangle((fx + 6, fy + 14, fx + fw + 6, fy + fh + 14), radius, fill=90)
    shadow = shadow.filter(ImageFilter.GaussianBlur(18))
    canvas.paste("#22384F", (0, 0), shadow)
    canvas.paste(FRAME, (fx, fy), rounded_mask((fw, fh), radius))
    canvas.paste(screen, (fx + bezel, fy + bezel), rounded_mask((sw, sh), max(4, radius - bezel)))
    dr = ImageDraw.Draw(canvas)
    font = ImageFont.truetype(AVENIR, caption_size, index=2)  # Demi Bold
    dr.text((canvas_size[0] // 2, caption_y), caption, font=font, fill="#FFFFFF", anchor="mm")
    return canvas


def phone(shot, caption):
    W, H = 1080, 1920
    sh = 1560
    sw = round(shot.width * sh / shot.height)
    return compose(shot, (W, H), (sw, sh), 22, 70, caption, 62, 130)


def tablet(shot, caption):
    W, H = 1920, 1080
    sh = 800
    sw = round(shot.width * sh / shot.height)
    return compose(shot, (W, H), (sw, sh), 26, 46, caption, 54, 92)


def main(only=None):
    OUT.mkdir(exist_ok=True)
    for f in sorted(SRC.iterdir()):
        if f.suffix.lower() not in (".png", ".jpg", ".jpeg"):
            continue
        name, _, kind = f.stem.rpartition("-")
        if only and not f.stem.startswith(only):
            continue
        caption = CAPTIONS.get(name, name.capitalize())
        shot = Image.open(f)
        img = phone(shot, caption) if kind == "telefoon" else tablet(shot, caption)
        out = OUT / f"{kind}-{name}.png"
        img.save(out, optimize=True)
        print("gemaakt:", out.relative_to(HERE.parents[1]), img.size)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else None)
