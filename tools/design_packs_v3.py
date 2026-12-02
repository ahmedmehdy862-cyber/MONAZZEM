#!/usr/bin/env python3
"""Photo-pack design v3: gradient-led variants (Ahmed: فين التدرجات اللونية).

The colour gradient IS the artwork: a bold multi-stop gradient fills the canvas,
the theme's geometry rides on top in luminous line work, and the real photo
survives only as a soft duotone accent so the pack keeps its place and licence.

medina_01  "سكينة الفجر": indigo -> violet -> rose -> amber dawn, glowing mihrab fans.
quds_01    "قبة الصخرة": sapphire -> royal -> teal -> gold diagonal, star lattice.
kaaba_01   "ليل الحرم": near-black teal radial night, big luminous tawaf rings.
"""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from design_packs_v2 import (PACKS, hx, load_crop, grade, mihrab_arcs, star_lattice,
                             octagon_band, tawaf_ring, screen_glow, grain, calm_zones,
                             vignette)

OUT = os.environ.get("PACK_OUT", "/tmp/design")
W, H = 1600, 2560


def multistop_gradient(stops, angle_deg=90, drift=0.0, size=(W, H)):
    """stops: [(pos 0..1, hex), ...] interpolated along an axis tilted by angle_deg.
    drift adds a slow horizontal colour shift so the field is never flat."""
    w, h = size
    ang = np.deg2rad(angle_deg)
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    t = (y / h * abs(np.sin(ang)) + x / w * abs(np.cos(ang)))
    t /= max(t.max(), 1e-6)
    t = np.clip(t + drift * (x / w - 0.5) * 0.12, 0, 1)
    pos = np.array([s[0] for s in stops], dtype=np.float32)
    cols = np.array([hx(s[1]) for s in stops], dtype=np.float32) / 255.0
    out = np.zeros((h, w, 3), dtype=np.float32)
    for c in range(3):
        out[..., c] = np.interp(t, pos, cols[:, c])
    return Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))


def radial_lift(im, cx, cy, r, color, peak):
    """Soft radial light pool (screen blend), stronger than screen_glow for gradients."""
    y, x = np.mgrid[0:im.size[1], 0:im.size[0]].astype(np.float32)
    d = np.sqrt((x - cx) ** 2 + (y - cy) ** 2) / r
    m = np.clip(1 - d, 0, 1) ** 2 * peak
    a = np.asarray(im.convert("RGB"), dtype=np.float32) / 255.0
    c = np.array(color, dtype=np.float32)[None, None, :] / 255.0
    out = 1 - (1 - a) * (1 - c * m[..., None])
    return Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))


def photo_accent(im, photo, duotone, opacity, mask_top=0.30, mask_bottom=0.92, power=1.5):
    """The real photo as a duotone ghost: visible but clearly beneath the gradient."""
    if photo.size != im.size:
        photo = photo.resize(im.size, Image.LANCZOS)
    duo = grade(photo, duotone[0], duotone[1], desat=0.15, mix=0.9)
    duo = np.asarray(duo.convert("RGB"), dtype=np.float32)
    y = np.linspace(0, 1, im.size[1], dtype=np.float32)
    w = np.clip((y - mask_top) / max(mask_bottom - mask_top, 1e-6), 0, 1)
    w = (w ** power * opacity)[:, None, None] * 255.0
    base = np.asarray(im.convert("RGB"), dtype=np.float32)
    out = base * (1 - w / 255.0) + duo * (w / 255.0)
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))


def design_medina_v3(photo):
    W, H = photo.size
    im = multistop_gradient([
        (0.00, "#120E33"), (0.34, "#2A1B5E"), (0.58, "#5C2A6E"),
        (0.76, "#B4506B"), (0.90, "#F2A35B"), (1.00, "#FFD9A0"),
    ], size=(photo.size[0], photo.size[1]))
    im = radial_lift(im, W * 0.5, H * 0.88, 900, hx("#FFC178"), 0.85)
    im = radial_lift(im, W * 0.5, H * 0.30, 700, hx("#3A2A7E"), 0.35)
    im = mihrab_arcs(im, hx("#FFD9A0"), 0.55, corners=("tl", "tr"), n=11, r0=110, dr=105)
    im = photo_accent(im, photo, ("#1B1440", "#F2B35B"), 0.30)
    im = mihrab_arcs(im, hx("#FFE7BE"), 0.30, corners=("tl", "tr"), n=6, r0=140, dr=150)
    im = calm_zones(im, "#120E33", top=0.14, bottom=0.10)
    im = vignette(im, 0.16)
    return grain(im, 0.010)


def design_quds_v3(photo):
    W, H = photo.size
    im = multistop_gradient([
        (0.00, "#101F4E"), (0.28, "#1B3F7E"), (0.52, "#1E62A0"),
        (0.72, "#2E8EA6"), (0.88, "#C99A3F"), (1.00, "#F0CF7A"),
    ], angle_deg=115, size=(photo.size[0], photo.size[1]))
    im = radial_lift(im, W * 0.28, H * 0.80, 850, hx("#F0CF7A"), 0.85)
    im = radial_lift(im, W * 0.75, H * 0.22, 620, hx("#3A6FC0"), 0.50)
    im = star_lattice(im, 300, hx("#F0CF7A"), 0.42, top=255, bottom=90)
    im = photo_accent(im, photo, ("#0C1536", "#F0CF7A"), 0.16, mask_top=0.30, mask_bottom=0.78)
    im = octagon_band(im, hx("#FFE7AE"), 0.16, band_top=0.84, cell=170)
    im = calm_zones(im, "#0A1230", top=0.06, bottom=0.06)
    return vignette(im, 0.12)


def design_kaaba_v3(photo):
    W, H = photo.size
    im = multistop_gradient([
        (0.00, "#02080E"), (0.35, "#04141E"), (0.62, "#07333B"),
        (0.82, "#0E5A57"), (1.00, "#123B3E"),
    ], size=(photo.size[0], photo.size[1]))
    im = radial_lift(im, W * 0.5, H * 0.70, 1000, hx("#0E5A57"), 0.55)
    im = photo_accent(im, photo, ("#051019", "#6FC4B8"), 0.22, mask_top=0.30, mask_bottom=0.95, power=1.8)
    im = tawaf_ring(im, W * 0.5, H * 0.70, 660, hx("#9FE0D6"), 0.50, width=16)
    im = tawaf_ring(im, W * 0.5, H * 0.70, 480, hx("#9FE0D6"), 0.34, width=9)
    im = tawaf_ring(im, W * 0.5, H * 0.70, 300, hx("#CFF3EC"), 0.22, width=5)
    im = calm_zones(im, "#02080E", top=0.44, bottom=0.14)
    return vignette(im, 0.26)


DESIGNS = {"medina_01": design_medina_v3, "quds_01": design_quds_v3, "kaaba_01": design_kaaba_v3}

if __name__ == "__main__":
    for pid, cfg in PACKS.items():
        hero = load_crop(cfg["src"], cfg["box"], cfg.get("master", (1600, 2560)))
        DESIGNS[pid](hero).save(f"{OUT}/{pid}_v3.jpg", quality=92)
        print(pid, "hero v3 done")
