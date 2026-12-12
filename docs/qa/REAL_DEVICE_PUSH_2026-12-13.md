# Real-device push evidence — 2026-12-13

Proves the production release APK receives an end-to-end FCM push notification on
physical hardware against `https://luaniikvi.online/api/v1/`.

## Device

| Field | Value |
| --- | --- |
| ADB serial | `671ccd24` |
| Model | Xiaomi `2211133C` (Xiaomi 13) |
| Android | 16 / SDK 36 |
| GMS + GSF | present |
| Package | `com.example.androidmessageapp` |
| versionCode / versionName | `2` / `1.1` |
| Signer SHA-256 | `a3f298ee9b6ae9268d9a4afc0dcb7d0259c04e4a4dce59627b2bfe8d9e9ee16b` |

Release APK was signed with the acceptance keystore
(`.git/codex-orchestrator/signing/completion-test.p12`, alias `completion-test`)
and installed with `adb install -r`.

## Notification permission

Android 13+ requires an explicit runtime grant. Before the grant the app
registered its device token with `enabled=false`, which correctly caused the
push worker to skip the device (`if (!d.enabled) continue;`).

```
adb shell pm grant com.example.androidmessageapp android.permission.POST_NOTIFICATIONS
adb shell appops set com.example.androidmessageapp POST_NOTIFICATION allow
```

After an app restart the same installation re-registered with `enabled=true`.

## Device token registration

Screen flow on the physical device: `Đăng nhập` → email + password →
`Cuộc trò chuyện của bạn` shell home. The app then registered its FCM token.

```sql
SELECT lower(u.email), dt.enabled, left(dt.token,26)
  FROM messaging.device_tokens dt JOIN domain.users u ON u.id = dt.user_id;
```

```
 device-1797116587075@gmail.com  | t | e2K9ja1rSO2hNUnBCLx1DA:APA...
```

## Provider acceptance

```
node ops/fcm-send-check.mjs <token>
RESULT fcm_send=accepted
```

## End-to-end message push

1. Registered a second account (`peer-<stamp>@gmail.com`).
2. `POST /friend-requests` from the device account, `PUT /friend-requests/{id}`
   `{"action":"ACCEPT"}` from the peer.
3. `POST /conversations/direct` with `peerId` = device account → conversation
   `bd2a52f9-70f8-4496-9e8e-a3ba36313483`.
4. `POST /conversations/{id}/messages` from the peer with
   `{"type":"TEXT","text":"Real device push test"}`.

Durable outbox row reached `delivered` on the first attempt and recorded the real
installation id:

```
 status    | attempt |        delivered_targets
-----------+---------+----------------------------------------
 delivered |       1 | {f24bd664-f846-4c70-bd1c-32205b23c9cd}
```

Notification actually posted on the device (`adb shell dumpsys notification --noredact`):

```
NotificationRecord(pkg=com.example.androidmessageapp id=0
  tag=bd2a52f9-70f8-4496-9e8e-a3ba36313483 importance=3
  channel=member3_messages_sound
  shortcut=member3_bd2a52f9-70f8-4496-9e8e-a3ba36313483
  flags=AUTO_CANCEL category=msg vis=PRIVATE)

android.title = String (Peer)
android.text  = String (Bạn có tin nhắn mới)
```

## All three delivery scenarios

Each scenario was exercised with a real message sent over the public API from a
peer account, and each produced a visible notification plus a `delivered` outbox
row targeting the real installation id `f24bd664-f846-4c70-bd1c-32205b23c9cd`.

| Scenario | Setup | Result |
| --- | --- | --- |
| Foreground | App on the shell home screen | notification posted, `delivered` attempt 1 |
| Background | `KEYCODE_HOME`, app still resident | notification posted, `delivered` attempt 1 |
| Cold start | `adb shell am kill` → `pidof` empty | FCM woke the app (`pid` returned `23580`) and posted the notification, `delivered` attempt 1 |

### Cold start detail

```
pid_before_kill=13092
pid_after_am_kill=            # process gone
msg=4b2a6dbd-7c9f-4589-adf8-4ba038586bf9
TRUE COLD START: notification present
android.title=String (Peer)
android.text=String (Bß║ín c├│ tin nhß║»n mß╗¢i)
pid_now=23580                 # FCM restarted the app
```

`adb shell am force-stop` was tried first and produced **no** notification. That is
correct Android behaviour, not a defect: `force-stop` puts the package into the
*stopped* state, in which the system discards all FCM traffic until the user
launches the app again. `am kill` (which terminates the process without setting
stopped state) is the correct way to simulate a swipe-away cold start.

## Notes / caveats

- `ProductionMessagingService` handles **data-only** payloads. The notification is
  rendered by the app's own `DeviceCoordinator`, not by the FCM SDK. This is why a
  minimal probe payload is accepted by FCM but produces no visible notification,
  while a real message payload does.
- Gboard is configured for Vietnamese Telex on this device, so `adb shell input
  text` rewrites sequences such as `ex` into `ẽ`. Test credentials typed through
  ADB must avoid those digraphs, otherwise the login fails with `@ẽample.com`.
- Only one physical device was attached during this run, so the two-device and
  two-network checklist items remain open.
