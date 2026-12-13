# Tóm tắt thay đổi candidate N1

Candidate nằm ở `C:\Users\SUGARLAP\Desktop\chatApp-n1-final`, branch local `feat/server-domain`, base `origin/feat/server-domain`. Không có file nào được stage, commit hoặc push. Danh sách dưới đây là các file đang được đề xuất cho commit N1; bỏ qua các dependency-local `node_modules`/`dist` nếu xuất hiện.

## Server domain/Foundation và kiểm thử

- `.ownership.yml` — chuyển rule N1 từ alias cũ sang `feat/server-domain`; ownership N2 không đổi.
- `.github/workflows/server.yml` — CI N1 độc lập, merge integration gate có điều kiện N2-present; migration clean/upgrade vẫn bắt buộc.
- `scripts/db/check-handoff.mjs` — scope checker xác nhận branch N1 mới.
- `scripts/db/generate-docs.mjs` — generator N1 cho tài liệu/API status.
- `server/package.json`, `server/package-lock.json` — đăng ký demo và shared integration smoke; thêm `socket.io-client` chỉ để N1-owned merge smoke test.
- `server/src/bootstrap/integrated.ts`, `server/src/bootstrap/server.ts` — adapter/composition entry N1, nạp implementation N2 động; không mang messaging implementation.
- `server/src/foundation/auth.ts` — actor session có expiry để N2 socket đóng khi access token hết hạn.
- `server/src/foundation/http.ts` — map HTTP errors từ plugin chung vào error envelope mà vẫn giữ code/status.
- `server/src/foundation/migrations.ts` — loại bỏ connection khỏi pool nếu unlock PostgreSQL lỗi.
- `server/tests/domain/calls.integration.test.ts`, `contracts.unit.test.ts`, `database-host.ts`, `security.integration.test.ts` — regression N1 cho quyền/calls, fixture, test DB an toàn và cursor.
- `server/tests/domain/demo.ts`, `services.unit.test.ts` — N1 demo có fake adapter tách biệt và 5 service guard unit cases bổ sung.
- `server/tests/server/integration.test.ts` — shared N1/N2 HTTP + PostgreSQL + Socket.IO smoke, gồm kiểm tra call heartbeat sau 31 giây; chỉ chạy khi N2 có mặt.

## Contract, hướng dẫn và báo cáo thuộc N1

- `contracts/domain/generate.mjs`, `contracts/domain/openapi.json`, `contracts/fixtures/domain/http.json` — source/generated API N1, fixture cập nhật cùng nhau.
- `contracts/domain/api-status.json`, `contracts/domain/postman.json` — trạng thái 46 endpoint và collection dùng với dữ liệu local; không chứa token/secret thật.
- `docs/n1/API_GUIDE.md`, `ARCHITECTURE.md`, `DATABASE.md`, `IMPLEMENTATION_REPORT.md`, `INTEGRATION_GUIDE.md`, `INTEGRATION_REQUESTS.md`, `README.md`, `TEST_GUIDE.md` — hướng dẫn N1 cập nhật và ghi giới hạn.
- `docs/n1/N1_FINAL_REPORT.md`, `N1_CHANGE_SUMMARY.md`, `N1_INTEGRATION_COMPATIBILITY.md`, `N2_REQUIRED_CHANGES.md`, `MERGE_VALIDATION_REPORT.md` — bàn giao yêu cầu lần này.

Không chép `docs/n1/input/**`, `.idea/**`, `.env`, `infra/*.local.env`, `local-test-*`, Android, implementation N2, output `server/dist/**`, dependency `node_modules/**` hoặc dữ liệu database. Root lockfile chỉ đổi vì test client dùng trong integration smoke; N2 lockfile/implementation vẫn thuộc N2.

## Trạng thái Git candidate

Tất cả thay đổi vẫn unstaged/untracked. Candidate N1 chỉ gồm các files liệt kê ở trên. Trước commit, xác nhận branch là `feat/server-domain`; review `git status --short --branch`, `git diff --check`, `git diff --stat`, từng tracked diff và nội dung untracked. Stage theo từng file từ candidate; không dùng `git add .`. Lệnh commit/push chỉ để chủ branch tự chạy sau review.
