import { readFileSync, accessSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
const root = new URL('../', import.meta.url);
for (const name of ['dist/index.js', 'dist/rpc.js', 'dist/index.d.ts', 'dist/styles.css', 'LICENSE', 'THIRD_PARTY_LICENSES']) accessSync(fileURLToPath(new URL(name, root)));
const manifest = JSON.parse(readFileSync(new URL('dist/manifest.json', root), 'utf8'));
const pkg = JSON.parse(readFileSync(new URL('package.json', root), 'utf8'));
if (manifest.name !== pkg.name || manifest.version !== pkg.version) throw new Error('Rebuild SDK after changing package name/version');
if (manifest.mavenChannel !== 'open' || manifest.renderer?.mode !== 'maven') throw new Error('Rebuild SDK using open Maven dependencies; source renderer artifacts cannot be packed');
const kuiklyVersion = manifest.coreCoordinate?.split(':')[2];
if (!/^\d+\.\d+\.\d+-2\.1\.21$/.test(kuiklyVersion ?? '') || manifest.renderer.coordinate !== `com.tencent.kuikly-open.core-render-web:h5:${kuiklyVersion}` || manifest.coreCoordinate !== `com.tencent.kuikly-open:core-js:${kuiklyVersion}`) throw new Error('Core and renderer must use the same fixed open release');
for (const artifact of ['h5-js', 'base-js']) {
  if (!manifest.renderer.dependencies?.includes(`com.tencent.kuikly-open.core-render-web:${artifact}:${kuiklyVersion}`)) throw new Error(`Missing published renderer dependency ${artifact}`);
}
const bytes = readFileSync(new URL(`dist/${manifest.runtime.path}`, root));
const integrity = `sha384-${createHash('sha384').update(bytes).digest('base64')}`;
if (integrity !== manifest.runtime.integrity || bytes.length !== manifest.runtime.bytes) throw new Error('Runtime integrity does not match manifest');
console.log(`Package verified: ${pkg.name}@${pkg.version}`);
