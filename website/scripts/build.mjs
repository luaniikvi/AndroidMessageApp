import { build } from 'esbuild'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { copyFileSync, mkdirSync, readFileSync, writeFileSync, rmSync } from 'node:fs'
import { join } from 'node:path'

// Read the installable artifact itself, so the page never guesses its version or size.
const source = '../app/build/outputs/apk/debug/app-debug.apk'
const sdk = process.env.ANDROID_HOME || readFileSync('../local.properties','utf8')
  .match(/^sdk\.dir=(.+)$/m)[1].trim().replace(/\\([:\\])/g,'$1')
const tools = join(sdk,'build-tools','36.0.0')
execFileSync('java',['-jar',join(tools,'lib/apksigner.jar'),'verify',source])
const info = execFileSync(join(tools,process.platform === 'win32' ? 'aapt.exe' : 'aapt'),['dump','badging',source],{encoding:'utf8'})
if (!info.includes("package: name='com.example.androidmessageapp'") || !info.includes('application-debuggable')) {
  throw Error('Expected a Messy debug APK')
}
const version = info.match(/versionName='([0-9.]+)'/)[1]
const minSdk = Number(info.match(/sdkVersion:'(\d+)'/)[1])
if (minSdk !== 30) throw Error('Update Android version label for minSdk '+minSdk)
const apk = 'Messy-'+version+'-debug.apk'
const bytes = readFileSync(source)
const sha = createHash('sha256').update(bytes).digest('hex')
const data = {apk,version,android:'11',size:(bytes.length/1e6).toFixed(1).replace('.',','),edition:'Bản thử nghiệm'}
const html = readFileSync('src/index.html','utf8').replace(/{{(\w+)}}/g,(_,key) => {
  if (!Object.hasOwn(data,key)) throw Error('Missing template value '+key)
  return data[key]
})
rmSync('dist',{force:true,recursive:true})
mkdirSync('dist')
mkdirSync('dist/art')
for (const asset of ['mark.svg','glider.svg','cats.svg','beacon.svg','coast.jpg','coast-mobile.jpg']) {
  copyFileSync('src/art/'+asset,'dist/art/'+asset)
}
copyFileSync('node_modules/@fontsource/lora/LICENSE','dist/lora-license.txt')
copyFileSync('node_modules/@fontsource/be-vietnam-pro/LICENSE','dist/font-license.txt')
writeFileSync('dist/index.html',html)
writeFileSync('dist/'+apk,bytes)
writeFileSync('dist/'+apk+'.sha256',sha+'  '+apk+'\n')
await build({entryPoints:['src/main.js','src/style.css'], outdir:'dist', bundle:true, minify:true,
  target:['chrome90','safari15'], external:['./art/*'], loader:{'.woff2':'file','.woff':'file'}, assetNames:'fonts/[name]-[hash]'})
console.log(apk,bytes.length,'bytes',sha)
