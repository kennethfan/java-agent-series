"""生成 A1（一个 Agent 的本质）公众号封面（手机可读大字版）。
构图：左侧大标题，右侧竖排「模型决策 / 工具执行 / 结果回填」循环卡片。
主题：靛蓝紫。手机端缩略显示时仍能看清主标题与核心概念。
"""
import time
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent / "01-Agent的本质-figs"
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

# 左侧强调条
d.rectangle([78, 150, 85, 700], fill=ACCENT)

# 左侧大标题（在 343px 手机宽度下仍约有 20px+）
d.text((140, 150), "JAVA AGENT 开发实战 · 01/13", font=F(42), fill=ACCENT)
d.text((140, 248), "一个 Agent", font=F(112), fill=TEXT)
d.text((140, 380), "的本质", font=F(112), fill=TEXT)
d.text((140, 520), "模型 + 工具 + 循环", font=F(68), fill=TEXT)
d.text((140, 620), "用 Java 从零手写最小闭环", font=F(42), fill=SUB)
d.text((140, 700), "JDK 17  ·  Maven 3.9  ·  DeepSeek", font=M(32), fill=MUTED)

# 右侧竖排循环
BX, BW, BH = 1110, 660, 120
for i, label in enumerate(["模型决策", "工具执行", "结果回填"]):
    by = 140 + i * 156
    d.rounded_rectangle([BX, by, BX + BW, by + BH], radius=18, fill=CARD, outline=CARD_BD, width=3)
    d.rectangle([BX + 2, by + 22, BX + 9, by + BH - 22], fill=ACCENT if i != 1 else ACCENT2)
    f = F(64)
    tw = d.textlength(label, font=f)
    d.text((BX + (BW - tw) / 2, by + 28), label, font=f, fill=TEXT)
    if i < 2:
        ay1, ay2 = by + BH + 6, by + 156 - 6
        d.line([(BX + BW / 2, ay1), (BX + BW / 2, ay2)], fill=ACCENT, width=6)
        d.polygon([(BX + BW / 2, ay2 + 4), (BX + BW / 2 - 12, ay2 - 12),
                   (BX + BW / 2 + 12, ay2 - 12)], fill=ACCENT)

# 右侧回环箭头（结果回填 -> 模型决策）
d.line([(BX + BW, 512), (BX + BW + 54, 512), (BX + BW + 54, 200), (BX + BW, 200)],
       fill=ACCENT, width=6, joint="curve")
d.polygon([(BX + BW, 200), (BX + BW + 18, 188), (BX + BW + 18, 212)], fill=ACCENT)

# 右侧底部说明
d.text((BX, 664), "while 循环  ·  状态在 messages", font=F(42), fill=MUTED)
d.text((BX, 726), "模型只提议，执行在 Java 代码", font=F(36), fill=MUTED)

ts = int(time.time())
out = OUT / f"a1-cover-{ts}.png"
img.save(out)
img.resize((1080, round(1080 * H / W)), Image.LANCZOS).save(OUT / f"a1-cover-{ts}-1080.png")
print(out)
print(OUT / f"a1-cover-{ts}-1080.png")
