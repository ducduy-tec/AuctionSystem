package com.auction.common.model;

public enum AuctionStatus {
    OPEN,       // Phiên mới tạo, chưa tới giờ bắt đầu hoặc chờ duyệt
    RUNNING,    // Đang diễn ra trả giá
    FINISHED,   // Đã hết giờ, tìm được người thắng
    PAID,       // Người thắng đã thanh toán
    CANCELED    // Bị hủy
}