"""生成 A11（框架选型与迁移）公众号封面。
构图：左侧大标题，右侧竖排「版本矩阵 / 边界适配 / 框架实验室 / 迁移回归」。
主题：靛蓝紫。手机缩略显示时仍能看清主标题。
"""
import time
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent / "11-框架选型-figs"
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

d.text((140, 150), "JAVA AGENT 开发实战 · 11/13", font=F(42), fill=ACCENT)
d.text((140, 300), "框架", font=F(140), fill=TEXT)
d.text((140, 445), "选型与迁移", font=F(110), fill=TEXT)
d.text((140, 565), "不重复造轮子，也不把轮子焊死在业务上", font=F(43), fill=SUB)
d.text((140, 640), "Spring AI · LangChain4j · openai-java · ADK · LangGraph4j", font=F(29), fill=SUB)
d.text((140, 702), "JDK 17  ·  Maven 3.9  ·  DeepSeek", font=M(30), fill=MUTED)

BX, BW, BH = 1080, 700, 96
labels = ["版本矩阵", "边界适配", "框架实验室", "迁移回归"]
for i, label in enumerate(labels):
    by = 120 + i * 142
    d.rounded_rectangle([BX, by, BX + BW, by + BH], radius=18, fill=CARD, outline=CARD_BD, width=3)
    d.rectangle([BX + 2, by + 20, BX + 9, by + BH - 20],
                fill=ACCENT if i != 2 else ACCENT2)
    f = F(58)
    tw = d.textlength(label, font=f)
    d.text((BX + (BW - tw) / 2, by + 18), label, font=f, fill=TEXT)
    if i < len(labels) - 1:
        ay1, ay2 = by + BH + 6, by + 142 - 6
        d.line([(BX + BW / 2, ay1), (BX + BW / 2, ay2)], fill=ACCENT, width=6)
        d.polygon([(BX + BW / 2, ay2 + 4), (BX + BW / 2 - 12, ay2 - 12),
                   (BX + BW / 2 + 12, ay2 - 12)], fill=ACCENT)

d.line([(BX + BW, 594), (BX + BW + 54, 594), (BX + BW + 54, 168), (BX + BW, 168)],
       fill=ACCENT, width=6, joint="curve")
d.polygon([(BX + BW, 168), (BX + BW + 18, 156), (BX + BW + 18, 180)], fill=ACCENT)

d.text((BX, 710), "先边界，后框架", font=F(40), fill=MUTED)

ts = int(time.time())
out = OUT / f"a11-cover-{ts}.png"
img.save(out)
img.resize((1080, round(1080 * H / W)), Image.LANCZOS).save(OUT / f"a11-cover-{ts}-1080.png")
print(out)
print(OUT / f"a11-cover-{ts}-1080.png")
