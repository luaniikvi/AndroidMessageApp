import { createApp } from './app.js';
import { loadConfig } from '../foundation/config.js';
import { integratedMessaging } from './integrated.js';

const config=loadConfig();
const {app,db,calls}=await createApp({config,messagingFactory:integratedMessaging()});
try {
 await db.query('SELECT 1');
 await calls.sweep();
 let sweeping=false;
 const worker=setInterval(()=>{if(sweeping)return;sweeping=true;void calls.sweep().catch(()=>app.log.error({code:'CALL_SWEEP_FAILED'},'Call sweep failed')).finally(()=>{sweeping=false;});},1000);
 worker.unref();
 app.addHook('onClose',async()=>{clearInterval(worker);});
 await app.listen({host:config.host,port:config.port});
 for(const signal of ['SIGINT','SIGTERM'])process.once(signal,()=>{void app.close();});
} catch {
 await app.close();
 console.error('Integrated server startup failed; verify configuration, PostgreSQL and migrations.');
 process.exitCode=1;
}
