package com.auction.common.protocol;

public class ErrorInfo {
    public ErrorCode code;
    public String message;

    public ErrorInfo() {}

    public ErrorInfo(ErrorCode code, String message) {
        this.code = code;
        this.message = message;
    }
}
