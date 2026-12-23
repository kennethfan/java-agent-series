"""生成 A13（前沿与评估基准）公众号封面。
构图：左侧「前沿 / 与评估基准」大标题，右侧协议栈「MCP / A2A / AG-UI / Computer Use」。
主题：靛蓝紫；在手机缩略显示时仍能看清主标题。
"""
import time
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent / "13-Frontier-figs"
W, H = 1880, 800
BG, TEXT, SUB, MUTED = (20, 17, 38), (244, 242, 255), (168, 162, 200), (120, 114, 155)
ACCENT, ACCENT2 = (124, 107, 214), (91, 79, 158)
CARD, CARD_BD, GRID = (30, 26, 54), (58, 51, 99), (27, 24, 47)

F_CAND = [
    "/System/Library/Fonts/STHeiti Medium.ttc",
    "/System/Library/Fonts/Hiragino Sans GB.ttc",
    "/System/Library/Fonts/PingFang.ttc",
]
M_CAND = ["/System/Library/Fonts/Menlo.ttc", "/System/Library/Fonts/SFMono-Regular.otf"]


def F(s):
    for p in F_CAND:
        try:
            return ImageFont.truetype(p, s)
        except Exception:
            pass
    return ImageFont.load_default()


def M(s):
    for p in M_CAND:
        try:
            return ImageFont.truetype(p, s)
        except Exception:
            pass
    return ImageFont.load_default()


img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
for x in range(0, W, 48):
    d.line([(x, 0), (x, H)], fill=GRID)
for y in range(0, H, 48):
    d.line([(0, y), (W, y)], fill=GRID)

d.rectangle([78, 150, 85, 700], fill=ACCENT)

d.text((140, 150), "JAVA AGENT 开发实战 · 13/13", font=F(42), fill=ACCENT)
d.text((140, 285), "前沿", font=F(140), fill=TEXT)
d.text((140, 430), "与评估基准", font=F(110), fill=TEXT)
d.text((140, 545), "协议在变，评估要稳", font=F(46), fill=SUB)
d.text((140, 625), "MCP · A2A · AG-UI · Computer Use · Benchmarks", font=F(30), fill=SUB)
d.text((140, 702), "JDK 17  ·  Maven 3.9  ·  Offline Lab", font=M(30), fill=MUTED)

BX, BW, BH = 1080, 700, 96
labels = ["MCP", "A2A", "AG-UI", "Computer Use"]
for i, label in enumerate(labels):
    by = 120 + i * 142
    d.rounded_rectangle([BX, by, BX + BW, by + BH], radius=18, fill=CARD, outline=CARD_BD, width=3)
    d.rectangle([BX + 2, by + 20, BX + 9, by + BH - 20],
                fill=ACCENT if i != 3 else ACCENT2)
    f = F(62 if len(label) <= 5 else 58)
    tw = d.textlength(label, font=f)
    d.text((BX + (BW - tw) / 2, by + 16), label, font=f, fill=TEXT)
    if i < len(labels) - 1:
        ay1, ay2 = by + BH + 6, by + 142 - 6
        d.line([(BX + BW / 2, ay1), (BX + BW / 2, ay2)], fill=ACCENT, width=6)
        d.polygon([(BX + BW / 2, ay2 + 4), (BX + BW / 2 - 12, ay2 - 12),
                   (BX + BW / 2 + 12, ay2 - 12)], fill=ACCENT)

d.line([(BX + BW, 594), (BX + BW + 54, 594), (BX + BW + 54, 168), (BX + BW, 168)],
       fill=ACCENT, width=6, joint="curve")
d.polygon([(BX + BW, 168), (BX + BW + 18, 156), (BX + BW + 18, 180)], fill=ACCENT)

d.text((BX, 710), "看得清边界，才追得上前沿", font=F(40), fill=MUTED)

ts = int(time.time())
out = OUT / f"a13-cover-{ts}.png"
img.save(out)
img.resize((1080, round(1080 * H / W)), Image.LANCZOS).save(OUT / f"a13-cover-{ts}-1080.png")
print(out)
print(OUT / f"a13-cover-{ts}-1080.png")
