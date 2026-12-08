# TURN cho mốc gọi 1–1

N1 đã có ICE endpoint/session authorization và credential generator tại `server/src/domain/calls/ice.ts`, test clock/HMAC/expiry. Chưa deploy VPS hoặc nghiệm thu media. Không dùng static-auth-secret mẫu trong môi trường thật.

Trên Linux VPS public IP, copy `turnserver.conf.example` thành `turnserver.local.conf`, thay public IP/domain/secret ngẫu nhiên. File local phải được ignore bằng local exclude hoặc secret mount bên ngoài Git. Dùng `docker compose -f infra/turn/compose.yml up -d` trên đúng host; network_mode host nhằm map UDP relay đơn giản. Mở 3478 UDP/TCP và dải relay 49160–49200 UDP trong firewall/NAT của host. Nếu sau NAT, cấu hình external-ip đúng public/private mapping. Docker Desktop trên Windows không được coi là deployment TURN public.

Đặt TURN_URLS và TURN_SECRET trên server, secret trùng static-auth-secret coturn. Username gồm expiry Unix + user/session scope, credential HMAC-SHA1(secret, username) base64; TTL mặc định300 giây, tối đa600 khi đọc config. Không log/lưu DB credential. ICE endpoint xác minh participant, selected session (callee hợp lệ khi RINGING) và SEND policy trước cấp; ENDED bị từ chối. TLS/cert và port5349 cần domain/cert thật khi triển khai, không đưa private key vào Git. Compose cần mount local config/certificate nếu bật turns, không dùng domain ví dụ.

Nghiệm thu với N2/N4: hai thiết bị trên hai mạng, AUDIO/VIDEO, ép iceTransportPolicy relay, kiểm tra selected candidate relay, credential hết hạn, logout/block/revoke đóng call, reconnect không hồi sinh ENDED. Fake signaling hoặc cùng Wi-Fi không thay thế các bước này. Chưa chạy các bước nghiệm thu ở Mốc 0.
