/**
 * Drives the real reset-delivery adapter against Mailjet and reports how far it
 * got. Credentials come from the environment, so no secret is passed on the CLI.
 *
 * Usage: node ops/reset-delivery-probe.mjs you@example.com
 * Requires MAILJET_API_KEY / MAILJET_SECRET_KEY.
 */
const to = process.argv[2];
if (!to) {
  console.log('usage: node ops/reset-delivery-probe.mjs <recipient@example.com>');
  process.exit(2);
}

const started = Date.now();
try {
  const module = await import('./reset-delivery.mjs');
  const delivery = await module.createResetDelivery();
  await delivery.send({
    email: to,
    token: 'probe-token-do-not-use',
    expiresAt: new Date(Date.now() + 600_000).toISOString(),
  });
  console.log(`RESULT delivered=${Date.now() - started}ms to=${to}`);
} catch (error) {
  // Only the failure class is printed: SMTP replies can echo the recipient.
  const message = String(error?.message ?? error);
  const stage = /credential/i.test(message) ? 'config'
    : /535|authentication/i.test(message) ? 'auth'
      : /rejected (\w+)/.exec(message)?.[1] ?? 'other';
  console.log(`RESULT failed stage=${stage} message=${message.slice(0, 100)}`);
  process.exit(1);
}
