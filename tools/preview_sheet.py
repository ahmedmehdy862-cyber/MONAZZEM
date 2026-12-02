#!/usr/bin/env python3
"""Preview sheet: designed backgrounds rendered the way the app renders them.

Phone mock = ContentScale.Crop to a phone ratio, then the app's real veil
(vertical gradient of the theme ink, 45% -> 70% at full intensity), then real
UI text: greeting, next-prayer countdown, glass prayer card, wird card.
Windows band = the central landscape crop of the same master with the same veil.
"""
from datetime import date

import numpy as np
from PIL import Image, ImageDraw, ImageFont

# The sample date is computed, never hardcoded: weekday and digits always agree.
_SAMPLE_DATE = date(2026, 12, 2)
_WEEKDAYS_AR = ["الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد"]
_MONTHS_AR = ["يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
              "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"]
_AR_DIGITS = "٠١٢٣٤٥٦٧٨٩"


def arabic_date(d):
    return f"{_WEEKDAYS_AR[d.weekday()]}، {''.join(_AR_DIGITS[int(c)] for c in str(d.day))} {_MONTHS_AR[d.month - 1]} {''.join(_AR_DIGITS[int(c)] for c in str(d.year))}"

PHONE_W, PHONE_H = 500, 1000
WIN_W, WIN_H = 500, 281

F = "/usr/share/fonts/truetype/noto/"
def font(name, size):
    return ImageFont.truetype(F + name, size, layout_engine=ImageFont.Layout.RAQM)

def latin(size):
    return ImageFont.truetype(F + "NotoSans-Regular.ttf", size)

def rgb(h, a=255):
    return (int(h[1:3], 16), int(h[3:5], 16), int(h[5:7], 16), a)

PRIMARY = (246, 249, 252, 255)
SECONDARY = (199, 207, 221, 255)
MUTED = (156, 166, 184, 255)

PACKS = {
    "medina_01": dict(ar="المدينة المنورة", theme="فجر · dawn", ink="#1B1B3A", accent="#F2B35B",
                      lic="CC0 · TheHadiRahim"),
    "quds_01": dict(ar="قبة الصخرة", theme="زخرفة · geometry", ink="#0F1B3D", accent="#D9A94A",
                    lic="CC BY-SA 4.0 · Godot13"),
    "kaaba_01": dict(ar="الكعبة المشرفة", theme="ليل المسجد · night", ink="#071522", accent="#7FD6C8",
                     lic="CC BY-SA 4.0 · Adli Wahid"),
}


def crop_fill(im, tw, th):
    w, h = im.size
    s = max(tw / w, th / h)
    nw, nh = round(w * s), round(h * s)
    im = im.resize((nw, nh), Image.LANCZOS)
    x, y = (nw - tw) // 2, (nh - th) // 2
    return im.crop((x, y, x + tw, y + th))


def veil(size, ink, top_a=0.45, bot_a=0.70):
    w, h = size
    alpha = np.tile((np.linspace(top_a, bot_a, h, dtype=np.float32)[:, None] * 255), (1, w)).astype(np.uint8)
    v = Image.new("RGBA", size, rgb(ink, 0))
    v.putalpha(Image.fromarray(alpha, "L"))
    return v


