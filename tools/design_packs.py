#!/usr/bin/env python3
"""MONAZZEM photo pack art direction: grade + geometry + glow + vignette.

Source photos live outside the repo (license-staged downloads from Wikimedia
Commons); point PACK_SRC at that folder. Designed masters land in PACK_OUT.
Defaults match the local staging layout used when the packs were built.


Each pack gets a duotone-style grade into one of the app's theme palettes
(dawn / geometry / night), a procedural 8-point star lattice overlay, a soft
radial glow at the subject, and a vignette. Masters are 1600x2560 portrait;
the subject sits in the central band so the Windows landscape crop keeps it.
"""
import math
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 1600, 2560  # portrait master, 5:8
SRC = os.environ.get("PACK_SRC", "/tmp/pack-candidates")
OUT = os.environ.get("PACK_OUT", "/tmp/design")


def hx(s):
    return np.array([int(s[i:i+2], 16) / 255 for i in (1, 3, 5)], dtype=np.float32)


def load_crop(path, box, master):
    im = Image.open(path).convert("RGB").crop(box)
    return im.resize(master, Image.LANCZOS)


def grade(im, shadow, highlight, desat, mix, exposure=1.0):
    """Split-tone grade: shadows -> ink, highlights -> accent, mid hue kept."""
    a = np.asarray(im, dtype=np.float32) / 255.0 * exposure
    lum = a @ np.array([0.2126, 0.7152, 0.0722], dtype=np.float32)
    lum = np.clip(lum, 0, 1)
    # gentle S-curve for depth
    lum_c = lum * lum * (3 - 2 * lum)
    gray = np.stack([lum_c] * 3, axis=-1)
    a = a * (1 - desat) + gray * desat
    t = np.clip(lum_c, 0, 1)[..., None]
    duo = hx(shadow) * (1 - t) + hx(highlight) * t
    out = a * (1 - mix) + duo * mix
    return Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))


def star8(draw, cx, cy, r, color, width):
    for k in (0, 45):
        pts = []
        for i in range(4):
            ang = math.radians(k + i * 90)
            pts.append((cx + r * math.cos(ang), cy + r * math.sin(ang)))
        draw.polygon(pts, outline=color, width=width)


