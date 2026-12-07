import { createApp } from './app.js';
import { loadConfig } from '../foundation/config.js';

try {
  const config = loadConfig();
  const { app, db } = await createApp({ config });
  await db.query('SELECT 1');
  await app.listen({ port: config.port, host: config.host });
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => { void app.close(); });
} catch {
  // Không xuất URL DB hoặc secret từ error/config.
  console.error('Server startup failed. Verify environment, PostgreSQL and migrations.');
  process.exit(1);
}
