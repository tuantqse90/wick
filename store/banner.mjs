// Renders the store banner (1200x600) from two screenshots, with headless Chrome.
// Run: node banner.mjs   (writes banner.png next to this file)
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';

const HERE = path.dirname(new URL(import.meta.url).pathname);
const [a, b, out] = [path.join(HERE, 'screenshots/3-token.png'), path.join(HERE, 'screenshots/2-home.png'), path.join(HERE, 'banner.png')];
const FONTS = path.join(HERE, '../android/app/src/main/res/font');
const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const mark = (h) => `<svg width="${h * 0.6}" height="${h}" viewBox="0 0 24 40"><defs><linearGradient id="m" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#9945FF"/><stop offset="1" stop-color="#19FB9B"/></linearGradient></defs><path d="M12 2v36" stroke="#F3F3F7" stroke-width="2.8" stroke-linecap="round"/><rect x="4" y="6" width="16" height="15" rx="4.5" fill="url(#m)"/></svg>`;
const phone = (src, x, y, h) => `<div style="position:absolute;left:${x}px;top:${y}px;width:${Math.round(h * 1080 / 2424)}px;height:${h}px;border-radius:34px;overflow:hidden;box-shadow:0 30px 80px rgba(0,0,0,.55),0 0 0 1.5px #2B2B39;background:#07070D"><img src="file://${path.resolve(src)}" style="width:100%;height:100%;display:block"></div>`;
const html = `<style>
@font-face{font-family:Figtree;src:url(file://${FONTS}/figtree_semibold.ttf);font-weight:600}
@font-face{font-family:Figtree;src:url(file://${FONTS}/figtree_bold.ttf);font-weight:700}
*{box-sizing:border-box;margin:0}html,body{width:1200px;height:600px;overflow:hidden;background:#07070D;color:#F3F3F7;font-family:Figtree,sans-serif}
body{background-image:radial-gradient(760px 560px at 72% 50%,rgba(84,104,255,.24),transparent 70%)}
.b{position:absolute;left:76px;top:72px;display:flex;align-items:center;gap:16px;font-size:54px;font-weight:700;letter-spacing:-.02em}
h1{position:absolute;left:76px;bottom:76px;font-size:92px;line-height:1.02;letter-spacing:-.03em;font-weight:700}h1 span{color:#9B9BAD}
</style><div class="b">${mark(64)}Wick</div><h1>Trade the<br><span>long tail.</span></h1>${phone(a, 566, 84, 660)}${phone(b, 884, -176, 660)}`;
const f = path.join(fs.mkdtempSync(path.join(process.env.TMPDIR || '/tmp', 'wick-banner-')), 'banner.html');
fs.writeFileSync(f, html);
execFileSync(CHROME, ['--headless=new', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1', '--window-size=1200,600', `--screenshot=${out}`, `file://${path.resolve(f)}`], { stdio: 'ignore' });
console.log(out);
