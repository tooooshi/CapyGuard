import fs from 'node:fs';
import path from 'node:path';
import { build } from 'esbuild';

const root = process.cwd();
const extDir = path.join(root, 'extension');
const srcDir = path.join(extDir, 'src');
const staticDir = path.join(extDir, 'static');
const distDir = path.join(extDir, 'dist');

fs.rmSync(distDir, { recursive: true, force: true });
fs.mkdirSync(distDir, { recursive: true });

const entryPoints = [
  path.join(srcDir, 'background.ts'),
  path.join(srcDir, 'content.ts'),
  path.join(srcDir, 'popup.ts'),
  path.join(srcDir, 'options.ts'),
  path.join(srcDir, 'blocked.ts'),
];

await build({
  entryPoints,
  outdir: distDir,
  bundle: true,
  format: 'iife',
  target: 'es2022',
  platform: 'browser',
  minify: false,
  sourcemap: false,
  logLevel: 'info',
});

fs.copyFileSync(path.join(extDir, 'manifest.json'), path.join(distDir, 'manifest.json'));

for (const entry of fs.readdirSync(staticDir, { withFileTypes: true })) {
  if (entry.isFile()) {
    fs.copyFileSync(path.join(staticDir, entry.name), path.join(distDir, entry.name));
  }
}

console.log(`Built CapyGuard MV3 extension to ${path.relative(root, distDir)}/`);
