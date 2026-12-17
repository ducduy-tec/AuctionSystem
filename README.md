# Hệ thống Đấu giá Trực tuyến (Online Auction System)

Dự án phát triển ứng dụng đấu giá trực tuyến theo mô hình Client - Server, sử dụng Java cho xử lý logic và JavaFX cho giao diện người dùng.

## 📝 Mô tả bài toán và Phạm vi hệ thống

### 1. Mô tả bài toán
Đây là hệ thống đấu giá trực tuyến được xây dựng bằng Java, cho phép người dùng tham gia các phiên đấu giá theo thời gian thực. Hệ thống hỗ trợ nhiều vai trò người dùng gồm Bidder, Seller và Admin.

Phạm vi chính của hệ thống:

* Bidder có thể xem danh sách phiên đấu giá, tham gia phòng đấu giá, đặt giá, theo dõi lịch sử bid và biểu đồ giá theo thời gian thực.
* Seller có thể tạo sản phẩm, mở phiên đấu giá và xóa sản phẩm/phiên đấu giá của mình.
* Admin có thể xem toàn bộ phiên đấu giá, hủy hoặc xóa phiên.
* Hệ thống hỗ trợ realtime update bằng WebSocket, auto-bidding, anti-sniping, xử lý trạng thái phiên và thanh toán sau khi thắng đấu giá.

### 2. Phạm vi hệ thống (System Scope)
*   **Mô hình hoạt động:** Client - Server, giao tiếp qua WebSocket với dữ liệu JSON (Gson). Chỉ Server truy cập cơ sở dữ liệu.
*   **Vòng đời phiên đấu giá:** Tự động chuyển đổi trạng thái: `OPEN` (Chờ mở) -> `RUNNING` (Đang diễn ra) -> `FINISHED` (Đã kết thúc) -> `PAID` (Đã thanh toán) / `CANCELED` (Đã hủy).
*   **Cơ chế đặt giá:** Người tham gia đặt giá thủ công hoặc thiết lập tự động đặt giá (Auto-bid) với ngân sách tối đa và bước tăng.
*   **Chính sách thanh toán:** Sau khi phiên kết thúc, người thắng có 5 phút để thanh toán. Nếu quá hạn, Server tự động chuyển phiên sang `CANCELED`.

---

## 💻 Công nghệ sử dụng, môi trường chạy và yêu cầu cài đặt

### 1. Công nghệ sử dụng
* Ngôn ngữ: Java
* Giao diện: JavaFX + FXML + CSS
* Build tool: Maven (một `pom.xml` dùng chung cho `common`, `server` và `client`)
* Realtime communication: WebSocket (Java-WebSocket)
* Database: SQLite (file `auction.db`, tự tạo schema khi Server khởi động)
* JSON: Gson
* Unit Test: JUnit 5
* CI: GitHub Actions
* Triển khai server: LOCAL / Render (`wss://`)

### 2. Môi trường chạy và Yêu cầu cài đặt
*   **Hệ điều hành:** Windows, macOS hoặc Linux.
*   **Yêu cầu cài đặt:**
    *   Java 25 trở lên để chạy bản đóng gói.
    *   JDK 25 và Maven 3.8+ nếu chạy từ mã nguồn (đặt `JAVA_HOME` trỏ tới JDK).
    *   Không cần cài database riêng: SQLite được nhúng sẵn, file `auction.db` được tạo cùng thư mục dự án ở lần chạy Server đầu tiên.

### 3. Cấu hình (`config.properties`)

| Khóa | Ý nghĩa | Mặc định |
|------|---------|----------|
| `server.host` | Địa chỉ Server lắng nghe / Client kết nối | `0.0.0.0` (client đổi thành `localhost`) |
| `server.port` | Cổng Server | `8080` |
| `auction.websocket.url` | URL WebSocket đầy đủ cho Client (ưu tiên hơn host/port) | `wss://auctionsystem-1-pit6.onrender.com` |
| `database.url` | Đường dẫn SQLite (`jdbc:sqlite:...`) | `jdbc:sqlite:auction.db` |

Các biến môi trường có thể ghi đè: `PORT`, `SERVER_PORT` (cổng Server) và `SOCKET_SERVER_URL` (URL Server cho Client).

---

## 🏗️ Kiến trúc & Cấu trúc thư mục dự án

