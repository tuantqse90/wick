// Cuts the demo video: the emulator recordings in raw/ play on a phone drawn by stage.html, next to a title, under the
// voice lines in voice/. Chrome draws every frame; ffmpeg joins them with the sound.
//
//   node render.mjs                 the whole film, out/wick-demo.mp4 (1920x1080, 30 fps)
//   node render.mjs pay             only the scenes whose id has that word, out/wick-pay.mp4
//   node render.mjs --redo 06-alert,12-close      draw only those scenes again, then join the whole film
//   node render.mjs --shot 01-vision:9.5,p1-pay:6    single frames, out/shots/<scene>-<seconds>.png
//   node render.mjs --poster                      the still pictures at the top of the README, ../docs/<name>.png
//
// Needs: npm install (playwright-core), Google Chrome, ffmpeg. Run scripts/tts.py and record.sh first.
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync, spawn } from 'node:child_process';
import { chromium } from 'playwright-core';

const HERE = path.dirname(new URL(import.meta.url).pathname);
const OUT = path.join(HERE, 'out'), TMP = path.join(HERE, '.cache', 'render'), FRAMES = path.join(HERE, '.cache', 'frames');
for (const d of [OUT, TMP, FRAMES]) fs.mkdirSync(d, { recursive: true });
const FPS = 30, GAP = 0.7, WORKERS = 3;
const sh = (cmd, args) => execFileSync(cmd, args, { stdio: ['ignore', 'pipe', 'pipe'] }).toString();
const ff = (args) => sh('ffmpeg', ['-v', 'error', '-y', ...args]);
const dur = (f) => parseFloat(sh('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', f]));

// What each voice line shows. `hero` is what plays on the main phone: a list of [clip, from, length, rate], where
// only the clip is needed. `pose` is where that phone stands (see POSE in stage.html), `side` where the title goes.
// The times in the opening are when the voice says each word.
const SCENES = {
  '01-vision': {
    kind: 'vision', side: 'L', cue: { fan: 6.2, back: 14.4 },
    hero: [['p1', 3.0]], first: 'VietQR', after: [['03', 0.6]],
    fan: [
      { key: 'th', at: 7.8, label: 'PromptPay', segs: [['p2th', 1.0]] },
      { key: 'id', at: 8.8, label: 'QRIS', segs: [['p2id', 1.0]] },
      { key: 'ph', at: 10.0, label: 'QR Ph', segs: [['p2ph', 1.0]] },
    ],
  },
  // The walk up to the code runs fast, so the pay screen is up when the voice gets to it.
  'p1-pay': { side: 'L', pose: 'L2', hero: [['p1', 0.8, 6.8, 2.4], ['p1', 7.6]] },
  'p2-sea': {
    kind: 'trio', side: 'T', pose: 'T1', hero: [['p2th', 0.5]],
    more: [{ key: 'id', at: 2.3, segs: [['p2id', 0.5]] }, { key: 'ph', at: 4.0, segs: [['p2ph', 0.5]] }],
  },
  'p3-signin': { side: 'R', pose: 'R1', hero: [['p3']] },
  'p4-check': { side: 'R', pose: 'R2', hero: [['p4']] },
  '03-dial': { side: 'L', pose: 'L1', hero: [['03']] },
  '04-scan': { side: 'L', pose: 'L2', hero: [['04']] },
  '05-token': { side: 'R', pose: 'R1', hero: [['05']] },
  // The notification's Buy button starts the app cold, which is a second of black screen. The cut steps over it.
  '06-alert': { side: 'R', pose: 'R2', hero: [['06a', 0, 4.4], ['06b', 0.4, 3.9, 1.25], ['06b', 5.6]] },
  '07-pour': { side: 'L', pose: 'L1', hero: [['07']] },
  '08-sign': { side: 'L', pose: 'L2', hero: [['08']] },
  // One take runs under two voice lines: this one picks the clip up where the line before left it.
  '09-confirm': { side: 'L', pose: 'L1', from: '08-sign' },
  '10-widget': { side: 'R', pose: 'R1', hero: [['10']] },
  '11-ask': { side: 'R', pose: 'R2', hero: [['11']] },
  '12-close': { side: 'L', pose: 'L1', hero: [['12']], pills: ['Coingecko data', 'Gaian payments', 'Jupiter routes', 'Seeker Connect'] },
};

