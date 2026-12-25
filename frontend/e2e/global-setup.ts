import fs from 'node:fs';
import path from 'node:path';
import { barcodeVideo } from './playwright.config';

// A fake camera picture for Chromium: the EAN-13 3017620422003 as a short Y4M video (written here, so no
// binary file in git and no ffmpeg needed).
export default function globalSetup() {
  const code = '3017620422003';
  const L = ['0001101', '0011001', '0010011', '0111101', '0100011', '0110001', '0101111', '0111011', '0110111', '0001011'];
  const G = ['0100111', '0110011', '0011011', '0100001', '0011101', '0111001', '0000101', '0010001', '0001001', '0010111'];
  const R = ['1110010', '1100110', '1101100', '1000010', '1011100', '1001110', '1010000', '1000100', '1001000', '1110100'];
  const P = ['LLLLLL', 'LLGLGG', 'LLGGLG', 'LLGGGL', 'LGLLGG', 'LGGLLG', 'LGGGLL', 'LGLGLG', 'LGLGGL', 'LGGLGL'];
  const d = [...code].map(Number);
  const bits = '101' + [1, 2, 3, 4, 5, 6].map(i => (P[d[0]][i - 1] === 'L' ? L : G)[d[i]]).join('') + '01010' +
    [7, 8, 9, 10, 11, 12].map(i => R[d[i]]).join('') + '101';

  const w = 640, h = 480, module = 4, left = (w - bits.length * module) / 2;
  const y = Buffer.alloc(w * h, 235);
  for (let row = 120; row < 360; row++)
    for (let i = 0; i < bits.length; i++)
      if (bits[i] === '1') y.fill(16, row * w + left + i * module, row * w + left + (i + 1) * module);
  const chroma = Buffer.alloc((w / 2) * (h / 2) * 2, 128);
  const frame = Buffer.concat([Buffer.from('FRAME\n'), y, chroma]);

  fs.mkdirSync(path.dirname(barcodeVideo), { recursive: true });
  fs.writeFileSync(barcodeVideo, Buffer.concat([Buffer.from(`YUV4MPEG2 W${w} H${h} F10:1 Ip A1:1 C420jpeg\n`), ...Array(10).fill(frame)]));
}
