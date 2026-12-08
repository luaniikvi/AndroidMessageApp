import { demoHost, fixture } from "../../server/tests/messaging/demo-host.mjs";
const host = await demoHost();
const address = await host.app.listen({
  host: "127.0.0.1",
  port: Number(process.env.PORT ?? 3102),
});
console.log({ address, fixture, tokens: ["alice", "bob", "outsider"] });
for (const sig of ["SIGINT", "SIGTERM"])
  process.once(sig, async () => {
    await host.close();
    process.exit(0);
  });
