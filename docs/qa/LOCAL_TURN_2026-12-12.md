# Local TURN protocol smoke — 12 December 2026

This is local protocol evidence for the TURN credential contract, not release acceptance. It does not prove a WebRTC selected candidate pair, two physical networks, a public VPS, TLS/`turns:`, or real Internet reachability. No project checklist item was marked complete by this run.

## Scope and setup

The owner authorized creating disposable test resources because no provider TURN server or second physical device was available.

- Script: `infra/turn/test-local.ps1` (new, self-contained PowerShell).
- Server image: `coturn/coturn:4.6.3`, the version pinned in `infra/turn/compose.yml`.
- Image id: `sha256:71c3c990283385567f11794ee692e3a47b66fd9b0bb39e42afbe776e331dd888`
- Image digest: `coturn/coturn@sha256:71c3c990283385567f11794ee692e3a47b66fd9b0bb39e42afbe776e331dd888`
- Host: Docker Engine 29.10.1 on Windows; the container itself is Linux coturn.
- Network: a throwaway bridge network named `android-app-server-turn-test-net`; the server container publishes no host ports and the client containers join the same bridge.
- Config: generated at runtime into `.git/codex-orchestrator/turn/turnserver.conf` and mounted read-only into the container. The random `static-auth-secret` is written only to `.git/codex-orchestrator/turn/authsecret`; it is not embedded in the script and is not printed.
- Credentials: `username = "<unix-expiry>:<user>:<session>"`, `credential = base64(HMAC-SHA1(secret, username))`, matching `server/src/domain/calls/ice.ts`. Lifetime used by the run: 300 seconds.

The script refuses to run if the exact `android-app-server-turn-test-*` container or network name already exists, and only removes names it created in that run. It performs no `docker system prune`, no volume/network prune, and no deletion of unrelated containers.

## Executed checks and actual results

Command:

```powershell
& .\infra\turn\test-local.ps1
```

| Check | Actual result |
| --- | --- |
| Pinned image present | PASS: `coturn/coturn:4.6.3`, id/digest recorded above. |
| coturn startup on isolated bridge | PASS: reported auth threads within 20 seconds. |
| No published host ports | PASS: `HostConfig.PortBindings` empty. |
| Authenticated UDP relay | PASS: `turnutils_uclient -y -m 2 -n 5` self-peer mode, `sent=20 recv=20 lost=0`, attempt 1. |
| TCP client transport to TURN | PASS: same self-peer run with `-t`, `sent=20 recv=20 lost=0`, attempt 1. UDP relay remained the media transport. |
| Invalid credential rejected | PASS: valid expiry/username shape with a credential HMAC'd over a different scope; allocation failed (`Cannot complete Allocation`), exit 255, no packets received. |
| Expired credential rejected | PASS: correct HMAC for a username whose expiry was 60 seconds in the past; allocation failed, exit 255, no packets received. |
| Cleanup | PASS: only `android-app-server-turn-test-*` containers/network removed; no leftovers confirmed after the run. |

Full run duration: **16.8 s**. Self-check mode (`-SelfCheck`) also exits 0 and creates nothing.

The packet assertions parse the client's own final `tot_send_msgs`/`tot_recv_msgs` and `Total lost packets` lines; a zero process exit code alone is not treated as success, and a rejected credential is only accepted as negative evidence when coturn reports allocation failure and no packets are received.

## Limitations

- Single Docker host, one bridge network, one coturn process. This does not exercise NAT traversal, public IP discovery, a remote peer on another network, or relay-only WebRTC candidate selection.
- `no-tls`/`no-dtls` were used; `turns:` on 5349, certificates, domain names, and TLS behavior were not tested.
- `turnutils_uclient` client-to-client mode is a scripted echo of STUN/TURN packets, not a real audio/video call, codec path, or mobile client.
- The relay port range is the local default `49160-49200`; firewall/NAT rules for a public host were not exercised.
- No provider credentials, production TURN config, deployment state, or existing containers were used or changed.
- Runtime logs are local under `.git/codex-orchestrator/`; they are disposable and are not durable release evidence.

## Remaining acceptance

Still open for the calls checklist: a real coturn deployment with a public IP and firewall/NAT rules, `TURN_URLS`/`TURN_SECRET` synced to the server, two physical devices on separate networks with forced relay, credential expiry during a live call, and mobile lifecycle checks.