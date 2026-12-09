import { test } from '@playwright/test'
import { FILMS } from './films'
import { PICTURES } from './pictures'
import { take } from './picture'
import { prepare, signIn } from './stage'

/**
 * Every capture, one after another (make captures), or one alone, by its name (make capture). The pictures come first, then the
 * video, then the GIF: in that order none sees what another changed, and each comes out the same with the others as alone.
 */
test.beforeEach(async ({ page }) => {
  await prepare(page)
})

test.describe(() => {
  test.use({ viewport: { width: 1280, height: 1400 }, deviceScaleFactor: 2 })
  for (const [scene, open] of Object.entries(PICTURES)) {
    test(scene, async ({ page }) => {
      await signIn(page)
      await take(page, scene, ...(await open(page)))
    })
  }
})

for (const [scene, { film, window }] of Object.entries(FILMS)) {
  test.describe(() => {
    test.use({ viewport: window, deviceScaleFactor: 1.5 })
    test(scene, async ({ page }) => {
      await film(page)
    })
  })
}