def glass(im, box, radius=22):
    overlay = Image.new("RGBA", im.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    od.rounded_rectangle(box, radius=radius, fill=(255, 255, 255, 22),
                         outline=(255, 255, 255, 38), width=1)
    im.alpha_composite(overlay)


def phone_mock(master, cfg):
    im = crop_fill(master, PHONE_W, PHONE_H).convert("RGBA")
    im = Image.alpha_composite(im, veil(im.size, cfg["ink"]))
    d = ImageDraw.Draw(im)
    acc = rgb(cfg["accent"])
    r = PHONE_W - 26  # right margin (RTL)
    # status bar (٦:١٠ مساءً، قبل العشاء بـ ٤٦ دقيقة — كل الأرقام في المعاينة متسقة)
    d.text((26, 18), "٦:١٠", font=font("NotoSansArabic-Medium.ttf", 16), fill=SECONDARY, anchor="la", direction="rtl")
    # greeting — نص التطبيق الحقيقي في المساء
    d.text((r, 64), "مساء الخير، أحمد", font=font("NotoSansArabic-Bold.ttf", 27), fill=PRIMARY, anchor="ra", direction="rtl")
    d.text((r, 100), arabic_date(_SAMPLE_DATE), font=font("NotoSansArabic-Regular.ttf", 17), fill=SECONDARY, anchor="ra", direction="rtl")
    # next prayer countdown
    d.text((r, 168), "العشاء بعد ٤٦ دقيقة", font=font("NotoSansArabic-Medium.ttf", 24), fill=acc, anchor="ra", direction="rtl")
    # prayer card
    glass(im, (26, 560, PHONE_W - 26, 648))
    d.text((PHONE_W - 48, 580), "الفجر ٠٥:١٢، الظهر ١١:٥٤، العصر ١٥:١٥",
           font=font("NotoSansArabic-Regular.ttf", 17), fill=PRIMARY, anchor="ra", direction="rtl")
    d.text((PHONE_W - 48, 612), "المغرب ١٧:٣٢، العشاء ١٨:٥٦",
           font=font("NotoSansArabic-Regular.ttf", 17), fill=SECONDARY, anchor="ra", direction="rtl")
    # wird card with progress
    glass(im, (26, 672, PHONE_W - 26, 748))
    d.text((PHONE_W - 48, 692), "ورد اليوم", font=font("NotoSansArabic-Medium.ttf", 17), fill=PRIMARY, anchor="ra", direction="rtl")
    d.text((48, 692), "٣ من ٥", font=font("NotoSansArabic-Regular.ttf", 16), fill=SECONDARY, anchor="la", direction="rtl")
    track = Image.new("RGBA", im.size, (0, 0, 0, 0))
    td = ImageDraw.Draw(track)
    td.rounded_rectangle((48, 722, PHONE_W - 48, 730), radius=4, fill=(255, 255, 255, 30))
    im.alpha_composite(track)
    d.rounded_rectangle((48 + (PHONE_W - 96) * 2 // 5, 722, PHONE_W - 48, 730), radius=4, fill=acc)
    # task line
    glass(im, (26, 772, PHONE_W - 26, 824))
    d.text((PHONE_W - 48, 786), "مراجعة درس التجويد", font=font("NotoSansArabic-Regular.ttf", 17),
           fill=PRIMARY, anchor="ra", direction="rtl")
    return im


def windows_mock(master, cfg):
    im = crop_fill(master, WIN_W, WIN_H).convert("RGBA")
    im = Image.alpha_composite(im, veil(im.size, cfg["ink"]))
    d = ImageDraw.Draw(im)
    acc = rgb(cfg["accent"])
    d.text((WIN_W - 20, 22), "مساء الخير، أحمد", font=font("NotoSansArabic-Bold.ttf", 19),
           fill=PRIMARY, anchor="ra", direction="rtl")
    d.text((WIN_W - 20, 52), "العشاء بعد ٤٦ دقيقة", font=font("NotoSansArabic-Medium.ttf", 16),
           fill=acc, anchor="ra", direction="rtl")
    glass(im, (20, WIN_H - 96, WIN_W - 20, WIN_H - 20), radius=16)
    d.text((WIN_W - 40, WIN_H - 82), "الفجر ٠٥:١٢، الظهر ١١:٥٤، العصر ١٥:١٥ · المغرب ١٧:٣٢",
           font=font("NotoSansArabic-Regular.ttf", 14), fill=PRIMARY, anchor="ra", direction="rtl")
    d.text((WIN_W - 40, WIN_H - 52), "ورد اليوم ٣ من ٥، مراجعة درس التجويد",
           font=font("NotoSansArabic-Regular.ttf", 14), fill=SECONDARY, anchor="ra", direction="rtl")
    return im


if __name__ == "__main__":
    cols = []
    for pid, cfg in PACKS.items():
        import os
        master = Image.open(f"{os.environ.get('PACK_OUT', '/tmp/design')}/{pid}_v2.jpg").convert("RGB")
        col = Image.new("RGB", (540, 1380), (0, 0, 0))
        col.paste(phone_mock(master, cfg), (20, 20))
        col.paste(windows_mock(master, cfg), (20, 1044))
        cols.append((pid, cfg, col))
    sheet = Image.new("RGB", (3 * 580 + 40, 1470), (16, 24, 38))
    d = ImageDraw.Draw(sheet)
    d.text((sheet.size[0] - 40, 18), "حزم الخلفيات المصممة: معاينة بنصوص الواجهة كما ستظهر في التطبيق",
           font=font("NotoSansArabic-Bold.ttf", 24), fill=(246, 249, 252), anchor="ra", direction="rtl")
    for i, (pid, cfg, col) in enumerate(cols):
        x = 20 + i * 580
        sheet.paste(col, (x, 70))
        d.text((x + 520, 1408), f"{cfg['ar']}، ثيم {cfg['theme'].split(' · ')[0]}",
               font=font("NotoSansArabic-Regular.ttf", 16), fill=(230, 235, 243), anchor="ra", direction="rtl")
        d.text((x + 20, 1430), f"{pid} · {cfg['theme'].split(' · ')[1]} theme · {cfg['lic']}",
               font=latin(13), fill=(150, 160, 178), anchor="la")
    sheet.save("/tmp/design/preview-sheet-v2.jpg", quality=92)
    print("sheet", sheet.size)
