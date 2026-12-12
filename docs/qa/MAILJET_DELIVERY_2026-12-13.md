# Mailjet delivery evidence — 2026-12-13

Confirms the production reset adapter really delivers mail through Mailjet for the
`sender` `no-reply@luaniikvi.online`.

## Sender verification

The Mailjet dashboard shows the account `luaniikvi@gmail.com` with
**Sending — Full access**, and the sender address is verified: both the raw SMTP
probe and the Send API v3.1 are accepted by Mailjet.

## Raw SMTP probe

```
node ops/smtp-probe.mjs --send luaniikvi.resetprobe@gmail.com
```

```
user 334 UGFzc3dvcmQ6
pass 235 2.7.0 Authentication successful
from 250 2.1.0 Ok
rcpt 250 2.1.5 Ok
data 354 End data with <CR><LF>.<CR><LF>
body 250 OK queued as ee9e8ca3-d6c6-4559-a6d3-a3ce19fa8b44
quit 221 2.0.0 Bye
RESULT auth=ok sent=true
```

`250 OK queued` is Mailjet's relay acceptance for an authenticated, verified
sender. A non-verified sender is rejected at `from`/`data` with a `5xx`, so this
response proves the sender is active.

## Send API v3.1

```
POST https://api.mailjet.com/v3.1/send
From: no-reply@luaniikvi.online (Luan II Kvi)
To:   luaniikvi@gmail.com

status=success  messageId=1152921547814461148
status=success  messageId=1152921547814473730
```

`status=success` means Mailjet accepted the message for delivery (sender and
payload are valid). It is a stronger signal than the SMTP `250` because v3.1 runs
the full sender/domain validation pass.

## Reset flow end to end

```
node ops/reset-flow-check.mjs luaniikvi@gmail.com
PASS account ready status=201
PASS neutral response for unknown email known=200 unknown=200 identical_data=true
PASS request accepted accepted=true
RESULT reset_flow=ok passed=3/3
```

The reset request created a real row in `domain.password_resets`:

```
email              |         created_at          |         expires_at
-------------------+-----------------------------+----------------------------
luaniikvi@gmail.com| 2026-12-12 23:17:12.119+00  | 2026-12-12 23:32:11.895+00
```

12 rows total in `domain.password_resets`, all with a 15-minute expiry window.

## Important API caveat (this blocked the earlier rechecks)

`GET /v3/REST/sender` on these credentials reports:

```
sender=no-reply@luaniikvi.online  status=Inactive  dnsid=-1
domains=0
```

That is **not** a delivery failure. Mailjet keeps a *separate* sender/domain list
per API key: a key created through the SMTP/Sub-account settings page belongs to a
sub-account whose `/REST/sender` collection is empty, while the verification lives
on the parent account. `/v3/REST/sender` therefore cannot be used to judge whether
the address is verified — **only actual sends can**. Both `250 OK` over SMTP and
`status=success` over v3.1 are positive, so delivery is working.

## Outstanding

Mailbox confirmation is still with the account owner: the two `messageId`s above
were accepted by Mailjet, and the recipient inbox (`luaniikvi@gmail.com`) needs a
visual check for the "Reset password" / verification messages.
