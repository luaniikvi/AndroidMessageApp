/** Integration boundary for N1's server bootstrap. No Android dependencies. */
export type UUID = string;
export interface ActorSession {
  userId: UUID;
  sessionId: UUID;
  expiresAt?: string;
}
export interface Tx {
  query(
    sql: string,
    parameters?: unknown[],
  ): Promise<{ rows: Record<string, unknown>[] }>;
  afterCommit(callback: () => void | Promise<void>): void;
}
export interface AccessPort {
  authorize(
    actorId: UUID,
    conversationId: UUID,
    action: "READ" | "SEND" | "MESSAGE" | "CALL" | "PIN" | "MANAGE",
    tx?: Tx,
  ): Promise<{
    conversationId: UUID;
    type: "DIRECT" | "GROUP";
    memberIds: UUID[];
    myRole: string | null;
  }>;
  getActivityPolicy(
    actorId: UUID,
    targetId: UUID,
  ): Promise<{ allowed: boolean }>;
  getUserPublic(
    actorId: UUID,
    targetId: UUID,
    tx?: Tx,
  ): Promise<{ id: UUID; avatarAttachmentId: UUID | null }>;
}
export type Signal = { callId: UUID; signalId: UUID; negotiationId: UUID } & (
  | { type: "OFFER" | "ANSWER"; sdp: string }
  | {
      type: "ICE";
      candidate: {
        candidate: string;
        sdpMid: string | null;
        sdpMLineIndex: number | null;
      };
    }
);
export interface MessagingDependencies {
  db: { transaction<T>(fn: (tx: Pick<Tx, "query">) => Promise<T>): Promise<T> };
  access: AccessPort;
  authenticate(token: string): Promise<ActorSession | null>;
  sessionLive(actor: ActorSession): Promise<boolean>;
  assertActor?(tx: Tx, actor: ActorSession): Promise<void>;
  signalingActivity?(actor: ActorSession): Promise<void>;
  devicesMuted(actorId: UUID, conversationId: UUID): Promise<boolean>;
  conversationUsers(conversationId: UUID): Promise<UUID[]>;
  send(deviceToken: string, data: Record<string, string>): Promise<void>;
  callPolicy: {
    authorizeAndRoute(
      actor: ActorSession,
      signal: Signal,
    ): Promise<{ peerSessionId: UUID; normalizedSignal: Signal }>;
  };
}
