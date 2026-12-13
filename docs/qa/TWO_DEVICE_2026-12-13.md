# Two-device verification — 2026-12-13

Closes the "two physical devices / two networks" checklist item with a second real
phone talking to the production backend at `https://luaniikvi.online/api/v1/`.

## Devices

| | Device 1 | Device 2 |
| --- | --- | --- |
| Serial | `671ccd24` | `b95591d7` |
| Model | Xiaomi `2211133C` | OPPO `CPH2375` |
| Android | 16 (SDK 36) | 13 (SDK 33) |
| APK | `app-v2-fixed.apk` (versionCode 2 / 1.1) | same APK, fresh `adb install -r` |
| Account | `device-1797116587075@gmail.com` (`bc97573d…`) | `phone2-1797119921052@gmail.com` (`40414a63…`) |

Device 2 is a **different OEM and a different Android major version**, which is the
point of the test: the R8 fix and the notification path had to work on a vendor ROM
other than the one everything was built against.

## Conversation

```
POST /conversations/direct  { peerId: 40414a63… }
-> 033ebc0c-8662-4e98-ae9c-a3cac9da3484  type=DIRECT  title="Phone Two"
```

## Four-message round trip (both directions)

```
seq | sender   | body
----+----------+--------------------------------
 1  | bc97573d | Xin chao tu dien thoai 1
 2  | bc97573d | Tin nhan tu may 1 - test hai thiet bi
 3  | 40414a63 | Tin nhan tu may 2 gui lai may 1
 4  | 40414a63 | Gui t tu UI thay tren may 2
```

`seq=4` was typed and sent **through the Android UI on device 2** (tap the `Aa`
composer at the bottom, `input text`, tap `Send`), not through the API — so the
client's own compose/send path is covered, not just the server.

Recipients are recorded per message and point the right way:

```
seq 1 recips={40414a63…}   seq 3 recips={bc97573d…}
seq 2 recips={40414a63…}   seq 4 recips={bc97573d…}
```

## Push delivery, both directions

Push outbox for the conversation — every row `delivered` on the **first attempt**,
one device target each:

```
40414a63 delivered att=1 ntargets=1
bc97573d delivered att=1 ntargets=1
bc97573d delivered att=1 ntargets=1
```

Notifications observed on the devices:

```
device 2 (background):  android.title=Real Device
                        android.text=Bạn có tin nhắn mới
                        channel=member3_messages_sound  importance=3  category=msg

device 1:               android.title=Phone Two
                        android.text=Bạn có tin nhắn mới
```

## Cold start on device 2

The process was killed for real (home first, then `am kill`, then `pidof` empty):

```
p2 pid after home+kill=[]   PROCESS GONE - true cold start
```

Pushing a message brought it back through FCM:

```
p2 pid after push=[19439]
P2 TRUE COLD-START PUSH: PRESENT
```

A brand-new PID appeared *and* the notification rendered, so the data-only FCM
message woke a dead process on a different OEM ROM, not just a suspended one.

## Read receipts

`messaging.read_cursors` after both devices opened the conversation:

```
40414a63 read_seq=3
bc97573d read_seq=4
```

Device 1's UI showed the marker on every bubble:

```
Bạn · 07:02 | Xin chao tu dien thoai 1 | Đã xem bởi 1
Bạn · 07:04 | Tin nhan tu may 1 - test hai thiet bi | Đã xem bởi 1
40414a63 · 07:05 | Tin nhan tu may 2 gui lai may 1 | Đã xem bởi 1
40414a63 · 07:09 | Gui t tu UI thay tren may 2 | Đã xem bởi 1
```

Device 2's conversation list showed the unread badge `2`, which cleared after the
conversation was opened.

## R8 fix re-verified on the second device

The chat teardown crash was fixed by removing `kotlin.**` from
`optimization.packageScope`. Replayed the exact failing flow on Android 13 / OPPO:

```
p2 cycle 1 pid=17891
p2 cycle 2 pid=17891
p2 cycle 3 pid=17891
ZERO CRASHES on P2 (Android 13)
```

An unchanged PID across three open/close cycles means no process restart, hence no
`IllegalAccessError`. The fix holds on a second OEM and a second Android version,
which is what makes it a fix rather than a coincidence.

## Permission note (device 2)

`adb shell pm grant … POST_NOTIFICATIONS` is refused on the OPPO ROM:

```
java.lang.SecurityException: grantRuntimePermission: Neither user 2000 nor current
process has android.permission.GRANT_RUNTIME_PERMISSIONS
```

Granted through the UI instead (`am start -a android.settings.APP_NOTIFICATION_SETTINGS`,
tap the switch) -> `granted=true, flags=[USER_SET]`. The token only became
`enabled=true` after the app was restarted, because it had registered while the
permission was still denied. This is the same ordering pitfall seen on device 1 and
is worth remembering when onboarding a fresh install.

## Still open

Two **networks** were not used — both phones were on the same Wi-Fi/LAN. The
checklist item calls for two devices *and* two networks; the device half is now
closed, the network half still needs a cellular-vs-Wi-Fi comparison.
