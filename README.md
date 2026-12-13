# AuctionSystem

## Cấu hình và chạy

Chỉnh `config.properties` ở thư mục gốc dự án, cùng cấp với thư mục
`releases/`. Hai JAR đọc tệp này khi khởi động, kể cả khi mở JAR từ một
thư mục làm việc khác. Nếu JAR được đặt riêng bên ngoài `releases/`,
đặt tệp cấu hình cạnh JAR. Khi thiếu tệp ngoài, ứng dụng dùng các giá trị
đã đóng gói. Sau khi sửa cấu hình, khởi động lại ứng dụng tương ứng.

| Thuộc tính | Ý nghĩa |
| --- | --- |
| `server.host` | Địa chỉ server lắng nghe. `0.0.0.0` cho phép kết nối qua các giao diện IPv4. |
| `server.port` | Cổng WebSocket mà server lắng nghe. |
| `auction.websocket.url` | Địa chỉ client kết nối. Dùng `ws://localhost:8080` trên cùng máy hoặc thay `localhost` bằng IP server khi dùng LAN. Khi ghi cổng trong URL, hãy cập nhật cổng này nếu đổi `server.port`. |
| `database.url` | Ví dụ `jdbc:sqlite:auction.db` dùng tệp ở thư mục cấu hình. Có thể dùng đường dẫn tuyệt đối như `jdbc:sqlite:D:/AuctionData/auction.db`. |

Cổng server được chọn theo thứ tự `PORT`, `SERVER_PORT`, `server.port`, rồi đến `8080`. Hai tên viết hoa là biến môi trường. Giá trị cổng sai sẽ được ghi vào log và ứng dụng thử giá trị kế tiếp.

Client ưu tiên biến môi trường `SOCKET_SERVER_URL`, sau đó đến `socket.server.url` và `auction.websocket.url` trong tệp. Khi thiếu URL, client ghép `socket.server.ip` (hoặc `client.host`) với `socket.server.port` (mặc định dùng cổng server). Cổng 443 dùng `wss`; với tên máy kết thúc bằng `.onrender.com`, client dùng `wss` và bỏ cổng nội bộ. Khóa `database.path` vẫn dùng được cho đường dẫn SQLite.

Chạy `mvn` bằng JDK 25 để tạo lại hai JAR. Trong hai terminal ở thư mục dự án,
chạy `java -jar releases/server.jar` trước rồi chạy `java -jar releases/client.jar`.

<img width="1252" height="806" alt="image" src="https://github.com/user-attachments/assets/733904be-c078-47ee-bc59-dbb5d87aba9d" />
<img width="812" height="416" alt="image" src="https://github.com/user-attachments/assets/477377f2-4793-4cef-8330-fb6b2abfcfa8" />

