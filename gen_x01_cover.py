"""生成 X1（MCP 服务端开发 Java）公众号封面。
构图：左侧 MCP / 服务端实战大标题，右侧协议传输栈「stdio / Streamable HTTP / tools/list / Host/Origin」。
主题：靛蓝紫；在手机缩略显示时仍能看清主标题。
"""
import time
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent / "X1-MCPServer-figs"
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

d.text((140, 150), "JAVA AGENT 开发实战 · 番外 X1/2", font=F(42), fill=ACCENT)
d.text((140, 270), "MCP", font=F(160), fill=TEXT)
d.text((140, 440), "服务端实战", font=F(126), fill=TEXT)
d.text((140, 590), "把本地工具，接进 Agent 的工具箱", font=F(44), fill=SUB)
d.text((140, 660), "Java SDK 2.2.1 · stdio · Streamable HTTP · Tomcat", font=F(29), fill=SUB)
d.text((140, 718), "JDK 17  ·  Maven 3.9  ·  jenv", font=M(28), fill=MUTED)

BX, BW, BH = 1080, 700, 96
labels = ["stdio", "Streamable HTTP", "tools/list", "Host / Origin"]
for i, label in enumerate(labels):
    by = 120 + i * 142
    d.rounded_rectangle([BX, by, BX + BW, by + BH], radius=18, fill=CARD, outline=CARD_BD, width=3)
    d.rectangle([BX + 2, by + 20, BX + 9, by + BH - 20],
                fill=ACCENT if i != 3 else ACCENT2)
    f = F(62 if len(label) <= 6 else 56)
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

d.text((BX, 710), "本地工具，标准接口", font=F(40), fill=MUTED)

ts = int(time.time())
out = OUT / f"x01-cover-{ts}.png"
img.save(out)
img.resize((1080, round(1080 * H / W)), Image.LANCZOS).save(OUT / f"x01-cover-{ts}-1080.png")
print(out)
print(OUT / f"x01-cover-{ts}-1080.png")
