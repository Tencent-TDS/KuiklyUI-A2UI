import { resolve } from 'node:path';
import { dependencies, fixtureDirectory, referenceMetadata, referenceModules } from './reference.config.mjs';

export default {
  root: fixtureDirectory,
  cacheDir: resolve(fixtureDirectory, '../../build/geometry/vite-cache'),
  server: {
    host: '127.0.0.1',
    port: 4189,
    strictPort: true,
    fs: { allow: [fixtureDirectory, referenceModules] },
  },
  resolve: {
    alias: [
      { find: /^@a2ui\/react$/, replacement: resolve(dependencies.renderer.directory, 'index.js') },
      { find: /^@a2ui\/web_core$/, replacement: resolve(dependencies.core.directory, 'src/index.js') },
      { find: /^@a2ui\/web_core\/catalogs\/basic\/v1$/, replacement: resolve(dependencies.core.directory, 'src/catalogs/basic/v1/index.js') },
      { find: /^react$/, replacement: resolve(dependencies.react.directory, 'index.js') },
      { find: /^react-dom\/client$/, replacement: resolve(dependencies.reactDom.directory, 'client.js') },
    ],
  },
  plugins: [{
    name: 'reference-metadata',
    resolveId(id) { if (id === 'virtual:reference-metadata') return '\0reference-metadata'; },
    load(id) { if (id === '\0reference-metadata') return `export default ${JSON.stringify(referenceMetadata)};`; },
  }],
};