def lattice(size, cell, color, width=2):
    """8-point star lattice on a transparent tile."""
    layer = Image.new("RGBA", size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    w, h = size
    for iy in range(-1, h // cell + 2):
        for ix in range(-1, w // cell + 2):
            cx, cy = ix * cell, iy * cell
            star8(d, cx, cy, cell * 0.42, color, width)
            # small diamond at cell centers
            mx, my = cx + cell / 2, cy + cell / 2
            r = cell * 0.10
            d.polygon([(mx, my - r), (mx + r, my), (mx, my + r), (mx - r, my)],
                      outline=color, width=width)
    return layer


def vertical_fade(size, top, bottom):
    """Alpha gradient 0..255 top->bottom between given endpoints."""
    w, h = size
    col = np.linspace(top, bottom, h, dtype=np.float32)
    return Image.fromarray(np.tile(col[:, None], (1, w)).astype(np.uint8), "L")


def apply_overlays(im, cfg):
    im = im.convert("RGBA")
    # glow: radial accent light at the focal point
    glow = Image.new("RGBA", im.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gx, gy, gr = cfg["glow_xyr"]
    c = cfg["glow_color"]
    gd.ellipse([gx - gr, gy - gr, gx + gr, gy + gr], fill=(c[0], c[1], c[2], 255))
    glow = glow.filter(ImageFilter.GaussianBlur(gr * 0.55))
    # screen blend: light adds luminosity instead of hazing over the subject
    a = np.asarray(im, dtype=np.float32) / 255.0
    g = np.asarray(glow, dtype=np.float32) / 255.0
    ga = g[..., 3:] * cfg["glow_alpha"]
    scr = 1 - (1 - a[..., :3]) * (1 - g[..., :3] * ga)
    a[..., :3] = a[..., :3] * (1 - ga) + scr * ga
    im = Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8))
    # lattice, faded toward the subject zone
    lat = lattice(im.size, cfg["cell"], (*cfg["lattice_color"], 255), width=2)
    mask = vertical_fade(im.size, cfg["lattice_top"], cfg["lattice_bottom"])
    larr = np.asarray(lat, dtype=np.float32)
    larr[..., 3] = np.asarray(mask, dtype=np.float32) * cfg["lattice_alpha"]
    im = Image.alpha_composite(im, Image.fromarray(larr.astype(np.uint8)))
    # baked calm zones: pull the top (and a little of the bottom) toward the pack ink
    # so status bar, greeting and prayer text always sit on quiet ground
    tc, bc = cfg.get("top_calm", 0.0), cfg.get("bottom_calm", 0.0)
    if tc or bc:
        arr0 = np.asarray(im, dtype=np.float32) / 255.0
        ink = hx(cfg["shadow"])[None, None, :]
        hgt = im.size[1]
        y = np.linspace(0, 1, hgt, dtype=np.float32)
        topw = np.clip(1 - y / 0.30, 0, 1) ** 1.6 * tc
        botw = np.clip((y - 0.66) / 0.34, 0, 1) ** 1.6 * bc
        w = (topw + botw)[:, None, None]
        arr0[..., :3] = arr0[..., :3] * (1 - w) + ink * w
        im = Image.fromarray((np.clip(arr0, 0, 1) * 255).astype(np.uint8))
    # vignette
    vig = Image.new("L", im.size, 0)
    vd = ImageDraw.Draw(vig)
    vd.ellipse([-W * 0.25, -H * 0.18, W * 1.25, H * 1.18], fill=255)
    vig = vig.filter(ImageFilter.GaussianBlur(220))
    varr = 1 - (1 - np.asarray(vig, dtype=np.float32) / 255.0) * cfg["vignette"]
    arr = np.asarray(im, dtype=np.float32)
    arr[..., :3] *= varr[..., None]
    return Image.fromarray(arr.astype(np.uint8)).convert("RGB")


PACKS = {
    "medina_01": dict(
        src=SRC + "/medina/Wide_shot_of_the_Green_Dome_at_The_Prophet_s_Mosqu.jpg",
        box=(1700, 0, 3300, 2560), master=(1600, 2560),
        shadow="#150C30", highlight="#FFC98A", desat=0.22, mix=0.46, exposure=1.04,
        glow_xyr=(800, 1030, 640), glow_color=(242, 179, 91), glow_alpha=0.22,
        cell=290, lattice_color=(255, 240, 192), lattice_alpha=0.13,
        lattice_top=255, lattice_bottom=0, vignette=0.15, top_calm=0.16, bottom_calm=0.18,
    ),
    "quds_01": dict(
        src=SRC + "/picks/Dome_of_the_Rock_South_Facade_2008_06.jpg",
        box=(770, 0, 2670, 2431), master=(1600, 2044),
        shadow="#0C1536", highlight="#F0CF7A", desat=0.26, mix=0.40, exposure=1.02,
        glow_xyr=(800, 560, 560), glow_color=(240, 207, 122), glow_alpha=0.18,
        cell=290, lattice_color=(240, 207, 122), lattice_alpha=0.12,
        lattice_top=255, lattice_bottom=0, vignette=0.14, top_calm=0.12, bottom_calm=0.15,
    ),
    "kaaba_01": dict(
        src=SRC + "/picks/The_Kaaba_during_Hajj_edited.jpg",
        box=(1204, 400, 2637, 2693), master=(1600, 2560),
        shadow="#071522", highlight="#8FD0C6", desat=0.50, mix=0.50, exposure=0.84,
        glow_xyr=(800, 1080, 520), glow_color=(127, 214, 200), glow_alpha=0.16,
        cell=300, lattice_color=(159, 216, 206), lattice_alpha=0.06,
        lattice_top=255, lattice_bottom=0, vignette=0.27, top_calm=0.52, bottom_calm=0.32,
    ),
}

# Secondary images of each pack: same recipe, centre crop at 5:8.
SECONDARIES = {
    "medina_01": [
        (SRC + "/medina/Medium_shot_of_the_Green_Dome_at_The_Prophet_s_Mos.jpg", "02_medium"),
        (SRC + "/medina/Close_up_shot_of_the_Green_Dome_at_The_Prophet_s_M.jpg", "03_closeup"),
        (SRC + "/medina/Close_up_shot_of_the_Green_Dome_with_silver_dome_a.jpg", "04_closeup_silver"),
    ],
    "quds_01": [
        (SRC + "/picks/ISR_2013_Jerusalem_Temple_Mount_Dome_of_the_R.jpg", "02_mosaic"),
        (SRC + "/picks/ISR_2013_Aerial_Jerusalem_Temple_Mount_01.jpg", "03_aerial"),
    ],
    "kaaba_01": [],
}


def center_box(path, ratio=0.625):
    with Image.open(path) as im:
        w, h = im.size
    tw = min(w, int(h * ratio))
    th = int(tw / ratio)
    return ((w - tw) // 2, (h - th) // 2, (w + tw) // 2, (h + th) // 2)


def design_one(src, box, master, cfg, out):
    im = load_crop(src, box, master)
    im = grade(im, cfg["shadow"], cfg["highlight"], cfg["desat"], cfg["mix"], cfg["exposure"])
    im = apply_overlays(im, cfg)
    im.save(out, quality=92)


if __name__ == "__main__":
    for pid, cfg in PACKS.items():
        design_one(cfg["src"], cfg["box"], cfg["master"], cfg, f"{OUT}/{pid}_designed.jpg")
        print(pid, "hero done")
        for src, name in SECONDARIES[pid]:
            design_one(src, center_box(src), (1600, 2560), cfg, f"{OUT}/{pid}_{name}.jpg")
            print(pid, name, "done")
