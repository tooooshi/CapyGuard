import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();

const pkg = JSON.parse(fs.readFileSync(path.join(root, 'package.json'), 'utf8'));
const manifestPath = path.join(root, 'extension/manifest.json');
const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
const gradlePath = path.join(root, 'android/app/build.gradle.kts');
const gradle = fs.readFileSync(gradlePath, 'utf8');
const changelog = fs.readFileSync(path.join(root, 'CHANGELOG.md'), 'utf8');

const errors = [];

const versionNameMatch = gradle.match(/versionName\s*=\s*"([^"]+)"/);
const versionCodeMatch = gradle.match(/versionCode\s*=\s*(\d+)/);

if (!versionNameMatch) {
  errors.push('Could not find versionName in android/app/build.gradle.kts');
}
if (!versionCodeMatch) {
  errors.push('Could not find versionCode in android/app/build.gradle.kts');
}

const pkgVersion = pkg.version;
const manifestVersion = manifest.version;
const gradleVersionName = versionNameMatch?.[1];
const gradleVersionCode = versionCodeMatch?.[1];

if (!manifestVersion) {
  errors.push('Could not find "version" in extension/manifest.json');
} else if (pkgVersion !== manifestVersion) {
  errors.push(
    `Version mismatch: package.json has "${pkgVersion}" but extension/manifest.json has "${manifestVersion}".`,
  );
}

if (gradleVersionName && pkgVersion !== gradleVersionName) {
  errors.push(
    `Version mismatch: package.json has "${pkgVersion}" but android/app/build.gradle.kts has versionName = "${gradleVersionName}".`,
  );
}

if (gradleVersionName && gradleVersionCode) {
  const expectedHeader = `## [${gradleVersionName}]`;
  const latestReleaseLine = changelog
    .split('\n')
    .find((line) => line.startsWith('## ['));

  if (!latestReleaseLine) {
    errors.push('CHANGELOG.md has no release entry starting with "## [".');
  } else {
    if (!latestReleaseLine.startsWith(expectedHeader)) {
      errors.push(
        `Latest CHANGELOG.md entry is "${latestReleaseLine}", expected it to start with "${expectedHeader}".`,
      );
    }
    if (!latestReleaseLine.includes(`versionCode = ${gradleVersionCode}`)) {
      errors.push(
        `Latest CHANGELOG.md entry "${latestReleaseLine}" must include "versionCode = ${gradleVersionCode}".`,
      );
    }
  }
}

if (errors.length > 0) {
  console.error('Version sync check failed:\n');
  for (const err of errors) {
    console.error(`  - ${err}`);
  }
  console.error(
    '\nKeep package.json, extension/manifest.json, android/app/build.gradle.kts, and CHANGELOG.md in sync before releasing.',
  );
  process.exit(1);
}

console.log(
  `Version sync OK: v${pkgVersion} (versionCode = ${gradleVersionCode}, extension manifest = ${manifestVersion})`,
);