// Stills for the README, on the same stage: phones holding one frame of a clip each ([clip, seconds]), with a word under
// each or a title beside them. `h` is the height of the picture.
const P = (x, y, ry, s) => ({ x, y, ry, rx: 3, rz: 0, s });
const POSTERS = {
  hero: {
    h: 1000, side: 'R', title: ['Scan to pay.', 'Then trade.'],
    phones: [{ pose: P(1236, 500, -15, 0.92), frame: ['p1', 13] }, { pose: P(1640, 524, -19, 0.76), frame: ['03', 1] }],
  },
  trade: {
    h: 980,
    phones: [
      { pose: P(342, 462, 11, 0.74), frame: ['03', 1], label: 'Four bands' },
      { pose: P(754, 462, 4, 0.74), frame: ['04', 12.5], label: 'Safety' },
      { pose: P(1166, 462, -4, 0.74), frame: ['05', 4], label: 'Live charts' },
      { pose: P(1578, 462, -11, 0.74), frame: ['07', 9], label: 'One buy screen' },
    ],
  },
};

const spec = JSON.parse(fs.readFileSync(path.join(HERE, 'narration.json'), 'utf8'));
const args = process.argv.slice(2);
const shots = args[0] === '--shot' ? args[1].split(',').map((s) => s.split(':')) : null;
const redo = args[0] === '--redo' ? args[1].split(',') : null;
const posters = args[0] === '--poster';
const ONLY = shots || redo || posters ? null : args[0];

// ---- the cut
let start = 0;
const all = spec.lines.map((l) => {
  const sc = SCENES[l.id];
  if (!sc) throw new Error(`no scene for the line ${l.id}`);
  const wav = path.join(HERE, spec.dir, l.id + '.wav');
  const s = { ...sc, id: l.id, title: l.title.split('|'), wav, d: Math.round((dur(wav) + GAP) * FPS) / FPS, start };
  start += s.d;
  return s;
});
for (const s of all) {
  if (!s.from) continue;
  const before = all.find((x) => x.id === s.from);
  s.hero = [[before.hero[0][0], (before.hero[0][1] ?? 0) + before.d]];
  s.joined = true;
}
const scenes = posters
  ? Object.entries(POSTERS).map(([id, p]) => ({ ...p, id, kind: 'poster', title: p.title ?? [''], side: p.side ?? 'L', start: 0, d: 1 }))
  : all.filter((s) => !ONLY || s.id.includes(ONLY));
if (ONLY) { let at = 0; for (const s of scenes) { s.start = at; at += s.d; } }
const total = scenes.reduce((a, s) => a + s.d, 0);

// ---- every frame of every clip in use, as pictures the page can show
const clips = {};
const segsOf = (s) => [...(s.hero ?? []), ...(s.after ?? []), ...(s.fan ?? []).flatMap((f) => f.segs), ...(s.more ?? []).flatMap((m) => m.segs), ...(s.phones ?? []).map((p) => p.frame)];
for (const name of new Set(scenes.flatMap((s) => segsOf(s).map((g) => g[0])))) {
  const src = path.join(HERE, 'raw', name + '.mp4'), dir = path.join(FRAMES, name), stamp = path.join(dir, 'made');
  if (!fs.existsSync(stamp) || fs.statSync(stamp).mtimeMs < fs.statSync(src).mtimeMs) {
    fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true });
    ff(['-i', src, '-vf', `fps=${FPS},scale=600:-2:flags=lanczos`, '-q:v', '2', path.join(dir, '%05d.jpg')]);
    fs.writeFileSync(stamp, '');
  }
  clips[name] = fs.readdirSync(dir).filter((f) => f.endsWith('.jpg')).length;
}
const film = { fps: FPS, total, frames: 'file://' + FRAMES, clips, scenes: scenes.map(({ wav, ...s }) => s) };

