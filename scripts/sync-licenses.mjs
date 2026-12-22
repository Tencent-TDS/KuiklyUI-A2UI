import { copyFileSync, mkdirSync, readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const projectRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
export const licenseFiles = ['LICENSE', 'THIRD_PARTY_LICENSES', 'licenses/KuiklyUI-LICENSE'];

export function syncLicenseFilesTo(directory) {
  for (const name of licenseFiles) {
    const target = resolve(directory, name);
    mkdirSync(dirname(target), { recursive: true });
    copyFileSync(resolve(projectRoot, name), target);
  }
}

export function verifyLicenseCopies(directory) {
  for (const name of licenseFiles) {
    if (!readFileSync(resolve(directory, name)).equals(readFileSync(resolve(projectRoot, name)))) {
      throw new Error(`Outdated license file: ${resolve(directory, name)}`);
    }
  }
}

export function verifyHar(file) {
  const entries = execFileSync('tar', ['-tzf', file], { encoding: 'utf8' }).split(/\r?\n/);
  const readEntry = (entry) => execFileSync('tar', ['-xOf', file, entry]);
  const manifestEntry = entries.find((entry) => /^(?:\.\/)?package\/oh-package\.json5$/.test(entry));
  if (!manifestEntry) throw new Error('HAR is missing package/oh-package.json5');
  const manifest = JSON.parse(readEntry(manifestEntry).toString('utf8'));
  const source = readFileSync(resolve(projectRoot, 'a2ui-render-ohos/oh-package.json5'), 'utf8');
  for (const field of ['name', 'version', 'license']) {
    const expected = source.match(new RegExp(`"${field}"\\s*:\\s*"([^"]+)"`))?.[1];
    if (manifest[field] !== expected) throw new Error(`HAR ${field} mismatch: expected ${expected}, got ${manifest[field]}`);
  }
  if (manifest.license !== 'Apache-2.0') throw new Error('HAR must declare Apache-2.0 for its own code');
  const dependency = source.match(/"@kuikly-open\/render"\s*:\s*"([^"]+)"/)?.[1];
  if (!dependency || dependency.startsWith('file:') || manifest.dependencies?.['@kuikly-open/render'] !== dependency || manifest.dependencies?.['@kuikly/render']) {
    throw new Error('Rebuild the open HAR with the published @kuikly-open/render dependency');
  }
  for (const name of licenseFiles) {
    const expected = readFileSync(resolve(projectRoot, name));
    const candidates = entries.filter((entry) => entry.endsWith(`/${name}`));
    if (!candidates.some((entry) => readEntry(entry).equals(expected))) {
      throw new Error(`HAR is missing the current ${name}`);
    }
  }
  console.log(`HAR license files verified: ${file}`);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const args = process.argv.slice(2);
  if (args[0] === '--har' && args.length === 2) {
    verifyHar(resolve(args[1]));
  } else if (args.length === 0 || (args.length === 1 && ['--check', '--ohos', '--check-ohos'].includes(args[0]))) {
    const ohos = resolve(projectRoot, 'a2ui-render-ohos');
    const directories = [ohos, resolve(ohos, 'src/main/resources/rawfile/kuikly-a2ui-licenses')];
    if (!['--ohos', '--check-ohos'].includes(args[0])) directories.push(resolve(projectRoot, 'a2ui-render-web/npm'));
    const check = args[0]?.startsWith('--check');
    for (const directory of directories) {
      if (check) verifyLicenseCopies(directory);
      else syncLicenseFilesTo(directory);
    }
    console.log(check ? 'License copies verified' : 'License files synchronized');
  } else {
    throw new Error('Usage: node scripts/sync-licenses.mjs [--check | --ohos | --check-ohos | --har <file.har>]');
  }
}
