import { test, expect } from '@playwright/test';

async function snapshot(page) {
  const entries = JSON.parse(await page.locator('#events').textContent());
  const entry = entries.filter((item) => ['dataModelChanged', 'voteUpdate'].includes(item.type)).at(-1);
  return entry?.type === 'voteUpdate' ? entry.value.updateDataModel.value : entry?.value.snapshot;
}

test('vote changes the selected destination, updates both chart models and rejects repeats', async ({ page }) => {
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.goto('/?card=team-building-vote');
  const host = page.locator('#card-host');
  await expect(host).toContainText('年度团建目的地投票');
  await expect(host).toContainText('共 128 票 · 刚刚更新');
  await expect(host.locator('canvas').first()).toBeVisible();
  await host.getByText('海南三亚 · 阳光海岛', { exact: true }).click();
  await expect.poll(async () => (await snapshot(page))?.selectedOptions).toEqual(['sanya']);
  await host.getByText('提交投票', { exact: true }).click();
  await expect(host).toContainText('共 129 票 · 刚刚更新');
  await expect(host).toContainText('已提交投票');
  const model = await snapshot(page);
  expect(model.results[0].points.map((point) => point.y)).toEqual([46, 39, 27, 17]);
  expect(model.slices.map((slice) => slice.value)).toEqual([46, 39, 27, 17]);
  await host.getByText('占比分布', { exact: true }).click();
  await expect(host.locator('canvas').last()).toBeVisible();
  await host.getByText('已提交投票', { exact: true }).click();
  await expect(page.locator('#status')).toContainText('请勿重复投票');
  await expect(host).toContainText('共 129 票');
  await page.locator('#restore').click();
  await expect(host).toContainText('共 128 票 · 刚刚更新');
  await expect(host).toContainText('提交投票');
  expect(errors).toEqual([]);
});

test('rules show the local demo scope and preserve the vote count', async ({ page }) => {
  await page.goto('/?card=team-building-vote');
  const dialog = page.waitForEvent('dialog');
  const click = page.locator('#card-host').getByText('投票规则', { exact: true }).click();
  const rules = await dialog;
  expect(rules.message()).toContain('每人限投 1 票');
  expect(rules.message()).toContain('本地 Demo');
  await rules.accept();
  await click;
  await expect(page.locator('#card-host')).toContainText('共 128 票');
});
