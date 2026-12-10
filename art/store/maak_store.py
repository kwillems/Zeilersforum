#!/usr/bin/env python3
"""
Maakt de afbeeldingen voor de Google Play Store:
- art/store/icoon-512.png      app-icoon, 512 x 512 (de zeilen uit het logo op het blauw van de site)
- art/store/banner-1024x500.png banner (feature graphic), 1024 x 500

De zeilen in het icoon en de banner komen uit het logo van het forum als vector (logo-zeilersforum.svg); de kleuren
zijn die van de kopbalk (#5388B4) en de links (#457296) van zeilersforum.nl.
Gebruik (vanuit de hoofdmap van het project):  python3 art/store/maak_store.py   (vereist Pillow)
"""
import math
import re
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw

HERE = Path(__file__).resolve().parent

SS = 4  # supersampling: groot tekenen en verkleinen geeft gladde randen


# ---------- SVG-paden omzetten naar punten ----------
def _arc(x1, y1, rx, ry, phi, large, sweep, x2, y2, n=24):
    """Boog uit een SVG-pad (endpoint-notatie) als lijst punten, zonder het beginpunt."""
    phi = math.radians(phi)
    cp, sp = math.cos(phi), math.sin(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    x1p, y1p = cp * dx + sp * dy, -sp * dx + cp * dy
    lam = (x1p / rx) ** 2 + (y1p / ry) ** 2
    if lam > 1:
        rx, ry = rx * math.sqrt(lam), ry * math.sqrt(lam)
    num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
    den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
    coef = math.sqrt(max(0, num / den)) * (-1 if large == sweep else 1)
    cxp, cyp = coef * rx * y1p / ry, -coef * ry * x1p / rx
    cx = cp * cxp - sp * cyp + (x1 + x2) / 2
    cy = sp * cxp + cp * cyp + (y1 + y2) / 2

    def ang(ux, uy, vx, vy):
        a = math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
        return a

    t1 = ang(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    dt = ang((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
    if not sweep and dt > 0:
        dt -= 2 * math.pi
    elif sweep and dt < 0:
        dt += 2 * math.pi
    pts = []
    for i in range(1, n + 1):
        t = t1 + dt * i / n
        x, y = rx * math.cos(t), ry * math.sin(t)
        pts.append((cp * x - sp * y + cx, sp * x + cp * y + cy))
    return pts


def path_points(d, steps=32):
    """
    Zet een SVG-pad om in een lijst polygonen (één per deelpad). Kent M L H V C S Q T A Z,
    absoluut (hoofdletter) en relatief (kleine letter), en herhaalde coördinaten na een opdracht.
    """
    tokens = re.findall(r"[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?", d)
    polys, cur = [], []
    x = y = sx = sy = 0.0
    last_c = last_q = None
    cmd = None
    i = 0

    def take(n):
        nonlocal i
        vals = [float(t) for t in tokens[i:i + n]]
        i += n
        return vals

    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]
            i += 1
            if cmd in "Zz":
                if cur:
                    polys.append(cur)
                cur = []
                x, y = sx, sy
                last_c = last_q = None
                continue
        rel = cmd.islower()
        c = cmd.upper()
        ox, oy = (x, y) if rel else (0.0, 0.0)
        if c == "M":
            px, py = take(2)
            if cur:
                polys.append(cur)
            x, y = ox + px, oy + py
            sx, sy = x, y
            cur = [(x, y)]
            cmd = "l" if rel else "L"
            last_c = last_q = None
        elif c == "L":
            px, py = take(2)
            x, y = ox + px, oy + py
            cur.append((x, y))
            last_c = last_q = None
        elif c == "H":
            (px,) = take(1)
            x = ox + px
            cur.append((x, y))
            last_c = last_q = None
        elif c == "V":
            (py,) = take(1)
            y = oy + py
            cur.append((x, y))
            last_c = last_q = None
        elif c in "CS":
            if c == "C":
                x1, y1, x2, y2, x3, y3 = take(6)
                x1, y1 = ox + x1, oy + y1
            else:
                x2, y2, x3, y3 = take(4)
                x1, y1 = (2 * x - last_c[0], 2 * y - last_c[1]) if last_c else (x, y)
            x2, y2, x3, y3 = ox + x2, oy + y2, ox + x3, oy + y3
            for s in range(1, steps + 1):
                t = s / steps
                mt = 1 - t
                cur.append((mt ** 3 * x + 3 * mt * mt * t * x1 + 3 * mt * t * t * x2 + t ** 3 * x3,
                            mt ** 3 * y + 3 * mt * mt * t * y1 + 3 * mt * t * t * y2 + t ** 3 * y3))
            x, y = x3, y3
            last_c, last_q = (x2, y2), None
        elif c in "QT":
            if c == "Q":
                qx, qy, ex, ey = take(4)
                qx, qy = ox + qx, oy + qy
            else:
                ex, ey = take(2)
                qx, qy = (2 * x - last_q[0], 2 * y - last_q[1]) if last_q else (x, y)
            ex, ey = ox + ex, oy + ey
            for s in range(1, steps + 1):
                t = s / steps
                mt = 1 - t
                cur.append((mt * mt * x + 2 * mt * t * qx + t * t * ex, mt * mt * y + 2 * mt * t * qy + t * t * ey))
            x, y = ex, ey
            last_q, last_c = (qx, qy), None
        elif c == "A":
            rx, ry, phi, large, sweep, ex, ey = take(7)
            ex, ey = ox + ex, oy + ey
            cur.extend(_arc(x, y, rx, ry, phi, int(large), int(sweep), ex, ey))
            x, y = ex, ey
            last_c = last_q = None
    if cur:
        polys.append(cur)
    return polys


# ---------- Tekenen ----------
def transform(scale, dx, dy, cx=0.0, cy=0.0):
    """translate(dx dy) scale(scale) translate(-cx -cy), zoals in de SVG's."""
    return lambda p: (dx + scale * (p[0] - cx), dy + scale * (p[1] - cy))


def compose(*fs):
    def f(p):
        for g in reversed(fs):
            p = g(p)
        return p
    return f


def mask_for(d, tf, size):
    """Masker van een pad met de regel even-odd: waar deelpaden overlappen, ontstaat een gat."""
    m = Image.new("L", size, 0)
    for poly in path_points(d):
        sub = Image.new("L", size, 0)
        ImageDraw.Draw(sub).polygon([tf(p) for p in poly], fill=255)
        m = ImageChops.difference(m, sub)
    return m


def vertical_gradient(size, top, bottom, y1, y2):
    w, h = size
    g = Image.new("RGB", (1, h))
    t_rgb = [int(top[i:i + 2], 16) for i in (1, 3, 5)]
    b_rgb = [int(bottom[i:i + 2], 16) for i in (1, 3, 5)]
    for y in range(h):
        t = min(1, max(0, (y - y1) / (y2 - y1)))
        g.putpixel((0, y), tuple(round(t_rgb[c] + (b_rgb[c] - t_rgb[c]) * t) for c in range(3)))
    return g.resize((w, h))


def fill(img, d, tf, color):
    m = mask_for(d, tf, img.size)
    if isinstance(color, str):
        img.paste(color, (0, 0), m)
    else:
        img.paste(color, (0, 0), m)


def finish(img, size, out):
    img.resize(size, Image.LANCZOS).save(out, optimize=True)
    print("gemaakt:", out.relative_to(HERE.parents[1]), size)


# ---------- Icoon 512 x 512 ----------
def make_icon():
    """De zeilen uit het logo van het forum in wit, op het blauw van de kopbalk van zeilersforum.nl (zoals de banner)."""
    n = 512 * SS
    img = vertical_gradient((n, n), "#729DC1", "#5388B4", 0, n)  # #5388B4 met een wit glansje erover
    vb, _ = logo_paths()
    x0, y0, x1, y1 = logo_bbox("sails")
    h = 0.66 * n  # zeilen op 66% van de hoogte
    k = h / (y1 - y0)
    w = (x1 - x0) * k
    # optisch midden: de punten wijzen naar rechtsboven, dus een tikje naar rechts en omhoog
    draw_logo(img, (n - w) / 2 + 0.01 * n - (x0 - vb[0]) * k, (n - h) / 2 - 0.005 * n - (y0 - vb[1]) * k,
              vb[2] * k, "#FFFFFF", "sails")
    finish(img.convert("RGBA"), (512, 512), HERE / "icoon-512.png")  # Google wil een 32-bits PNG


# ---------- Banner 1024 x 500 ----------
LOGO_SVG = HERE / "logo-zeilersforum.svg"  # het logo van het forum als vector (uit Inkscape)
LOGO_SAILS_ID = "path40"  # de twee zeilen; de andere paden zijn de letters


def logo_paths():
    """Paden uit het logo als (id, d, matrix). De matrix (a b c d e f) zet ze in het vlak van de viewBox."""
    import xml.etree.ElementTree as ET
    ns = {"svg": "http://www.w3.org/2000/svg"}
    root = ET.parse(LOGO_SVG).getroot()
    vb = [float(v) for v in root.get("viewBox").split()]
    out = []
    for el in root.iterfind(".//svg:path", ns):
        m = re.search(r"matrix\(([^)]*)\)", el.get("transform", ""))
        mat = [float(v) for v in re.split(r"[ ,]+", m.group(1).strip())] if m else [1, 0, 0, 1, 0, 0]
        out.append((el.get("id"), el.get("d"), mat))
    return vb, out


def draw_logo(img, x, y, width, color, parts="all"):
    """
    Tekent het logo (in pixels van img) met de linkerbovenhoek van de viewBox op (x, y) en de gegeven breedte.
    parts: "all", "sails" (alleen de zeilen) of "text" (alleen de letters). Geeft de hoogte terug.
    """
    vb, paths = logo_paths()
    k = width / vb[2]
    mask = Image.new("L", img.size, 0)
    for pid, d, (a, b, c, dd, e, f) in paths:
        if parts == "sails" and pid != LOGO_SAILS_ID or parts == "text" and pid == LOGO_SAILS_ID:
            continue
        tf = lambda p, a=a, b=b, c=c, dd=dd, e=e, f=f: (x + k * (a * p[0] + c * p[1] + e - vb[0]),
                                                         y + k * (b * p[0] + dd * p[1] + f - vb[1]))
        mask = ImageChops.lighter(mask, mask_for(d, tf, img.size))
    img.paste(color, (0, 0), mask)
    return vb[3] * k


def logo_bbox(parts):
    """Omhullende (x0, y0, x1, y1) van een deel van het logo, in eenheden van de viewBox."""
    vb, paths = logo_paths()
    xs, ys = [], []
    for pid, d, (a, b, c, dd, e, f) in paths:
        if parts == "sails" and pid != LOGO_SAILS_ID or parts == "text" and pid == LOGO_SAILS_ID:
            continue
        for poly in path_points(d, steps=8):
            for px, py in poly:
                xs.append(a * px + c * py + e)
                ys.append(b * px + dd * py + f)
    return min(xs), min(ys), max(xs), max(ys)


def make_banner():
    """Het logo van het forum in wit, op het blauw van de kopbalk van zeilersforum.nl, met golven eronder."""
    w, h = 1024 * SS, 500 * SS
    unit = transform(SS, 0, 0)
    img = vertical_gradient((w, h), "#729DC1", "#5388B4", 0, 400 * SS)  # #5388B4 met een wit glansje erover
    waves1 = "M0,405 " + "".join(f"{'Q64,390 128,405' if k == 0 else 'T' + str(128 * (k + 1)) + ',405'} " for k in range(8)) + "V500 H0 Z"
    waves2 = "M0,440 " + "".join(f"{'Q48,428 96,440' if k == 0 else 'T' + str(96 * (k + 1)) + ',440'} " for k in range(11)) + "V500 H0 Z"
    fill(img, waves1, unit, "#457296")  # blauw van de links op de site
    fill(img, waves2, unit, "#3B6483")
    # logo 820 px breed, midden tussen de bovenrand en y = 380
    vb, _ = logo_paths()
    x0, y0, x1, y1 = logo_bbox("all")
    k = 820 * SS / (x1 - x0)
    draw_logo(img, (w - (x1 - x0) * k) / 2 - (x0 - vb[0]) * k, (380 * SS - (y1 - y0) * k) / 2 - (y0 - vb[1]) * k,
              vb[2] * k, "#FFFFFF")
    finish(img, (1024, 500), HERE / "banner-1024x500.png")


if __name__ == "__main__":
    make_icon()
    make_banner()
