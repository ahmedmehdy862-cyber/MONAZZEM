#!/usr/bin/env python3
"""A/B preview sheet: gradient-led (v3) vs photo-led (v2) heroes per pack,
both rendered with the app's real veil and UI text, for Ahmed's pick."""
import os
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import preview_sheet as ps

OUT = os.environ.get("PACK_OUT", "/tmp/design")

if __name__ == "__main__":
    margin = 20
    label_h = 46
    row_h = ps.PHONE_H + label_h + 24
    title_h = 96
    sheet_w = 2 * ps.PHONE_W + 3 * margin + 40
    sheet_h = title_h + 3 * row_h + 70
    sheet = Image.new("RGB", (sheet_w, sheet_h), (16, 24, 38))
    d = ImageDraw.Draw(sheet)

    d.text((sheet_w - 40, 26), "أي اتجاه للحزم؟ معاينة بنصوص الواجهة نفسها",
           font=ps.font("NotoSansArabic-Bold.ttf", 26), fill=(246, 249, 252), anchor="ra", direction="rtl")
    d.text((sheet_w - 40, 62), "أ: التدرج اللوني هو الأساس والصورة ظل خفيف   ·   ب: الصورة هي الأساس بتلوين خفيف",
           font=ps.font("NotoSansArabic-Regular.ttf", 18), fill=(199, 207, 221), anchor="ra", direction="rtl")

    for row, (pid, cfg) in enumerate(ps.PACKS.items()):
        y0 = title_h + row * row_h
        d.text((sheet_w - 40, y0 + 6), f"{cfg['ar']}، ثيم {cfg['theme'].split(' · ')[0]}",
               font=ps.font("NotoSansArabic-Bold.ttf", 20), fill=(230, 235, 243), anchor="ra", direction="rtl")
        for col, (tag, ver, ar_label) in enumerate([("أ", "v3", "التدرج أولًا"), ("ب", "v2", "الصورة أولًا")]):
            master = Image.open(f"{OUT}/{pid}_{ver}.jpg").convert("RGB")
            x = sheet_w - 40 - ps.PHONE_W - col * (ps.PHONE_W + margin)  # RTL: variant أ on the right
            y = y0 + label_h
            sheet.paste(ps.phone_mock(master, cfg), (x, y))
            d.text((x + ps.PHONE_W // 2, y + ps.PHONE_H + 6), f"{tag} · {ar_label}",
                   font=ps.font("NotoSansArabic-Medium.ttf", 16), fill=(199, 207, 221), anchor="ma", direction="rtl")

    d.text((sheet_w - 40, sheet_h - 40), "اختر أ أو ب لكل حزمة — أو لكل الحزم معًا. لا يُرفع شيء قبل موافقتك.",
           font=ps.font("NotoSansArabic-Regular.ttf", 17), fill=(156, 166, 184), anchor="ra", direction="rtl")
    sheet.save(f"{OUT}/preview-sheet-ab.jpg", quality=92)
    print("sheet", sheet.size)
