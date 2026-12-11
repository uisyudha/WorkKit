import fs from 'node:fs';

const pkg = JSON.parse(fs.readFileSync('package.json', 'utf8'));
const pkgVersion = pkg.version || '1.0.0';
const ref = process.env.GITHUB_REF || '';
const refName = process.env.GITHUB_REF_NAME || '';
const baseVersion = ref.startsWith('refs/tags/v') ? refName.slice(1) : pkgVersion;

const [maj = 1, min = 0, pat = 0] = baseVersion
  .split('-')[0]
  .split('.')
  .map((n) => parseInt(n, 10) || 0);

const runNum = parseInt(process.env.GITHUB_RUN_NUMBER || '1', 10) || 1;
const versionCode = maj * 10000000 + min * 100000 + pat * 1000 + runNum;
const versionName = `${baseVersion}+${runNum}`;

if (process.env.GITHUB_ENV) {
  fs.appendFileSync(
    process.env.GITHUB_ENV,
    [
      `APP_VERSION_CODE=${versionCode}`,
      `APP_VERSION_NAME=${versionName}`,
      `VITE_APP_VERSION=${versionName}`,
      `VITE_APP_BUILD=${versionCode}`,
    ].join('\n') + '\n'
  );
}

console.log(`Computed Android version: versionName=${versionName}, versionCode=${versionCode}`);
