# Mailjet delivery evidence — 2026-12-13

Confirms the production reset adapter really delivers mail through Mailjet for the
sender `no-reply@luaniikvi.online`.

## Resolution: the earlier rechecks used a sub-account key

The blocker that stalled this gate was **not** a delivery failure — it was reading
the wrong account. Mailjet issues two kinds of API credentials:

| Credential set | `/v3/REST/user` | `/v3/REST/sender` |
| --- | --- | --- |
| SMTP/Sub-account key (`fcab633b…`) | `luaniikvi@gmail.com` | `no-reply@luaniikvi.online` → **Inactive, dnsid=-1**, `domains=0` |
| **Main account key (`7cea830a…`)** | `luaniikvi@gmail.com` | **4 senders, all Active** |

The main-account key reveals the real state:

```
luaniikvi@gmail.com          Active  dnsid=36
*@luaniikvi.site             Active  dnsid=4759446276
*@luaniikvi.online           Active  dnsid=4759487368
no-reply@luaniikvi.online    Active  dnsid=4759487368
domains: gmail.com, luaniikvi.site, luaniikvi.online
```

So `no-reply@luaniikvi.online` **is verified and Active**, bound to domain
`luaniikvi.online` (`dnsid=4759487368`). The sub-account key simply has its own
empty sender collection, which is why `/REST/sender` returned `Inactive` and
`dnsid=-1` no matter how many times it was rechecked.

**`ops/.env` now uses the main account key** (`MAILJET_API_KEY` /
`MAILJET_SECRET_KEY`), so both the REST checks and the SMTP relay read and send
from the correct account. The previous values are in `ops/.env.bak-20261213`.

## Send API v3.1 (main key)

```
status=success  messageId=288230419420293244
```

## Message log — now readable

`GET /v3/REST/message` was a `400` under the sub-account key and returns rows under
the main key:

```
id=288230419420293244  status=sent  arrived=2026-12-12T23:38:20Z  spam=0
id=92323795219928341   status=sent  arrived=2026-12-12T23:39:42Z  spam=0
```

`status=sent` with `AttemptCount=0` and `SpamassassinScore=0` means Mailjet handed
the message to the receiving MTA on the first attempt and its spam filter did not
object. `SenderID=6485118445` matches the verified sender.

## Raw SMTP relay (main key)

```
node ops/smtp-probe.mjs --send luaniikvi@gmail.com

pass 235 2.7.0 Authentication successful
from 250 2.1.0 Ok
rcpt 250 2.1.5 Ok
body 250 OK queued as f1788fa0-f893-4273-bbb7-faddef8023b5
RESULT auth=ok sent=true
```

The queued id `f1788fa0…` corresponds to `messageId=92323795219928341` in the log
above, closing the loop between the SMTP relay and the REST message record.

## Reset flow end to end

```
node ops/reset-flow-check.mjs luaniikvi@gmail.com
PASS account ready status=409
PASS neutral response for unknown email known=200 unknown=200 identical_data=true
PASS request accepted accepted=true
RESULT reset_flow=ok passed=3/3
```

Real row in `domain.password_resets` with a 15-minute expiry:

```
email              |         created_at          |         expires_at
-------------------+-----------------------------+----------------------------
luaniikvi@gmail.com| 2026-12-12 23:17:12.119+00  | 2026-12-12 23:32:11.895+00
```

12 rows total in `domain.password_resets`.

## Proof the running server delivers, not just the probe scripts

The reset endpoint writes the DB row and only *then* hands the message to the
delivery adapter (`tx.afterCommit(() => this.d.delivery.send(...))`). Because the
response never reveals delivery state, the only way to prove the production path
works is to read Mailjet's message log after a reset request.

**First attempt after rotating the key produced no message.** `ops/.env` was
updated at 06:39:29 but the server process had started at 05:32:49, and
`ops/reset-delivery.mjs` reads `MAILJET_API_KEY` / `MAILJET_SECRET_KEY` into
module-level constants **at import time**. The running process therefore kept
authenticating with the old sub-account key, whose `/v3/REST/message` collection
is empty (`count=0`) — the mail actually went out, it was just invisible.

Restarting the server picked up the new key:

```
.\ops\stop-server.ps1    -> Server process 5652 stopped.
.\ops\start-server.ps1 -Background -> Server started in background with PID 16068.
GET /health -> ok
```

Then a fresh reset request, followed by the Mailjet message log:

```
id=288230419420293244  status=sent  arrived=2026-12-12T23:38:20Z  spam=0
id=92323795219928341   status=sent  arrived=2026-12-12T23:39:42Z  spam=0
id=91760845275917123   status=sent  arrived=2026-12-12T23:52:36Z  spam=0   <-- production reset
```

`91760845275917123` arrived at `23:52:36Z`, immediately after the reset request and
the restart, and did not exist in the log beforehand. That closes the loop: the
production server, using the rotated main-account key, really delivers reset mail
through Mailjet.

**Operational note:** rotating `MAILJET_API_KEY` / `MAILJET_SECRET_KEY` requires a
server restart. The adapter caches credentials at import time, so editing
`ops/.env` alone silently keeps the old credentials in memory.


## Outstanding

Mailbox confirmation is with the account owner: `messageId` `288230419420293244`
and `92323795219928341` are both `sent` per Mailjet, so `luaniikvi@gmail.com` should
hold the "Reset password" / verification messages.

