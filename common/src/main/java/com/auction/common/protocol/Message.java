package com.auction.common.protocol;

import com.google.gson.JsonElement;

public class Message {
    public String type;
    public String id;
    public Action action;
    public EventType event;
    public Boolean ok;
    public JsonElement payload;
    public ErrorInfo error;
}
