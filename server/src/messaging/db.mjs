// Accept a pg.Pool from the composition root. Pass the transaction handle to domain ports.
export function postgres(pool) {
  return {
    async transaction(fn) {
      const c = await pool.connect();
      try {
        await c.query("BEGIN");
        const result = await fn(c);
        await c.query("COMMIT");
        return result;
      } catch (e) {
        await c.query("ROLLBACK");
        throw e;
      } finally {
        c.release();
      }
    },
  };
}
export function transactionRunner(db, onError = () => console.error({ code: "AFTER_COMMIT_FAILED" })) {
  return (fn) => {
    const events = [];
    return db
      .transaction((c) =>
        fn({
          query: (s, p) => c.query(s, p),
          afterCommit: (f) => events.push(f),
        }),
      )
      .then(async (v) => {
        for (const f of events) {
          try {
            await f();
          } catch (e) {
            onError(e);
          }
        }
        return v;
      });
  };
}
export const rows = async (t, s, p = []) => (await t.query(s, p)).rows;
export const one = async (t, s, p = []) => (await rows(t, s, p))[0];
export function fault(code, status = 422) {
  throw Object.assign(new Error(code), { code, status });
}
export const uuid = (s) =>
  typeof s === "string" &&
  /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/i.test(s);
export function check(b) {
  if (!b) fault("VALIDATION_ERROR");
}
export const date = (x) => new Date(x).toISOString();