```
AuctionProject/
├── common/                         # Module dùng chung giữa Client và Server
│   └── src/main/java/com/auction/common/
│       ├── model/                  # Entity, User (Bidder/Seller/Admin), Item (Electronics/Art/Vehicle),
│       │                           # Auction, AuctionStatus, BidTransaction, AutoBid, AntiSnipingPolicy
│       ├── protocol/               # Message, Action, EventType, ErrorCode, ErrorInfo + dto/ (AuctionDTO, BidDTO, ItemDTO, UserDTO)
│       ├── exception/              # InvalidBidException, AuctionClosedException, DataAccessException
│       ├── dto/                    # BidUpdateEvent
│       └── config/                 # AppConfig (đọc config.properties / biến môi trường)
├── server/                         # Module Server (Controller → Service → DAO → Database)
│   └── src/
│       ├── main/java/com/auction/server/
│       │   ├── network/            # ServerMain, AuctionWebSocketServer
│       │   ├── controller/         # Account/Item/Auction/Bid Controller, RequestData, RequestFailure
│       │   ├── service/            # AccountService, ItemService, AuctionService, AutoBidService, AuctionReadService
│       │   ├── dao/ + dao/impl/    # Interface DAO và cài đặt SQLite
│       │   ├── concurrency/        # AuctionLockManager (khóa theo từng phiên)
│       │   └── pattern/            # singleton/, factory/, observer/
│       ├── main/resources/schema.sql
│       └── test/                   # Các lớp JUnit Test
├── client/                         # Module Client JavaFX (MVC)
│   └── main/
│       ├── java/com/auction/client/
│       │   ├── Launcher.java, MainApp.java   # Điểm khởi chạy
│       │   ├── controller/         # Login, Signup, Home, AuctionCard, AuctionDetail, AuctionRoom, MyProducts, Admin
│       │   ├── model/              # AuctionItem, AuctionStatus
│       │   ├── network/            # AuctionWebSocketClient
│       │   └── util/               # SceneNavigator, UserSession, AuctionMapper
│       └── resources/com/auction/client/
│           ├── fxml/               # Login, Signup, Home, AuctionCard, AuctionDetail, AuctionRoom, MyProducts, AdminView
│           └── css/
├── pom.xml                         # Maven parent
└── README.md
```

## 🚀 Khởi chạy hệ thống

### Cách 1 — Dùng file JAR có sẵn trong `releases/` (Windows)

Cài Java 25 trở lên. Tải [server.jar](./releases/server.jar) và [client.jar](./releases/client.jar) vào cùng một thư mục, rồi mở hai cửa sổ PowerShell tại đó. Nếu đã tải cả dự án, mở hai cửa sổ tại thư mục `releases/`.

1. Khởi động Server ở cửa sổ thứ nhất và giữ cửa sổ này mở.

   ```powershell
   java -jar server.jar
   ```

2. Khi thấy `Auction WebSocket Server started on port 8080`, chạy Client ở cửa sổ thứ hai. Biến môi trường dưới đây hướng Client tới Server vừa mở trên máy.

   ```powershell
   $env:SOCKET_SERVER_URL = "ws://localhost:8080"
   java -jar client.jar
   ```

### Cách 2 — Chạy từ mã nguồn bằng Maven

Cài JDK 25 và Maven 3.8+. Mở hai terminal tại thư mục gốc của dự án (nơi có `pom.xml`). Kiểm tra bằng `mvn -version` để chắc chắn Maven đang dùng JDK 25.

1. Biên dịch và khởi động Server ở terminal thứ nhất.

   ```sh
   mvn compile exec:java "-Dexec.mainClass=com.auction.server.network.ServerMain"
   ```

2. Khi Server báo đã mở cổng `8080`, giữ terminal thứ nhất chạy và mở Client ở terminal thứ hai bằng lệnh tương ứng.

   **PowerShell**

   ```powershell
   $env:SOCKET_SERVER_URL = "ws://localhost:8080"
   mvn javafx:run
   ```

   **Bash / zsh (Linux, macOS hoặc Git Bash)**

   ```sh
   SOCKET_SERVER_URL=ws://localhost:8080 mvn javafx:run
   ```

### Kết nối tới Server trên Render

Nếu server đang chạy trên Render, có thể chạy client bằng cách truyền biến môi trường `SOCKET_SERVER_URL`.

### PowerShell

```powershell
$env:SOCKET_SERVER_URL="wss://auction-server-hogy.onrender.com"
java -jar releases/client.jar
```

### Git Bash

```bash
export SOCKET_SERVER_URL="wss://auction-server-hogy.onrender.com"
java -jar releases/client.jar
```

Nếu không đặt `SOCKET_SERVER_URL`, client sẽ dùng cấu hình local mặc định trong `config.properties`.  

## ✅ Danh sách chức năng đã hoàn thành

### 🔐 1. Hệ thống & Tài khoản
*   **Đăng ký & Đăng nhập:** Đăng ký người dùng mới với vai trò `Seller` hoặc `Bidder`; mật khẩu được băm SHA-256 trước khi lưu.
*   **Màn hình Home theo vai trò:** Tự động điều hướng giao diện phù hợp với vai trò (Admin vào Admin Panel; Seller có mục "Sản phẩm của tôi"; Bidder có mục "Sản phẩm đã thắng").

