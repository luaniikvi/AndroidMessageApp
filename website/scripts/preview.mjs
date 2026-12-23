import {createServer} from 'node:http'
import {createReadStream,readFileSync,statSync} from 'node:fs'
import {extname} from 'node:path'
import {isIPv4} from 'node:net'

const port = Number(process.env.PORT || 4173)
const lan = process.argv[2]
if (lan && !isIPv4(lan)) throw Error('Pass a LAN IPv4 address for QR preview')
const types = {'.css':'text/css','.js':'text/javascript','.svg':'image/svg+xml','.jpg':'image/jpeg',
  '.woff2':'font/woff2','.woff':'font/woff','.apk':'application/vnd.android.package-archive',
  '.sha256':'text/plain','.txt':'text/plain'}
const index = () => readFileSync('dist/index.html','utf8').replace('</head>',lan ?
  '<meta name="preview-lan" content="'+lan+'"></head>' : '</head>')
function serve(req,res) {
  const path = req.url.split('?')[0]
  if (path === '/' || path === '/messy') return res.writeHead(302,{Location:'/messy/'}).end()
  if (path === '/messy/' || path === '/messy/index.html') {
    return res.writeHead(200,{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store'}).end(index())
  }
  if (!/^\/messy\/(?:art\/|fonts\/)?[\w.-]+$/.test(path) || !types[extname(path)]) {
    return res.writeHead(404).end()
  }
  const file = 'dist/'+path.slice(7)
  const stat = statSync(file,{throwIfNoEntry:false})
  if (!stat?.isFile()) return res.writeHead(404).end()
  res.setHeader('Content-Type',types[extname(file)])
  res.setHeader('Content-Length',stat.size)
  if (file.endsWith('.apk')) res.setHeader('Content-Disposition','attachment')
  if (req.method === 'HEAD') return res.end()
  const stream = createReadStream(file)
  res.on('close',()=>stream.destroy())
  stream.on('error',()=>res.destroy())
  stream.pipe(res)
}
for (const host of ['127.0.0.1',...(lan ? [lan] : [])]) {
  createServer(serve).listen(port,host,()=>console.log('http://'+host+':'+port+'/messy/'))
}
