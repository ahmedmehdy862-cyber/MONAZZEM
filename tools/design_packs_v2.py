#!/usr/bin/env python3
"""Photo-pack design v2: each pack gets its own visual language, not one recipe re-coloured.

medina_01  "سكينة الفجر": dawn split-tone, mihrab arc fans in the top corners, film grain.
quds_01    "قبة الصخرة": sapphire + gold, star lattice, tiled octagon band at the foot.
kaaba_01   "ليل الحرم": teal night near-monochrome, tawaf ring glow, heavy calm, deep vignette.
"""
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SRC = os.environ.get("PACK_SRC", "/tmp/pack-candidates")
OUT = os.environ.get("PACK_OUT", "/tmp/design")
W, H = 1600, 2560


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def load_crop(path, box, master):
    with Image.open(path) as im:
        im = im.convert("RGB").crop(box)
        return im.resize(master, Image.LANCZOS)


def grade(im, shadow, highlight, desat, mix, exposure=1.0):
    """Split-tone: shadows pull to `shadow`, highlights to `highlight`, then partial desat."""
    arr = np.asarray(im, dtype=np.float32) / 255.0 * exposure
    lum = arr[..., :3] @ np.array([0.2126, 0.7152, 0.0722], dtype=np.float32)
    sh = np.array(hx(shadow), dtype=np.float32) / 255.0
    hi = np.array(hx(highlight), dtype=np.float32) / 255.0
    t = lum[..., None]
    duo = sh * (1 - t) + hi * t
    out = arr[..., :3] * (1 - mix) + duo * mix
    grey = (out @ np.array([0.2126, 0.7152, 0.0722], dtype=np.float32))[..., None]
    out = out * (1 - desat) + grey * desat
    return Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))


def screen_glow(im, cx, cy, r, color, alpha):
    glow = Image.new("RGBA", im.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(color[0], color[1], color[2], 255))
    glow = glow.filter(ImageFilter.GaussianBlur(r * 0.55))
    a = np.asarray(im.convert("RGBA"), dtype=np.float32) / 255.0
    g = np.asarray(glow, dtype=np.float32) / 255.0
    ga = g[..., 3:] * alpha
    scr = 1 - (1 - a[..., :3]) * (1 - g[..., :3] * ga)
    a[..., :3] = a[..., :3] * (1 - ga) + scr * ga
    return Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8))



def sky_tint(im, color, alpha, until=0.55, power=1.4):
    """Multiply a colour wash that is strongest at the top and dissolves downward."""
    arr = np.asarray(im.convert("RGB"), dtype=np.float32) / 255.0
    c = np.array(color, dtype=np.float32)[None, None, :] / 255.0
    hgt = im.size[1]
    y = np.linspace(0, 1, hgt, dtype=np.float32)
    w = (np.clip(1 - y / until, 0, 1) ** power * alpha)[:, None, None]
    arr = arr * ((1 - w) + c * w)
    return Image.fromarray((np.clip(arr, 0, 1) * 255).astype(np.uint8))


def horizon_band(im, cy, ry, color, alpha):
    """A soft horizontal light band (screen blend) for a dawn/sunset horizon."""
    band = Image.new("RGBA", im.size, (0, 0, 0, 0))
    bd = ImageDraw.Draw(band)
    bd.ellipse([-im.size[0] * 0.3, cy - ry, im.size[0] * 1.3, cy + ry], fill=(*color, 255))
    band = band.filter(ImageFilter.GaussianBlur(ry * 0.8))
    a = np.asarray(im.convert("RGBA"), dtype=np.float32) / 255.0
    g = np.asarray(band, dtype=np.float32) / 255.0
    ga = g[..., 3:] * alpha
    scr = 1 - (1 - a[..., :3]) * (1 - g[..., :3] * ga)
    a[..., :3] = a[..., :3] * (1 - ga) + scr * ga
    return Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8))

def star8(draw, cx, cy, r, color, width):
    for rot in (0, 45):
        pts = []
        for i in range(8):
            ang = np.deg2rad(rot + i * 45)
            pts.append((cx + r * np.cos(ang), cy + r * np.sin(ang)))
        draw.polygon(pts, outline=color, width=width)


