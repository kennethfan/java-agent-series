"""Agent 系列某篇的代码截图一键构建（幂等：每次全量重生成）。

用法：python3 build_agent_code.py 01-Agent的本质

说明：代码截图保持原宽幅样式（不放大、不折行），一个代码块对应一张 code-N.png。
内容配图（fig*.png）另行按手机端竖排规格生成。

流程：
  1. 读取 <篇目>.src.md，抽出 Markdown 代码块
  2. 清空本篇 figs 目录下旧的 code-*.png（保证编号与正文严格对应）
  3. Pygments 渲染 → 临时 HTML（放在 /tmp，避开中文路径）
  4. jet-hub-shots.js 截图 → code-1..N.png
  5. 校验张数与尺寸，异常直接报错退出
"""
import re
import shutil
import subprocess
import sys
from pathlib import Path

from pygments import highlight
from pygments.lexers import (
    BashLexer,
    JavaLexer,
    JsonLexer,
    TextLexer,
    XmlLexer,
)
from pygments.formatters import HtmlFormatter

BASE = Path(__file__).resolve().parent
SHOTS = BASE.parent / "jet-hub-shots.js"

stem = sys.argv[1] if len(sys.argv) > 1 else ""
if not stem:
    sys.exit("用法：python3 build_agent_code.py <篇目名>，如 01-Agent的本质")

md_path = BASE / f"{stem}.src.md"
if not md_path.exists():
    sys.exit(f"找不到 {stem}.src.md（代码截图必须从保留代码块的源稿生成）")

figs = BASE / f"{stem}-figs"
md = md_path.read_text(encoding="utf-8")
blocks = re.findall(r"```(\w*)\n(.*?)```", md, re.S)
if not blocks:
    sys.exit(f"{md_path.name} 里没有代码块，无法构建")
print(f"[1/5] 源稿 {md_path.name}，代码块 {len(blocks)} 个")

LEXERS = {
    "java": JavaLexer(),
    "xml": XmlLexer(),
    "json": JsonLexer(),
    "bash": BashLexer(),
    "sh": BashLexer(),
    "text": TextLexer(),
}
fmt = HtmlFormatter(style="monokai", nowrap=False)

parts = []
for lang, code in blocks:
    lexer = LEXERS.get(lang.lower(), TextLexer()) if lang else TextLexer()
    body = highlight(code.rstrip("\n"), lexer, fmt)
    parts.append(
        f'<section style="width:fit-content;max-width:1140px;background:#272822;'
        f'border:1px solid #3d4037;border-radius:10px;padding:16px 20px;'
        f'margin:0 0 22px;overflow:hidden;">{body}</section>'
    )

doc = f"""<!DOCTYPE html><html lang="zh-CN"><head><meta charset="UTF-8"><style>
body{{margin:0;padding:24px;background:#0f1115;}}
.highlight{{background:transparent;}}
section pre{{margin:0;font-family:'SF Mono',Menlo,Consolas,'PingFang SC',monospace;
font-size:15px;line-height:1.7;white-space:pre;}}
{fmt.get_style_defs('.highlight')}
</style></head><body>
{"".join(parts)}
</body></html>"""

tmp_dir = Path("/tmp/agent-code-build")
if tmp_dir.exists():
    shutil.rmtree(tmp_dir)
tmp_dir.mkdir(parents=True)
preview = tmp_dir / "_code_preview.html"
preview.write_text(doc, encoding="utf-8")
print(f"[2/5] 预览 HTML → {preview}")

figs.mkdir(parents=True, exist_ok=True)
old = list(figs.glob("code-*.png"))
for f in old:
    f.unlink()
print(f"[3/5] 已清理旧截图 {len(old)} 张")

res = subprocess.run(
    ["node", str(SHOTS), str(preview), str(figs)],
    capture_output=True, text=True,
)
if res.returncode != 0:
    sys.exit(f"截图失败：\n{res.stderr[-800:]}")
shot = re.search(r"ALL DONE, (\d+) 张截图", res.stdout)
print(f"[4/5] 截图完成：{shot.group(1) if shot else '?'} 张")

from PIL import Image

pngs = sorted(figs.glob("code-*.png"),
              key=lambda p: int(re.search(r"code-(\d+)", p.name).group(1)))
nums = [int(re.search(r"code-(\d+)", p.name).group(1)) for p in pngs]
ok = True
if len(pngs) != len(blocks):
    print(f"  ✗ 张数不符：期望 {len(blocks)}，实际 {len(pngs)}")
    ok = False
if nums != list(range(1, len(pngs) + 1)):
    print(f"  ✗ 编号不连续：{nums}")
    ok = False
for p in pngs:
    w, h = Image.open(p).size
    if w < 200 or h < 40:
        print(f"  ✗ 尺寸异常：{p.name} {w}x{h}")
        ok = False

print(f"[5/5] 校验{'通过' if ok else '失败'}：{len(pngs)} 张，编号 1..{len(pngs)}")
if not ok:
    sys.exit(1)
