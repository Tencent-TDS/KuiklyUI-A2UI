import './check-package.mjs';
const expected = process.env.A2UI_PUBLISH_REGISTRY;
const actual = process.env.npm_config_registry;
if (!expected || !actual || new URL(expected).protocol !== 'https:' || new URL(expected).href !== new URL(actual).href) {
  throw new Error('Set A2UI_PUBLISH_REGISTRY and explicitly pass npm publish --registry=<matching HTTPS registry>');
}
if (process.env.A2UI_ALLOW_EXPERIMENTAL_PUBLISH !== '1') throw new Error('This SDK is experimental; publishing requires A2UI_ALLOW_EXPERIMENTAL_PUBLISH=1');
