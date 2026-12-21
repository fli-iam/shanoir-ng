import { test, expect } from '@playwright/test';
import { login, logout } from './utils/auth';

const letters = 'abcdefghijklmnopqrstuvwxyz';
const randomString = Array.from({ length: 10 }, () =>
  letters[Math.floor(Math.random() * letters.length)]
).join('');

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
  await page.locator('input[type="date"]').fill('2099-12-31');
  await page.locator('#role').selectOption('1: Object');
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.locator('form')).toContainText('Username', { timeout: 15000 });
  await expect(page.locator('form')).toContainText(randomString + '@' + randomString + '.com', { timeout: 25000 });
  await page.getByText('User list').click();
  await expect(page.locator('tbody')).toContainText(randomString + '@' + randomString + '.com', { timeout: 25000 });

  await logout(page);
});

