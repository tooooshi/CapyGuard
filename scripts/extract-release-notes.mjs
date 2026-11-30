import fs from 'node:fs';
import path from 'node:path';

const version = process.argv[2];
const outputPath = process.argv[3];

if (!version) {
  console.error('Usage: node scripts/extract-release-notes.mjs <version> [outputPath]');
  process.exit(1);
}

const changelogPath = path.join(process.cwd(), 'CHANGELOG.md');
const changelog = fs.readFileSync(changelogPath, 'utf8');
const lines = changelog.split(/\r?\n/);

const headerPrefix = `## [${version}]`;
const startIdx = lines.findIndex((line) => line.startsWith(headerPrefix));

let body = '';
if (startIdx !== -1) {
  const sectionLines = [];
  for (let i = startIdx + 1; i < lines.length; i++) {
    if (lines[i].startsWith('## [')) break;
    sectionLines.push(lines[i]);
  }
  body = sectionLines.join('\n').trim();
}

const notes =
  body ||
  `Automated signed release APK build for **CapyGuard v${version}** (Obtainium compatible).`;

if (outputPath) {
  fs.writeFileSync(outputPath, `${notes}\n`, 'utf8');
} else {
  process.stdout.write(`${notes}\n`);
}
