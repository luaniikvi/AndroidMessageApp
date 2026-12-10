import { createApp } from '../../src/bootstrap/app.js';
import { loadConfig } from '../../src/foundation/config.js';
import { runtimePorts } from './runtime-ports.js';
const config=loadConfig();
if(process.env.NODE_ENV==='production'||!['/chianv_n1_dev','/chianv_n1_test'].includes(new URL(config.databaseUrl).pathname))throw new Error('N1 demo is restricted to local N1 dev/test DB; production is forbidden');
console.warn('N1 DEMO MODE: PostgreSQL domain thật, fake N2 ports, không messaging/relay/media/email thật. Auth vẫn bật.');
const {app,calls}=await createApp({config,
  delivery:{async send(){console.warn('DEMO reset delivery received (token is never returned/logged); use automated tests for confirm flow.');}},
  messagingFactory:async d=>({ports:runtimePorts(d.access).ports,async register(){},async close(){}})});
await calls.sweep();
let running=false;
const worker=setInterval(()=>{if(running)return;running=true;void calls.sweep().catch(()=>console.error('DEMO call sweep failed')).finally(()=>{running=false;});},1000);worker.unref();
app.addHook('onClose',async()=>{clearInterval(worker);});
await app.listen({host:config.host,port:config.port});
for(const signal of ['SIGINT','SIGTERM'])process.once(signal,()=>{void app.close();});
