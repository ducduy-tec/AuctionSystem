package com.auction.server.controller;

import com.auction.common.protocol.ErrorCode;

public class RequestFailure extends RuntimeException {
    public final ErrorCode code;

    public RequestFailure(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }
}
