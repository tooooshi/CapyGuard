import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const errors = [];

function walk(dir, predicate) {
  if (!fs.existsSync(dir)) return [];
  const results = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...walk(full, predicate));
    } else if (predicate(full)) {
      results.push(full);
    }
  }
  return results;
}

// 1. Flag workaround-justifying comments that teach future agents to copy bad patterns.
const tsFiles = walk(path.join(root, 'extension/src'), (f) => /\.(ts|tsx)$/.test(f));
for (const file of tsFiles) {
  const content = fs.readFileSync(file, 'utf8');
  const lines = content.split('\n');
  lines.forEach((line, idx) => {
    if (/\/\/.*\b(workaround|quick fix|temporary hack|hack for)\b/i.test(line)) {
      const rel = path.relative(root, file);
      errors.push(
        `${rel}:${idx + 1}: Avoid workaround-justifying comments; fix the underlying API or encode the constraint as a check.`,
      );
    }
  });
}

// 2. Disallow TypeScript escape hatches (@ts-ignore, @ts-nocheck, as any) in extension/src/.
for (const file of tsFiles) {
  const content = fs.readFileSync(file, 'utf8');
  const lines = content.split('\n');
  lines.forEach((line, idx) => {
    if (/(@ts-ignore|@ts-nocheck|\bas any\b)/.test(line)) {
      const rel = path.relative(root, file);
      errors.push(
        `${rel}:${idx + 1}: Avoid TypeScript escape hatches (@ts-ignore, @ts-nocheck, as any); fix the underlying type.`,
      );
    }
  });
}

// 4. Enforce Android core module isolation: core-* modules must not depend on :app or Compose UI, and Android code must not use GlobalScope.
const coreModules = fs
  .readdirSync(path.join(root, 'android'), { withFileTypes: true })
  .filter((d) => d.isDirectory() && d.name.startsWith('core-'))
  .map((d) => d.name);

for (const mod of coreModules) {
  const gradleFile = path.join(root, 'android', mod, 'build.gradle.kts');
  if (!fs.existsSync(gradleFile)) continue;
  const content = fs.readFileSync(gradleFile, 'utf8');
  if (content.includes('project(":app")')) {
    errors.push(
      `android/${mod}/build.gradle.kts: Core module must not depend on :app.`,
    );
  }
  if (content.includes('androidx.compose')) {
    errors.push(
      `android/${mod}/build.gradle.kts: Core module must remain UI-free (no Compose dependencies).`,
    );
  }

  const coreKtFiles = walk(path.join(root, 'android', mod, 'src'), (f) =>
    f.endsWith('.kt'),
  );
  for (const ktFile of coreKtFiles) {
    const ktContent = fs.readFileSync(ktFile, 'utf8');
    if (ktContent.includes('androidx.compose')) {
      errors.push(
        `${path.relative(root, ktFile)}: Core module must not import Compose UI.`,
      );
    }
  }
}

const allKtFiles = walk(path.join(root, 'android'), (f) => f.endsWith('.kt'));
for (const ktFile of allKtFiles) {
  const ktContent = fs.readFileSync(ktFile, 'utf8');
  if (/\bGlobalScope\b/.test(ktContent)) {
    errors.push(
      `${path.relative(root, ktFile)}: Avoid GlobalScope; use a structured CoroutineScope.`,
    );
  }
}

if (errors.length > 0) {
  console.error('Architectural guardrail check failed:\n');
  for (const err of errors) {
    console.error(`  - ${err}`);
  }
  process.exit(1);
}

console.log(
  `Guardrails OK: checked ${tsFiles.length} TS/TSX files, ${coreModules.length} Android core modules, and ${allKtFiles.length} Kotlin files.`,
);