def star_lattice(im, cell, color, alpha, top=255, bottom=0):
    size = im.size
    lat = Image.new("RGBA", size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(lat)
    step = cell
    for y in range(0, size[1] + step, step):
        for x in range(0, size[0] + step, step):
            star8(ld, x, y, cell * 0.34, (*color, 255), width=2)
    mask = Image.new("L", size, 0)
    md = ImageDraw.Draw(mask)
    md.rectangle([0, 0, size[0], size[1]], fill=255)
    marr = np.linspace(top, bottom, size[1], dtype=np.float32)[:, None] * np.ones((1, size[0]), dtype=np.float32)
    mask = Image.fromarray(np.clip(marr, 0, 255).astype(np.uint8))
    larr = np.asarray(lat, dtype=np.float32)
    larr[..., 3] = np.asarray(mask, dtype=np.float32) * alpha
    return Image.alpha_composite(im.convert("RGBA"), Image.fromarray(larr.astype(np.uint8)))


def mihrab_arcs(im, color, alpha, corners=("tl", "tr"), n=9, r0=120, dr=95):
    """Concentric mihrab arcs fanning from the top corners, fading with radius."""
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    for corner in corners:
        cx = 0 if corner == "tl" else im.size[0]
        cy = 0
        for i in range(n):
            r = r0 + i * dr
            a = int(255 * alpha * (1 - i / n))
            if corner == "tl":
                od.arc([cx - r, cy - r, cx + r, cy + r], 0, 90, fill=(*color, a), width=3)
            else:
                od.arc([cx - r, cy - r, cx + r, cy + r], 90, 180, fill=(*color, a), width=3)
    return Image.alpha_composite(im.convert("RGBA"), ov)


def octagon_band(im, color, alpha, band_top=0.82, cell=150):
    """Tiled octagons marching along the foot of the image."""
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    y0 = int(im.size[1] * band_top)
    k = cell / (2 * (1 + np.sqrt(2)))
    r = cell / 2
    for row, cy in enumerate(range(y0, im.size[1] + cell, int(cell * 0.72))):
        off = (cell // 2) if row % 2 else 0
        for cx in range(-cell // 2 + off, im.size[0] + cell, cell):
            pts = []
            for i in range(8):
                ang = np.deg2rad(22.5 + i * 45)
                pts.append((cx + r * np.cos(ang), cy + r * np.sin(ang)))
            fade = 1 - (cy - y0) / max(im.size[1] - y0, 1)
            od.polygon(pts, outline=(*color, int(255 * alpha * (0.5 + 0.5 * fade))), width=2)
    return Image.alpha_composite(im.convert("RGBA"), ov)


def tawaf_ring(im, cx, cy, r, color, alpha, width=10):
    """A luminous ring around the focal point: a blurred grayscale mask screens a pure colour."""
    mask = Image.new("L", im.size, 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([cx - r, cy - r * 0.62, cx + r, cy + r * 0.62], outline=255, width=width)
    mask = mask.filter(ImageFilter.GaussianBlur(width * 0.6))
    a = np.asarray(im.convert("RGB"), dtype=np.float32) / 255.0
    m = (np.asarray(mask, dtype=np.float32) / 255.0 * alpha)[..., None]
    c = np.array(color, dtype=np.float32)[None, None, :] / 255.0
    out = 1 - (1 - a) * (1 - c * m)
    return Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))


def grain(im, amount):
    rng = np.random.default_rng(7)
    arr = np.asarray(im.convert("RGB"), dtype=np.float32)
    noise = rng.normal(0, amount * 255, arr.shape[:2])[..., None]
    return Image.fromarray(np.clip(arr + noise, 0, 255).astype(np.uint8))


def calm_zones(im, shadow, top=0.0, bottom=0.0):
    arr = np.asarray(im.convert("RGB"), dtype=np.float32) / 255.0
    ink = np.array(hx(shadow), dtype=np.float32)[None, None, :] / 255.0
    hgt = im.size[1]
    y = np.linspace(0, 1, hgt, dtype=np.float32)
    topw = np.clip(1 - y / 0.30, 0, 1) ** 1.6 * top
    botw = np.clip((y - 0.66) / 0.34, 0, 1) ** 1.6 * bottom
    w = (topw + botw)[:, None, None]
    arr = arr * (1 - w) + ink * w
    return Image.fromarray((np.clip(arr, 0, 1) * 255).astype(np.uint8))


def vignette(im, strength):
    vig = Image.new("L", im.size, 0)
    vd = ImageDraw.Draw(vig)
    vd.ellipse([-im.size[0] * 0.25, -im.size[1] * 0.18, im.size[0] * 1.25, im.size[1] * 1.18], fill=255)
    vig = vig.filter(ImageFilter.GaussianBlur(220))
    varr = 1 - (1 - np.asarray(vig, dtype=np.float32) / 255.0) * strength
    arr = np.asarray(im.convert("RGB"), dtype=np.float32)
    arr *= varr[..., None]
    return Image.fromarray(arr.astype(np.uint8))


def design_medina(im):
    im = grade(im, "#16102E", "#FFB36B", desat=0.26, mix=0.52, exposure=1.0)
    im = sky_tint(im, hx("#1B1440"), 0.55, until=0.52)
    im = sky_tint(im, hx("#F2B35B"), 0.18, until=0.95, power=2.2)
    im = horizon_band(im, 1850, 380, hx("#F2B35B"), 0.30)
    im = screen_glow(im, 800, 1030, 640, (242, 179, 91), 0.26)
    im = mihrab_arcs(im, hx("#FFD9A0"), 0.34, corners=("tl", "tr"))
    im = calm_zones(im, "#16102E", top=0.16, bottom=0.18)
    im = vignette(im, 0.18)
    return grain(im, 0.012)


def design_quds(im):
    im = grade(im, "#0C1536", "#F0CF7A", desat=0.30, mix=0.44, exposure=1.0)
    im = sky_tint(im, hx("#0F1B3D"), 0.50, until=0.42)
    im = screen_glow(im, 800, 560, 560, (240, 207, 122), 0.20)
    im = star_lattice(im, 290, hx("#F0CF7A"), 0.16, top=255, bottom=30)
    im = calm_zones(im, "#0C1536", top=0.10, bottom=0.10)
    return vignette(im, 0.15)


def design_kaaba(im):
    im = grade(im, "#051019", "#6FC4B8", desat=0.65, mix=0.70, exposure=0.68)
    im = tawaf_ring(im, 800, 1790, 640, hx("#9FE0D6"), 0.33, width=14)
    im = tawaf_ring(im, 800, 1790, 460, hx("#9FE0D6"), 0.20, width=8)
    im = screen_glow(im, 800, 860, 460, (127, 214, 200), 0.16)
    im = calm_zones(im, "#051019", top=0.52, bottom=0.22)
    return vignette(im, 0.30)


PACKS = {
    "medina_01": dict(
        design=design_medina,
        src=SRC + "/medina/Wide_shot_of_the_Green_Dome_at_The_Prophet_s_Mosqu.jpg",
        box=(1700, 0, 3300, 2560),
        secondaries=[
            (SRC + "/medina/Medium_shot_of_the_Green_Dome_at_The_Prophet_s_Mos.jpg", "02_medium"),
            (SRC + "/medina/Close_up_shot_of_the_Green_Dome_at_The_Prophet_s_M.jpg", "03_closeup"),
            (SRC + "/medina/Close_up_shot_of_the_Green_Dome_with_silver_dome_a.jpg", "04_closeup_silver"),
        ],
    ),
    "quds_01": dict(
        design=design_quds,
        src=SRC + "/picks/Dome_of_the_Rock_South_Facade_2008_06.jpg",
        box=(770, 0, 2670, 2431),
        master=(1600, 2044),
        secondaries=[
            (SRC + "/picks/ISR_2013_Jerusalem_Temple_Mount_Dome_of_the_R.jpg", "02_mosaic"),
            (SRC + "/picks/ISR_2013_Aerial_Jerusalem_Temple_Mount_01.jpg", "03_aerial"),
        ],
    ),
    "kaaba_01": dict(
        design=design_kaaba,
        src=SRC + "/picks/The_Kaaba_during_Hajj_edited.jpg",
        box=(1204, 400, 2637, 2693),
        secondaries=[],
    ),
}


def center_box(path, ratio=0.625):
    with Image.open(path) as im:
        w, h = im.size
    tw = min(w, int(h * ratio))
    th = int(tw / ratio)
    return ((w - tw) // 2, (h - th) // 2, (w + tw) // 2, (h + th) // 2)


if __name__ == "__main__":
    for pid, cfg in PACKS.items():
        hero = load_crop(cfg["src"], cfg["box"], cfg.get("master", (1600, 2560)))
        cfg["design"](hero).save(f"{OUT}/{pid}_v2.jpg", quality=92)
        print(pid, "hero v2 done")
        for src, name in cfg["secondaries"]:
            sec = load_crop(src, center_box(src), (1600, 2560))
            cfg["design"](sec).save(f"{OUT}/{pid}_v2_{name}.jpg", quality=92)
            print(pid, name, "v2 done")
