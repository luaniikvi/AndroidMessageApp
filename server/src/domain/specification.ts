import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import type { HTTPMethods } from 'fastify';

export interface Operation {
  module: string; method: HTTPMethods; path: string; operationId: string;
  response: string; status: number; public: boolean; body?: string; query?: string; params?: string;
}
export async function loadSpecification(root = fileURLToPath(new URL('../../../contracts/', import.meta.url))) {
  const read = async (name: string) => JSON.parse(await readFile(resolve(root, name), 'utf8'));
  return {
    common: await read('common/schema.json') as object,
    domain: await read('domain/schema.json') as object,
    operations: await read('domain/routes.json') as Operation[],
  };
}
