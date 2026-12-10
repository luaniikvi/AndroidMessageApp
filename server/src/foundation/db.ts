import pg, { type PoolClient, type QueryResultRow } from 'pg';

export interface Sql {
  query<R extends QueryResultRow = QueryResultRow>(text: string, values?: unknown[]): Promise<pg.QueryResult<R>>;
}
export interface Tx extends Sql {
  afterCommit(callback: () => void | Promise<void>): void;
}

export function createPool(connectionString: string): pg.Pool {
  return new pg.Pool({ connectionString, max: 10, connectionTimeoutMillis: 5000, idleTimeoutMillis: 30000 });
}

export class Database implements Sql {
  constructor(readonly pool: pg.Pool, private readonly onAfterCommitError: (error: unknown) => void) {}
  query<R extends QueryResultRow = QueryResultRow>(text: string, values?: unknown[]) {
    return this.pool.query<R>(text, values);
  }
  async transaction<T>(work: (tx: Tx) => Promise<T>): Promise<T> {
    const client = await this.pool.connect();
    return runTransaction(client, work, this.onAfterCommitError);
  }
}

export async function runTransaction<T>(
  client: Pick<PoolClient, 'query' | 'release'>,
  work: (tx: Tx) => Promise<T>,
  onAfterCommitError: (error: unknown) => void,
): Promise<T> {
  const callbacks: (() => void | Promise<void>)[] = [];
  let open = true;
  let broken = false;
  let result: T;
  const tx: Tx = {
    query: (text, values) => {
      if (!open) throw new Error('Transaction is closed');
      return client.query(text, values);
    },
    afterCommit: callback => {
      if (!open) throw new Error('Transaction is closed');
      callbacks.push(callback);
    },
  };
  try {
    await client.query('BEGIN');
    result = await work(tx);
    await client.query('COMMIT');
  } catch (error) {
    try { await client.query('ROLLBACK'); } catch { broken = true; }
    throw error;
  } finally {
    open = false;
    client.release(broken);
  }
  // Commit đã bền vững: lỗi vận chuyển event không được biến thành lỗi rollback/retry thao tác ghi.
  for (const callback of callbacks) {
    try { await callback(); } catch (error) {
      try { onAfterCommitError(error); } catch { /* Reporter lỗi cũng không thể đảo ngược COMMIT đã thành công. */ }
    }
  }
  return result;
}
