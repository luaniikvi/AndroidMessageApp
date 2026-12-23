import { execFileSync } from 'node:child_process'
import { cpSync, readFileSync, writeFileSync, mkdirSync, readdirSync, rmSync } from 'node:fs'
import { resolve } from 'node:path'
const apk = readdirSync('dist').find(name=>name.endsWith('.apk'))
const caddy = readFileSync('../infra/Caddyfile.luan','utf8')
const fragment = caddy.match(/# BEGIN Messy download[\s\S]+?# END Messy download/)[0]
const stage = '../build/messy-vps'
rmSync(stage,{recursive:true,force:true})
mkdirSync(stage,{recursive:true})
cpSync('dist',stage+'/public',{recursive:true})
writeFileSync(stage+'/messy.caddy',fragment+'\n')
cpSync('deploy.txt',stage+'/HUONG-DAN.txt')
const zip = resolve('../build/'+apk.replace('.apk','-website.zip'))
execFileSync('tar.exe',['-a','-cf',zip,'-C',stage,'public','messy.caddy','HUONG-DAN.txt'])
console.log(zip)
