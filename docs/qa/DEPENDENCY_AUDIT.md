# Dependency audit (SEC-08)

## Kết quả 12/12 đêm

| Package | Trước | Sau | Ghi chú |
| --- | --- | --- | --- |
| `server/` (production deps) | 0 lỗ hổng | **0** | `npm audit --omit=dev` |
| `server/` (toàn bộ) | 2 high (`ws`) | **0** | override `ws@^8.23.2` |
| `server/src/messaging/` | 2 high (`ws`) | **0** | override `ws@^8.23.2` |

Lỗ hổng duy nhất là **`ws` 8.0.0–8.22.2 — memory exhaustion DoS qua pong không giới hạn**
(GHSA-...). Nó đi vào qua `socket.io-client` → `engine.io-client` → `ws`, và `socket.io-client` chỉ
là **devDependency** (dùng cho `ops/api-matrix.cjs`, `ops/realtime-smoke.cjs`, test). Production dùng
`fastify` + `pg` + `jose`, không import `ws` trực tiếp.

## Cách vá

Không nâng ồ ạt: chỉ thêm `overrides` để ép mọi bản `ws` lồng nhau lên bản đã vá.

```json
"overrides": { "ws": "^8.23.2" }
```

Áp cho `server/package.json` và `server/src/messaging/package.json`, sau đó `npm install` trong từng
thư mục. `socket.io-client` cũng được ghim `4.8.4`.

## Kiểm lại sau khi vá

| Gate | Kết quả |
| --- | --- |
| `npm audit` (cả hai package) | 0 lỗ hổng |
| `tests/push/*.unit.test.ts` | 15/15 pass |
| `npm run test:messaging` | 31/31 pass |
| `ops/realtime-smoke.cjs` | SMOKE PASS (Socket.IO client còn hoạt động) |

## Giới hạn

- Đây là kiểm theo advisory hiện có của npm; không thay thế pentest.
- Override `ws` là bản minor mới hơn; nếu `socket.io-client` cần API cũ, test probe ở trên sẽ bắt được
  (đã chạy lại và pass).
