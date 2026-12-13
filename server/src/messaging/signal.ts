import type { Signal } from "./ports.ts";
const uuid = (x: unknown): x is string =>
  typeof x === "string" &&
  /^[a-f\d]{8}-(?:[a-f\d]{4}-){3}[a-f\d]{12}$/i.test(x);
function record(x: unknown): x is Record<string, unknown> {
  return x !== null && typeof x === "object" && !Array.isArray(x);
}
/** Never accept a caller-selected recipient. N1 selects the peer after authorisation. */
export function validSignal(x: unknown): x is Signal & { requestId: string } {
  if (
    !record(x) ||
    typeof x.requestId !== "string" ||
    !uuid(x.callId) ||
    !uuid(x.signalId) ||
    !uuid(x.negotiationId)
  )
    return false;
  const base = ["requestId", "callId", "signalId", "negotiationId", "type"];
  if (x.type === "ICE") {
    const c = x.candidate;
    return (
      Object.keys(x).every((k) => [...base, "candidate"].includes(k)) &&
      record(c) &&
      Object.keys(c).every((k) =>
        ["candidate", "sdpMid", "sdpMLineIndex"].includes(k),
      ) &&
      typeof c.candidate === "string" &&
      Buffer.byteLength(JSON.stringify(c)) <= 4096 &&
      (c.sdpMid === null || typeof c.sdpMid === "string") &&
      (c.sdpMLineIndex === null ||
        (typeof c.sdpMLineIndex === "number" &&
          Number.isInteger(c.sdpMLineIndex) &&
          c.sdpMLineIndex >= 0))
    );
  }
  return (
    (x.type === "OFFER" || x.type === "ANSWER") &&
    Object.keys(x).every((k) => [...base, "sdp"].includes(k)) &&
    typeof x.sdp === "string" &&
    x.sdp.length > 0 &&
    Buffer.byteLength(x.sdp) <= 65536
  );
}
