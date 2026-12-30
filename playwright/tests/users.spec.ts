import { test, expect } from '@playwright/test';
import { login, logout } from './utils/auth';

const letters = 'abcdefghijklmnopqrstuvwxyz';
const randomString = Array.from({ length: 10 }, () =>
  letters[Math.floor(Math.random() * letters.length)]
).join('');
const nextYear = new Date().getFullYear() + 1;

test('admin-user-create', async ({ page }) => {
  await login(page, 'ADMIN');

  await page.getByText('Administration').click();
  await page.getByText('Manage users').click();
  await page.getByRole('button', { name: '+ New' }).click();
  await page.locator('#firstName').click();
  await page.locator('#firstName').fill(randomString);
  await page.locator('#firstName').press('Tab');
  await page.locator('#lastName').fill(randomString);
  await page.locator('#lastName').press('Tab');
  await page.locator('#email').fill(randomString + '@' + randomString + '.com');
  await page.locator('input[type="date"]').fill(`${nextYear}-12-31`);
  await page.locator('#role').selectOption('1: Object');
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.locator('form')).toContainText('Username', { timeout: 15000 });
  await expect(page.locator('form')).toContainText(randomString + '@' + randomString + '.com', { timeout: 25000 });
  await page.getByText('User list').click();
  await expect(page.locator('tbody')).toContainText(randomString + '@' + randomString + '.com', { timeout: 25000 });

  await logout(page);
});


test('admin-center-public-study-create-request-access', async ({ page }) => {
  await login(page, 'ADMIN');

  // center create
  await page.getByText('Medical configuration').click();
  await page.getByText('Acquisition centers').click();
  await page.getByRole('button', { name: '+ New' }).click();
  await page.locator('#name').click();
  await page.locator('#name').fill('center-' + randomString);
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByRole('heading')).toContainText('Details on acquisition center', { timeout: 10000});
  await expect(page.locator('ol')).toContainText('center-' + randomString);

  await page.getByText('Medical data').click();
  await page.getByText('Studies', { exact: true }).click();
  await page.getByRole('button', { name: '+ New' }).click();
  await page.getByRole('textbox').first().click();
  await page.getByRole('textbox').first().fill('public-study-' + randomString);await page.getByRole('listitem').filter({ hasText: 'Start date' }).getByRole('textbox').fill(`${nextYear}-10-01`);
  await page.getByRole('listitem').filter({ hasText: 'End date' }).getByRole('textbox').fill(`${nextYear}-10-31`);
  // select pseudo profile
  const profileItem = page.getByRole('listitem').filter({ hasText: 'Pseudonymization profile' });
  await profileItem.getByPlaceholder('Select an option...').click();
  const option = page.locator('.list > div').filter({ hasText: 'Profile Neurinfo' });
  await expect(option).toBeVisible();
  await option.click();
  await page.getByRole('listitem').filter({ hasText: 'Display as public' }).locator('checkbox').click();
  // disable study cards
  await page.getByRole('radio').nth(1).check();
  // add center to study
  await page.getByRole('listitem', { name: 'At least one center is' }).click();
  await page.getByRole('textbox', { name: 'Select a center' }).click();
  await page.getByText('center-' + randomString).first().click();
  await page.locator('.commands > span:nth-child(3) > .fas').click();
  await expect(page.locator('form')).toContainText('center-' + randomString);
  // save study
  await page.getByRole('button', { name: 'Save' }).click();
  await page.getByRole('button', { name: 'No' }).click();
  await expect(page.locator('study-node')).toContainText('public-study-' + randomString, { timeout: 15000 });
  await expect(page.getByRole('heading').first()).toContainText('Details on study', { timeout: 15000 });

  await logout(page);
  
  await page.getByText('Request an access').last().click();
  await page.getByRole('button', { name: 'No, request an account' }).click();
  await page.locator('#firstName').click();
  await page.locator('#firstName').fill(randomString);
  await page.locator('#firstName').press('Tab');
  await page.locator('#lastName').fill(randomString);
  await page.locator('#lastName').press('Tab');
  await page.locator('#email').fill(randomString + '@' + randomString + '.com');
  await page.locator('input[type="date"]').fill(`${nextYear}-12-31`);
  await page.locator('account-request-info input[type="text"]').click();
  await page.locator('account-request-info input[type="text"]').click();
  await page.locator('account-request-info input[type="text"]').fill('Inria');
  await page.getByRole('button', { name: 'Request Account' }).click();
  await page.getByRole('button', { name: 'OK' }).click();

});
