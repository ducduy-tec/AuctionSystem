package com.auction.server.websocket;

import com.auction.common.model.user.User;
import com.auction.common.protocol.ErrorCode;
import com.auction.server.service.RequestException;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class ClientSession {
    final Set<String> subscriptions = ConcurrentHashMap.newKeySet();
    private User user;

    void setUser(User user) {
        this.user = user;
    }

    User requireRole(String role) {
        if (user == null || !role.equals(user.getRole())) {
            throw new RequestException(ErrorCode.UNAUTHORIZED, "Tài khoản không có quyền thực hiện thao tác.");
        }
        return user;
    }
}
