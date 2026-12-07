package com.auction.common.protocol;

import com.google.gson.JsonElement;

public class Message {
    public String kind;          // "REQUEST" | "RESPONSE" | "EVENT"
    public String id;            // null với EVENT
    public Action action;        // Dùng cho REQUEST
    public EventType event;      // Dùng cho EVENT
    public String status;        // "OK" | "ERROR" (Dùng cho RESPONSE)
    public JsonElement payload;
    public ErrorInfo error;      // Dùng khi status == "ERROR"
}
