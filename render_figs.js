#!/usr/bin/env node
/**
 * render_figs.js —— 把目录里的 SVG 逐个用 Chrome 渲染成 2x PNG
 *
 * 用法：node render_figs.js <svgDir> <outDir>
 * 说明：输入路径尽量用 ASCII（Chrome 打开中文路径容易失败），输出目录可以是中文。
 */
const fs = require('fs');
const path = require('path');

const CANDIDATES = [
  process.env.PLAYWRIGHT_CORE,
  '/Users/kenneth/.npm/_npx/dea9475797100b20/node_modules/playwright-core',
  '/Users/kenneth/codes/baiwang/etax-person/node_modules/playwright-core',
].filter(Boolean);

function loadPlaywright() {
  for (const p of CANDIDATES) {
    try {
      if (fs.existsSync(p)) return require(p);
    } catch (e) { /* try next */ }
  }
  console.error('找不到 playwright-core，可用 PLAYWRIGHT_CORE 环境变量指定路径');
  process.exit(1);
}

const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';

(async () => {
  const [svgDir, outDir] = process.argv.slice(2);
  if (!svgDir || !outDir) {
    console.error('用法：node render_figs.js <svgDir> <outDir>');
    process.exit(1);
  }
  fs.mkdirSync(outDir, { recursive: true });
  const { chromium } = loadPlaywright();
  const browser = await chromium.launch({
    executablePath: CHROME,
    headless: true,
    args: ['--no-sandbox', '--disable-gpu', '--hide-scrollbars'],
  });

  const files = fs.readdirSync(svgDir).filter((f) => f.endsWith('.svg')).sort();
  if (files.length === 0) {
    console.error(`目录里没有 SVG：${svgDir}`);
    process.exit(1);
  }

  for (const file of files) {
    const svg = fs.readFileSync(path.join(svgDir, file), 'utf8');
    const m = svg.match(/<svg[^>]*\bwidth="(\d+)"[^>]*\bheight="(\d+)"/);
    if (!m) {
      console.error(`无法从 SVG 读取宽高：${file}`);
      process.exit(1);
    }
    const width = Number(m[1]);
    const height = Number(m[2]);
    const page = await browser.newPage({
      viewport: { width, height },
      deviceScaleFactor: 2,
    });
    await page.goto('file://' + path.resolve(svgDir, file));
    await page.evaluate(() => document.fonts && document.fonts.ready);
    await page.screenshot({ path: path.join(outDir, file.replace(/\.svg$/, '.png')) });
    await page.close();
    console.log(`rendered ${file} ${width}x${height} -> 2x`);
  }
  await browser.close();
})().catch((e) => {
  console.error(e);
  process.exit(1);
});
