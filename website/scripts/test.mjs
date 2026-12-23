import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { createHash } from 'node:crypto'
import { readFileSync, mkdirSync } from 'node:fs'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import jsQR from 'jsqr'
import sharp from 'sharp'

const address = process.env.MESSY_URL || 'http://messy.test:4197/messy/'
const port = new URL(address).port
let preview, browser
try {
  if (!process.env.MESSY_URL) {
    preview = spawn(process.execPath,['scripts/preview.mjs'],{env:{...process.env,PORT:port}})
    await Promise.race([once(preview.stdout,'data'),once(preview,'exit').then(()=>{throw Error('Preview exited')})])
  }
  browser = await chromium.launch({channel:'chrome',args:['--host-resolver-rules=MAP messy.test 127.0.0.1','--no-proxy-server']})
  const page = await browser.newPage({reducedMotion:'reduce',acceptDownloads:true})
  const errors = []
  page.on('pageerror',e=>errors.push(e.message))
  page.on('response',res=>{if(res.status() >= 400) errors.push(res.url())})
  await page.goto(address)
  await page.evaluate(()=>document.fonts.ready)
  mkdirSync('../build/preview',{recursive:true})
  for (const width of [1440,1280,1024,821,768,390,360,320]) {
    await page.setViewportSize({width,height:width>800?900:844})
    assert(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),'Overflow at '+width)
    if (width===1440 || width===390) {
      await page.screenshot({path:'../build/preview/web-'+width+'.png',fullPage:true})
    }
  }
  await page.click('.menu')
  await page.click('nav a[href="#cai-dat"]')
  assert(page.url().endsWith('#cai-dat'))
  assert(!await page.locator('nav').isVisible())
  await page.setViewportSize({width:1280,height:800})
  for (const story of ['photo','call','chat']) {
    await page.click('[data-story="'+story+'"]')
    assert(await page.locator('[data-preview="'+story+'"]').isVisible())
    assert.equal(await page.locator('[data-preview]:visible').count(),1)
  }
  for (const state of ['true','false']) {
    await page.click('.sound')
    await page.waitForSelector('.sound[aria-pressed="'+state+'"]')
  }
  await page.click('#scan')
  await page.waitForFunction(()=>document.querySelector('canvas').width > 480)
  const qrURL = process.env.QR_URL || address
  for (const [width,height] of [[1440,900],[717,1150],[390,844],[320,568],[844,390],[1280,800]]) {
    await page.setViewportSize({width,height})
    const frame = await page.locator('dialog').evaluate(d=>[d.clientWidth,d.clientHeight,d.scrollWidth,d.scrollHeight])
    assert.deepEqual(frame,[width,height,width,height],'QR dialog overflow at '+width+'x'+height)
    const box = await page.locator('canvas').boundingBox()
    assert(Math.abs(box.width-box.height)<1 && box.x>=0 && box.y>=0 &&
      box.x+box.width<=width+1 && box.y+box.height<=height+1,'QR clipped at '+width)
    const screenshot = await page.screenshot({path:'../build/preview/qr-'+width+'.png'})
    const pixels = await sharp(screenshot).ensureAlpha().raw().toBuffer()
    assert.equal(jsQR(new Uint8ClampedArray(pixels),width,height)?.data,qrURL,'Unreadable QR at '+width)
  }
  await page.click('dialog form button')
  assert(!await page.locator('dialog').isVisible())
  await page.click('#scan')
  await page.keyboard.press('Escape')
  assert(!await page.locator('dialog').isVisible())
  const targets = await page.locator('a[download][href$=".apk"]').evaluateAll(links=>links.map(a=>a.href))
  assert.equal(targets.length,3)
  assert.equal(new Set(targets).size,1)
  const [file] = await Promise.all([page.waitForEvent('download'),page.click('.actions a')])
  const hash = path=>createHash('sha256').update(readFileSync(path)).digest('hex')
  const actual = hash(await file.path())
  assert.equal(actual,hash('../app/build/outputs/apk/debug/app-debug.apk'))
  assert.equal(actual,readFileSync('dist/'+file.suggestedFilename()+'.sha256','utf8').split(' ')[0])
  assert.deepEqual(errors,[])
  console.log('Passed 8 widths, menu, 6 visible QR scans',qrURL,'and download',file.suggestedFilename(),actual)
} finally {
  await browser?.close()
  preview?.kill()
}
