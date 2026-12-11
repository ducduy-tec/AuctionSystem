package com.auction.server.service;

import com.auction.common.protocol.ErrorCode;

public final class RequestException extends IllegalArgumentException {
    public final ErrorCode code;

    public RequestException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }
}
