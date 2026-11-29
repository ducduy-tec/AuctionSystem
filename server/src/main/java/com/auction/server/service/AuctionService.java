package com.auction.server.service;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.item.Item;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import java.util.List;
import java.time.LocalDateTime;

public class AuctionService {

    private final AuctionDao auctionDao;
    private final ItemDao itemDao;

    // Constructor khởi tạo các DAO cần dùng
    public AuctionService() {
        this.auctionDao = new AuctionDaoImpl();
        this.itemDao = new ItemDaoImpl();
    }

    // Cho phép kiểm thử nghiệp vụ với DAO giả, không cần kết nối database.
    public AuctionService(AuctionDao auctionDao, ItemDao itemDao) {
        this.auctionDao = java.util.Objects.requireNonNull(auctionDao, "auctionDao không được null");
        this.itemDao = java.util.Objects.requireNonNull(itemDao, "itemDao không được null");
    }

    /**
     * Nghiệp vụ: Tạo một phiên đấu giá mới
     *
     * @param itemId     Mã sản phẩm đem đấu giá
     * @param sellerId   Mã người bán (chủ món hàng)
     * @param startPrice Giá khởi điểm
     * @param stepPrice  Bước giá tối thiểu mỗi lần bid
     * @param startTime  Thời gian bắt đầu phiên
     * @param endTime    Thời gian kết thúc phiên
     * @return Đối tượng Auction sau khi đã lưu vào DB (đã có id)
     */
    public Auction createAuction(String itemId, String sellerId, double startPrice, double stepPrice,
                                 LocalDateTime startTime, LocalDateTime endTime) throws DataAccessException {

        // BƯỚC 1: KIỂM TRA TÍNH HỢP LỆ DỮ LIỆU CƠ BẢN
        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("Mã sản phẩm (itemId) không được để trống!");
        }
        if (sellerId == null || sellerId.isBlank()) {
            throw new IllegalArgumentException("Mã người bán (sellerId) không được để trống!");
        }
        if (startPrice <= 0) {
            throw new IllegalArgumentException("Giá khởi điểm phải lớn hơn 0!");
        }
        if (stepPrice <= 0) {
            throw new IllegalArgumentException("Bước giá phải lớn hơn 0!");
        }

