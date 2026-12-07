# TURN cho mốc gọi 1–1

Mốc 0 chỉ bàn giao cấu hình mẫu coturn; chưa cấp credential qua HTTP, chưa deploy VPS hoặc nghiệm thu media. Không dùng static-auth-secret mẫu trong môi trường thật.

Trên Linux VPS public IP, copy `turnserver.conf.example` thành `turnserver.local.conf`, thay public IP/domain/secret ngẫu nhiên. File local phải được ignore bằng local exclude hoặc secret mount bên ngoài Git. Dùng `docker compose -f infra/turn/compose.yml up -d` trên đúng host; network_mode host nhằm map UDP relay đơn giản. Mở 3478 UDP/TCP và dải relay 49160–49200 UDP trong firewall/NAT của host. Nếu sau NAT, cấu hình external-ip đúng public/private mapping. Docker Desktop trên Windows không được coi là deployment TURN public.

Mốc 4 triển khai credential ngắn hạn theo TURN REST API coturn: username gồm expiry Unix + user/session scope, credential HMAC-SHA1(secret, username) base64; TTL cấu hình ngắn, không log/lưu DB credential. ICE endpoint phải xác minh participant + đúng session còn quyền trước cấp; không trả cho người thứ ba. TLS/cert và port 5349 cần cấu hình với domain/cert thật khi triển khai, không đưa certificate private key vào Git.

Nghiệm thu với N2/N4: hai thiết bị trên hai mạng, AUDIO/VIDEO, ép iceTransportPolicy relay, kiểm tra selected candidate relay, credential hết hạn, logout/block/revoke đóng call, reconnect không hồi sinh ENDED. Fake signaling hoặc cùng Wi-Fi không thay thế các bước này. Chưa chạy các bước nghiệm thu ở Mốc 0.
