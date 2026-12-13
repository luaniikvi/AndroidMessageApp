# Bản phát hành — đối chiếu (OPS-08)

## Artifact hiện có

| Artifact | versionCode | SHA-256 | Trạng thái |
| --- | --- | --- | --- |
| `app-release-unsigned.apk` (build mới, FCM bật) | **2** | `15721e2d8e3745a7f985362abd0fdde89bf8fa85aad94d3b67070b6f090d7828` | **chưa ký** |
| `app-release-test-signed.apk` (bản cũ) | 1 | `b851bb2e7c51d1fc6601302155e5ef114b3b15d2fb662705d584c128cf445b8b` | ký TEST nhưng **trước HEAD** |

Chi tiết: `docs/qa/RELEASE_MANIFEST_2.json`.

`ops/release-manifest.mjs` trả **exit 1** với artifact cũ và ghi rõ:

> `Artifact PREDATES HEAD: rebuild and re-sign before handover; do not ship this file for the current commit.`

Đây là hành vi có chủ đích: chặn việc giao một APK không khớp commit.

## Vì sao bản ký cũ không dùng được

Bản ký cũ được tạo **trước** khi bật FCM và trước khi nâng version 2/1.1. Kiểm bằng `aapt2`:

- versionCode `1`, `versionName 1.0`
- không có `FCM_APPLICATION_ID`/`FCM_PROJECT_ID` đúng của project `android-app-5717f`

Giao bản này sẽ khiến người nhận thử một sản phẩm khác với mã đang có trên nhánh `integration`.

## Bản mới (versionCode 2) đã kiểm gì

| Thuộc tính | Giá trị |
| --- | --- |
| endpoint | `https://luaniikvi.online/api/v1/` (compile sẵn, không có override localhost) |
| `FCM_ENABLED` | `true`, project `android-app-5717f`, sender `909817403656` |
| R8 | bật (`optimization.enable = true`) |
| manifest export | chỉ `ShellActivity`; FileProvider không export (SEC-06) |
| kích thước | 56.726.848 bytes |

## Việc còn lại để đóng OPS-08

1. **Ký** `app-release-unsigned.apk` bằng keystore nghiệm thu và ghi SHA-256 bản đã ký vào
   `RELEASE_MANIFEST_2.json`.
   ```powershell
   apksigner sign --ks <keystore> --ks-key-alias <alias> --out app-release-v2-signed.apk app-release-unsigned.apk
   node ops\release-manifest.mjs app-release-v2-signed.apk docs\qa\RELEASE_MANIFEST_2_SIGNED.json
   ```
   Lần ký tự động trong phiên này không tạo được file (PowerShell + `.bat` quoting), nên **chưa có**
   bản ký mới — không ghi nhận sai.
2. Lưu `app/build/outputs/mapping/release/mapping.txt` (R8) cùng artifact để điều tra crash.
3. Sau khi ký: cài lên máy sạch, chạy smoke hành trình chính, rồi cập nhật `RELEASE_MANIFEST_2_SIGNED.json`.

## Nguyên tắc

Mọi thay đổi mã/schema/provider/endpoint sau nghiệm thu phải chạy lại gate bị ảnh hưởng và tạo lại
manifest; không giao APK khác với bản đã thử.