        // BƯỚC 2: KIỂM TRA THỜI GIAN
        if (startTime == null || endTime == null) {
            throw new IllegalArgumentException("Thời gian bắt đầu và kết thúc không được để trống!");
        }
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("Thời gian kết thúc phải diễn ra sau thời gian bắt đầu!");
        }

        // BƯỚC 3: KIỂM TRA NGHIỆP VỤ LIÊN QUAN ĐẾN SẢN PHẨM
        Item item = itemDao.findById(itemId);
        if (item == null) {
            throw new IllegalArgumentException("Sản phẩm có ID " + itemId + " không tồn tại trên hệ thống!");
        }

        // Đảm bảo chỉ chính chủ mới được tạo phiên đấu giá
        if (!item.getSellerId().equals(sellerId)) {
            throw new IllegalArgumentException("Bạn không phải là chủ sở hữu của sản phẩm này để tạo phiên đấu giá!");
        }
        // BƯỚC 4: KHỞI TẠO ĐỐI TƯỢNG VÀ LƯU XUỐNG DATABASE
        Auction auction = new Auction();
        auction.setItemId(itemId);
        auction.setSellerId(sellerId);
        auction.setCurrentPrice(startPrice);    // Ban đầu giá hiện tại = giá khởi điểm
        auction.setStepPrice(stepPrice);
        auction.setStartTime(startTime);
        auction.setEndTime(endTime);
        auction.setCurrentWinnerId(null);       // Mới tạo thì chưa có ai thắng
        auction.setStatus(AuctionStatus.OPEN);  // Trạng thái ban đầu luôn luôn là OPEN

        // Gọi DAO để INSERT bản ghi vào SQLite
        // (Trong AuctionDaoImpl, câu lệnh ps.getGeneratedKeys() sẽ tự gán ID mới vào auction)
        auctionDao.insert(auction);

        return auction;
    }
    // PHẦN 2: CÁC HÀM CHUYỂN TRẠNG THÁI PHIÊN ĐẤU GIÁ
    /**
     * 1. Kích hoạt mở phiên: OPEN -> RUNNING
     */
    public void startAuction(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        // Chỉ cho phép bắt đầu khi phiên đang ở trạng thái OPEN
        if (auction.getStatus() != AuctionStatus.OPEN) {
            throw new IllegalStateException("Chỉ phiên đang ở trạng thái OPEN mới có thể bắt đầu!");
        }
        auction.setStatus(AuctionStatus.RUNNING);
        auctionDao.update(auction);
    }
    /**
     * 2. Kết thúc phiên (hết giờ hoặc đóng phiên): RUNNING -> FINISHED
     */
    public void endAuction(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        // Chỉ cho phép kết thúc khi phiên đang RUNNING
        if (auction.getStatus() != AuctionStatus.RUNNING) {
            throw new IllegalStateException("Chỉ phiên đang diễn ra (RUNNING) mới có thể kết thúc!");
        }
        auction.setStatus(AuctionStatus.FINISHED);
        auctionDao.update(auction);
    }
    /**
     * 3. Hủy phiên đấu giá: -> CANCELED
     */
    public void cancelAuction(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        // Không cho phép hủy phiên đã kết thúc hoặc đã trả tiền xong
        if (auction.getStatus() == AuctionStatus.FINISHED || auction.getStatus() == AuctionStatus.PAID) {
            throw new IllegalStateException("Không thể hủy phiên đấu giá đã kết thúc hoặc đã thanh toán!");
        }
        auction.setStatus(AuctionStatus.CANCELED);
        auctionDao.update(auction);
    }
    /**
     * 4. Xác nhận thanh toán thành công: FINISHED -> PAID
     */
    public void markAsPaid(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);

        // Chỉ cho phép thanh toán khi phiên đã FINISHED và có người thắng
        if (auction.getStatus() != AuctionStatus.FINISHED) {
            throw new IllegalStateException("Chỉ phiên đã kết thúc (FINISHED) mới có thể chuyển sang PAID!");
        }
        if (auction.getCurrentWinnerId() == null) {
            throw new IllegalStateException("Phiên đấu giá này không có người thắng cuộc để thanh toán!");
        }
        auction.setStatus(AuctionStatus.PAID);
        auctionDao.update(auction);
    }
    /**
     * Hàm phụ trợ (Helper method): Tìm phiên theo ID, nếu null thì ném lỗi ngay
     */
    private Auction getAuctionOrThrow(String auctionId) throws DataAccessException {
        if (auctionId == null || auctionId.isBlank()) {
            throw new IllegalArgumentException("Mã phiên đấu giá (auctionId) không được để trống!");
        }
        Auction auction = auctionDao.findById(auctionId);
        if (auction == null) {
            throw new IllegalArgumentException("Không tìm thấy phiên đấu giá với ID: " + auctionId);
        }
        return auction;
    }
    // PHẦN 3: CÁC HÀM TRUY VẤN DỮ LIỆU (GET / QUERY)
    /**
     * Lấy chi tiết một phiên đấu giá
     */
    public Auction getAuctionById(String auctionId) throws DataAccessException {
        return getAuctionOrThrow(auctionId);
    }
    /**
     * Lấy toàn bộ danh sách phiên đấu giá
     */
    public List<Auction> getAllAuctions() throws DataAccessException {
        return auctionDao.findAll();
    }
    /**
     * Lấy danh sách các phiên đang mở đấu giá (RUNNING)
     */
    public List<Auction> getRunningAuctions() throws DataAccessException {
        return auctionDao.findByStatus(AuctionStatus.RUNNING);
    }
    // PHẦN 4: TỰ ĐỘNG ĐÓNG CÁC PHIÊN ĐÃ HẾT GIỜ
    /**
     * Quét và tự động chuyển trạng thái FINISHED cho các phiên quá hạn endTime
     */
    public void autoCloseExpiredAuctions() throws DataAccessException {
        List<Auction> runningAuctions = auctionDao.findByStatus(AuctionStatus.RUNNING);
        LocalDateTime now = LocalDateTime.now();

        for (Auction auction : runningAuctions) {
            if (now.isAfter(auction.getEndTime())) {
                auction.setStatus(AuctionStatus.FINISHED);
                auctionDao.update(auction);
            }
        }
    }
}