### 📦 2. Quản lý vật phẩm (Item Management)
*   **Thêm/Xóa vật phẩm:** Seller tạo sản phẩm kèm phiên đấu giá (giá khởi điểm, thời gian bắt đầu, thời lượng) và xóa sản phẩm của mình (không xóa được khi phiên đang `RUNNING` hoặc đã `PAID`).
*   **Phân loại vật phẩm chi tiết (kế thừa từ `Item`):**
    *   *Điện tử (Electronics)* — thương hiệu, model, bảo hành
    *   *Xe cộ (Vehicle)* — hãng, dòng xe, năm sản xuất, số km
    *   *Tác phẩm nghệ thuật (Art)* — nghệ sĩ, năm sáng tác, chất liệu
*   **Tìm kiếm & lọc:** Tìm theo tên, lọc theo danh mục và trạng thái phiên.

### 🔨 3. Quản lý phiên đấu giá (Admin Panel)
*   **Xem toàn bộ phiên:** Danh sách phiên kèm trạng thái; lọc theo trạng thái.
*   **Điều phối phiên:** Admin có thể hủy (`Cancel`) phiên đang `OPEN`/`RUNNING` hoặc xóa phiên cùng lịch sử đặt giá.

### 💬 4. Phòng đấu giá thời gian thực (Real-time Auction Room)
*   **Cập nhật dữ liệu tức thời:** Hiển thị đồng hồ đếm ngược, người dẫn đầu, lịch sử đặt giá và giá cao nhất. Mọi client trong cùng phòng được đẩy cập nhật qua WebSocket ngay khi có bid mới (không polling).
*   **Đặt giá thủ công (Manual Bid):** Giá phải cao hơn giá hiện tại và đạt tối thiểu `giá hiện tại + bước giá`; Seller không được đặt giá cho phiên của mình.
*   **Đấu giá tự động (Auto-bid):** Người dùng đặt ngân sách và bước tăng; hệ thống tự trả giá khi có đối thủ vượt giá, không vượt `maxBid`, ưu tiên theo thời điểm đăng ký auto-bid (dùng `PriorityQueue`), có thể bật/tắt bất cứ lúc nào.
*   **Chống bắn tỉa (Anti-sniping):** Nếu có bid hợp lệ (thủ công hoặc tự động) trong 30 giây cuối, phiên tự động gia hạn thêm 30 giây và thông báo tới các client.
*   **Biểu đồ đường giá realtime:** `LineChart` JavaFX cập nhật mỗi khi có bid mới, hiển thị tối đa 30 điểm gần nhất, đánh dấu điểm giá cao nhất.
*   **Xử lý đấu giá đồng thời:** Mỗi phiên có một `ReentrantLock` riêng (`AuctionLockManager`); đặt giá + xử lý auto-bid + cập nhật phiên nằm trong một transaction, rollback khi lỗi — tránh lost update, rollback giá và hai người cùng thắng.

### 💸 5. Xử lý sau đấu giá & Thanh toán
*   **Quản lý trạng thái phiên:** `OPEN` → `RUNNING` → `FINISHED` → `PAID` / `CANCELED`. Server quét mỗi giây để tự mở phiên đến giờ, đóng phiên hết giờ và xác định người thắng.
*   **Danh sách sản phẩm đã thắng:** Bidder tra cứu các phiên đã thắng.
*   **Xác nhận thanh toán:** Chỉ người thắng cuộc mới được thanh toán.
*   **Tác vụ quét tự động (Payment Timeout):** Sau 5 phút kể từ khi phiên kết thúc mà chưa thanh toán, trạng thái tự động chuyển thành `CANCELED`.

### 🛡️ 6. Xử lý lỗi
*   Ngoại lệ tùy chỉnh: `InvalidBidException`, `AuctionClosedException`, `DataAccessException`.
*   Mã lỗi giao thức (`ErrorCode`): `BAD_REQUEST`, `UNAUTHORIZED`, `FORBIDDEN`, `NOT_FOUND`, `INVALID_BID`, `AUCTION_CLOSED`, `INTERNAL_ERROR`...
*   Báo lỗi khi đặt giá thấp hơn mức tối thiểu hoặc không hợp lệ.
*   Chặn đặt giá khi phiên chưa mở / đã đóng / hết giờ.
*   Kiểm tra phân quyền (chỉ Seller tạo sản phẩm, chỉ Admin/chủ phiên được hủy/xóa).
*   Xử lý lỗi mất kết nối: yêu cầu timeout sau 10 giây, thông báo lỗi trên giao diện.

### 🧪 7. Kiểm thử và CI
*   Unit test bằng JUnit 5 cho các logic quan trọng:
    *   `BidPlacementTest` — đặt giá hợp lệ/không hợp lệ, phiên đóng, rollback, đặt giá đồng thời
    *   `AutoBidServiceTest` — auto-bid, thứ tự ưu tiên, anti-sniping
    *   `AuctionServiceTest` — chuyển trạng thái, thanh toán, hết hạn thanh toán, xóa phiên
    *   `AccountServiceTest`, `ItemServiceTest`, `ClientBroadcasterTest`
*   GitHub Actions tự động build và chạy test khi push / pull request.

### 8. Link báo cáo và video demo

* [Báo cáo dự án (PDF)](./Baocao.pdf)