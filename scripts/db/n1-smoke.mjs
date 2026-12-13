import { mkdtempSync, readdirSync, readFileSync, rmSync, globSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';
const directory=mkdtempSync(join(tmpdir(),'android-app-server-provider-'));
try {
  const files=globSync('tests/domain/*.integration.test.ts');
  if(!files.length)throw new Error('No N1 integration tests');
  const result=spawnSync(process.execPath,['--import','tsx','--test',...files],{stdio:'inherit',env:{...process.env,PROVIDER_COVERAGE_DIR:directory}});
  if(result.status!==0)process.exitCode=result.status??1;
  else {
    const covered=new Set(readdirSync(directory).map(name=>JSON.parse(readFileSync(join(directory,name),'utf8')).operationId));
    const operations=JSON.parse(readFileSync('../contracts/domain/routes.json','utf8'));
    const missing=operations.filter(op=>!covered.has(op.operationId));
    if(missing.length)throw new Error('Missing successful provider API: '+missing.map(op=>op.operationId).join(', '));
    console.log(`N1 HTTP smoke/provider coverage PASS: ${covered.size}/${operations.length} PostgreSQL-backed operations. N2 adapters are fakes; real N2/media integration NOT RUN.`);
  }
}finally{rmSync(directory,{recursive:true,force:true});}
