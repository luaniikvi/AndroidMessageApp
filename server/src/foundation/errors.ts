export class AppError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly fields: Record<string, string[]> | null = null,
  ) { super(message); }
}

export function unavailable(module: string): never {
  throw new AppError(503, 'SERVICE_UNAVAILABLE', `${module} chưa được bật ở baseline N1`);
}