// ---- the stage
async function open() {
  const browser = await chromium.launch({ channel: 'chrome', headless: true, args: ['--use-angle=metal', '--enable-gpu', '--ignore-gpu-blocklist', '--force-color-profile=srgb', '--hide-scrollbars', '--allow-file-access-from-files'] });
  const page = await browser.newPage({ viewport: { width: 1920, height: 1080 }, deviceScaleFactor: 1 });
  page.on('console', (m) => { if (m.type() === 'error') console.log('  page:', m.text()); });
  page.on('pageerror', (e) => console.log('  page:', e.message));
  await page.goto('file://' + path.join(HERE, 'stage.html'));
  await page.evaluate((f) => window.stage.load(f), film);
  return { browser, page };
}

if (posters) {
  const { browser, page } = await open();
  for (const [i, s] of scenes.entries()) {
    await page.evaluate(([a, b]) => window.stage.frame(a, b), [i, 0]);
    const png = path.join(HERE, '..', 'docs', s.id + '.png');
    await page.screenshot({ path: png, clip: { x: 0, y: 0, width: 1920, height: s.h } });
    console.log(png);
  }
  await browser.close();
  process.exit(0);
}

if (shots) {
  const { browser, page } = await open();
  fs.mkdirSync(path.join(OUT, 'shots'), { recursive: true });
  for (const [id, at] of shots) {
    const i = scenes.findIndex((s) => s.id === id);
    await page.evaluate(([a, b]) => window.stage.frame(a, b), [i, Math.round(Number(at) * FPS)]);
    const png = path.join(OUT, 'shots', `${id}-${at}.png`);
    await page.screenshot({ path: png });
    console.log(png);
  }
  await browser.close();
  process.exit(0);
}

async function film1(page, i) {
  const s = scenes[i], silent = path.join(TMP, `v${i}.mp4`), out = path.join(TMP, `s${i}.mp4`), n = Math.round(s.d * FPS);
  const enc = spawn('ffmpeg', ['-y', '-v', 'error', '-f', 'image2pipe', '-framerate', String(FPS), '-c:v', 'png', '-i', '-',
    '-vf', 'scale=in_range=pc:out_range=tv:out_color_matrix=bt709,format=yuv420p', '-c:v', 'libx264', '-preset', 'medium', '-crf', '15',
    '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-color_range', 'tv', silent], { stdio: ['pipe', 'inherit', 'inherit'] });
  const closed = new Promise((r) => enc.on('close', r));
  for (let f = 0; f < n; f++) {
    await page.evaluate(([a, b]) => window.stage.frame(a, b), [i, f]);
    const png = await page.screenshot({ type: 'png' });
    if (!enc.stdin.write(png)) await new Promise((r) => enc.stdin.once('drain', r));
  }
  enc.stdin.end(); await closed;
  ff(['-i', silent, '-i', s.wav, '-filter_complex', `[1:a]aresample=48000,apad[a]`, '-map', '0:v', '-map', '[a]', '-t', s.d.toFixed(3), '-c:v', 'copy', '-c:a', 'aac', '-b:a', '192k', out]);
  console.log(`  ${s.id}  ${s.d.toFixed(1)}s`);
  return out;
}

const began = Date.now(), parts = scenes.map((_, i) => path.join(TMP, `s${i}.mp4`));
const queue = scenes.map((_, i) => i).filter((i) => !redo || redo.includes(scenes[i].id));
for (const [i, p] of parts.entries()) if (!queue.includes(i) && !fs.existsSync(p)) throw new Error(`${scenes[i].id} has not been drawn yet: run without --redo`);
await Promise.all(Array.from({ length: Math.min(WORKERS, queue.length) }, async () => {
  const { browser, page } = await open();
  for (let i; (i = queue.shift()) !== undefined; ) parts[i] = await film1(page, i);
  await browser.close();
}));

const list = path.join(TMP, 'list.txt');
fs.writeFileSync(list, parts.map((p) => `file '${p}'`).join('\n'));
const final = path.join(OUT, ONLY ? `wick-${ONLY}.mp4` : 'wick-demo.mp4');
ff(['-f', 'concat', '-safe', '0', '-i', list, '-af', 'loudnorm=I=-16:TP=-1.5:LRA=11', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '192k', '-ar', '48000', '-movflags', '+faststart', final]);
console.log(`${final}  ${dur(final).toFixed(1)}s  (${Math.round((Date.now() - began) / 1000)}s to make)`);
