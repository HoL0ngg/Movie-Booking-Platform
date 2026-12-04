import { expect, test } from '@playwright/test'
import { mockAdminAuth, signInAdmin } from './admin-auth-fixture'
import { mockCinemaAdmin } from './admin-cinema-fixture'

test('admin saves a cinema through the API and can navigate on mobile', async ({ page }) => {
  await mockAdminAuth(page)
  await mockCinemaAdmin(page)
  await page.goto('/admin/cinemas')
  await signInAdmin(page)
  await expect(page.getByRole('heading', { name: 'Rạp chiếu phim', exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Thêm rạp' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Tên rạp').fill('Cinémat Test Central')
  await dialog.getByLabel('Thành phố').fill('Đà Nẵng')
  await dialog.getByLabel('Địa chỉ').fill('100 Đường Demo')
  await dialog.getByRole('button', { name: 'Lưu thay đổi' }).click()
  await expect(dialog).not.toBeVisible()
  await page.reload()
  await signInAdmin(page)
  await page.getByRole('searchbox', { name: 'Tìm kiếm danh sách' }).fill('Test Central')
  await expect(page.getByRole('heading', { name: 'Cinémat Test Central' })).toBeVisible()
  await expect(page.getByText('Phòng 01', { exact: true })).toHaveCount(0)
  await page.setViewportSize({ width: 390, height: 844 })
  await page.getByRole('button', { name: 'Mở menu quản trị' }).click()
  await page.getByRole('navigation', { name: 'Điều hướng quản trị' }).getByRole('link', { name: 'Phim', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Quản lý phim', exact: true })).toBeVisible()
})
