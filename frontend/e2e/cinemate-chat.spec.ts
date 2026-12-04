import { expect, test } from '@playwright/test'
import { stubMovieApi } from './movie-api-fixture'
import { movies } from '../src/shared/mocks/data'

for (const viewport of [{ width: 1280, height: 800 }, { width: 375, height: 667 }]) {
  test('Cinemate scrolls and keeps the composer visible at ' + viewport.width + 'px', async ({ page }) => {
    await page.setViewportSize(viewport)
    await stubMovieApi(page)
    const reply = 'Một gợi ý phim rất dài. '.repeat(150) + 'x'.repeat(400)
    await page.route('**/api/v1/ai/chat', route => route.fulfill({ json: { message: reply } }))
    await page.goto('/')
    await page.getByRole('button', { name: 'Mở Cinemate' }).click()
    const input = page.getByRole('textbox', { name: 'Nhập tin nhắn cho Cinemate' })
    await input.fill('Gợi ý phim giúp tôi')
    await page.getByRole('button', { name: 'Gửi tin nhắn' }).click()
    await expect(page.locator('.cinemate-message.is-assistant')).toHaveText(reply)
    await expect(input).toBeEnabled()
    await expect(input).toBeInViewport({ ratio: 1 })
    await expect(page.getByRole('button', { name: 'Gửi tin nhắn' })).toBeInViewport({ ratio: 1 })
    const list = page.locator('.cinemate-message-list')
    expect(await list.evaluate(el => el.scrollHeight > el.clientHeight)).toBe(true)
    expect(await list.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true)
    await list.hover()
    await page.mouse.wheel(0, 500)
    await expect.poll(() => list.evaluate(el => el.scrollTop)).toBeGreaterThan(0)
    await expect(input).toBeInViewport({ ratio: 1 })
    await input.fill('Tôi vẫn nhập được tin nhắn')
    const offset = await page.locator('.cinemate-avatar').evaluate(el => {
      const avatar = el.getBoundingClientRect()
      const icon = el.querySelector('svg')!.getBoundingClientRect()
      return { x: Math.abs(icon.x + icon.width / 2 - avatar.x - avatar.width / 2), y: Math.abs(icon.y + icon.height / 2 - avatar.y - avatar.height / 2) }
    })
    expect(offset.x).toBeLessThan(1)
    expect(offset.y).toBeLessThan(1)
  })
}

test('Cinemate renders navigable cards and sends only text as conversation history', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 667 })
  await stubMovieApi(page)
  const { id: movieId, title } = movies[0]
  const posterUrl = 'https://catalog.example.test/film.jpg'
  const showtimeId = '65dd37cf-014a-473f-88b2-5ed79056c8b5'
  const cinema = { id: 'cinema-1', name: 'Rạp Mẫu', address: 'Địa chỉ mẫu', city: 'Hồ Chí Minh', timezone: 'Asia/Ho_Chi_Minh' }
  const price = { amountMinor: 100000, currency: 'VND' }
  const showtime = { id: showtimeId, cinemaName: cinema.name, startsAt: '2026-12-05T12:30:00Z', timeZone: cinema.timezone }
  const card = { movieId, title, posterUrl, durationMinutes: 100 }
  await page.addInitScript(() => localStorage.setItem('cine.tokens', JSON.stringify({ accessToken: 'test-token', refreshToken: 'test-refresh' })))
  await page.route('**/api/v1/me', route => route.fulfill({ json: { id: 'ad42774b-a197-4f18-a6a1-7f23828774ff', email: 'viewer@example.test' } }))
  await page.route('**/api/v1/cinemas', route => route.fulfill({ json: [cinema] }))
  await page.route('**/api/v1/showtimes?*', route => route.fulfill({ json: [] }))
  await page.route(`**/api/v1/showtimes/${showtimeId}`, route => route.fulfill({ json: {
    id: showtimeId, movieId, cinemaId: cinema.id, auditoriumId: 'room-1', startsAt: showtime.startsAt,
    endsAt: '2026-12-05T14:10:00Z', salesCloseAt: showtime.startsAt, status: 'PUBLISHED', price,
  } }))
  await page.route(`**/api/v1/showtimes/${showtimeId}/seats`, route => route.fulfill({ json: [
    { showtimeId, seatId: 'seat-a1', seatLabel: 'A1', seatType: 'STANDARD', status: 'AVAILABLE', price },
  ] }))
  await page.route(posterUrl, route => route.abort())
  await page.route('**/api/v1/ai/chat', async route => {
    const request = route.request().postDataJSON()
    if (request.message === 'Còn ngày mai?') {
      expect(request.history).toEqual([
        { role: 'USER', content: 'Tìm phim giúp tôi' },
        { role: 'ASSISTANT', content: 'Mình tìm thấy phim này.' },
      ])
      await route.fulfill({ json: { message: 'Ngày mai có một suất.', cards: [{ ...card, showtime }] } })
      return
    }
    await route.fulfill({ json: { message: 'Mình tìm thấy phim này.', cards: [card] } })
  })
  await page.goto('/')
  await page.getByRole('button', { name: 'Mở Cinemate' }).click()
  const input = page.getByRole('textbox', { name: 'Nhập tin nhắn cho Cinemate' })
  await input.fill('Tìm phim giúp tôi')
  await input.press('Enter')
  const movieLink = page.getByRole('link', { name: new RegExp(`${title}.*Xem chi tiết`) })
  await expect(movieLink).toHaveAttribute('href', `/movies/${movieId}`)
  await expect(movieLink.locator('img')).toHaveAttribute('src', '/movie-placeholder.svg')
  await movieLink.focus()
  await page.keyboard.press('Enter')
  await expect(page).toHaveURL(new RegExp(`/movies/${movieId}$`))
  await expect(page.getByRole('heading', { name: title })).toBeVisible()

  await page.getByRole('button', { name: 'Mở Cinemate' }).click()
  await input.fill('Còn ngày mai?')
  await input.press('Enter')
  const seatLink = page.getByRole('link', { name: /Rạp Mẫu.*Chọn ghế/ })
  await expect(seatLink.locator('time')).toContainText('19:30')
  await expect(seatLink).toHaveAttribute('href', `/showtimes/${showtimeId}/seats`)
  await expect(input).toBeInViewport({ ratio: 1 })
  await seatLink.click()
  await expect(page).toHaveURL(new RegExp(`/showtimes/${showtimeId}/seats$`))
  await expect(page.getByRole('group', { name: 'Sơ đồ ghế' })).toBeVisible()
})
