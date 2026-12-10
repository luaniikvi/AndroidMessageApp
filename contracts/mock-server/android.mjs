import {spawnSync} from 'node:child_process';
import {existsSync} from 'node:fs';
import path from 'node:path';
const sdk=process.env.ANDROID_HOME??process.env.ANDROID_SDK_ROOT??path.join(process.env.LOCALAPPDATA??'', 'Android','Sdk');
const candidate=path.join(sdk,'platform-tools',process.platform==='win32'?'adb.exe':'adb');
const adb=existsSync(candidate)?candidate:'adb';
const list=spawnSync(adb,['devices'],{encoding:'utf8',windowsHide:true});
if(list.error||list.status!==0)throw Error('Không tìm được adb. Đặt ANDROID_HOME trỏ tới Android SDK.');
const ids=list.stdout.split(/\r?\n/).filter(s=>/\sdevice$/.test(s.trim())).map(s=>s.split(/\s+/)[0]);
if(!ids.length)throw Error('Mở emulator hoặc cắm điện thoại có USB debugging rồi chạy lại lệnh.');
const port=Number(process.env.PORT??3102);
if(!Number.isInteger(port)||port<1||port>65535)throw Error('PORT không hợp lệ');
for(const id of ids){const r=spawnSync(adb,['-s',id,'reverse','tcp:'+port,'tcp:'+port],{encoding:'utf8',windowsHide:true});if(r.status!==0)throw Error(r.stderr);console.log('Đã nối '+id+' với http://127.0.0.1:'+port)}
await import('./demo.mjs');
