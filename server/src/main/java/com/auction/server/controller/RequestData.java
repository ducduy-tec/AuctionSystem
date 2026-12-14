package com.auction.server.controller;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class RequestData {
    static final Gson gson = new Gson();

    private RequestData() {}

    public static JsonObject asObject(JsonElement el) {
        return (el != null && el.isJsonObject()) ? el.getAsJsonObject() : new JsonObject();
    }

    public static String getString(JsonObject obj, String key) {
        return (obj.has(key) && !obj.get(key).isJsonNull()) ? obj.get(key).getAsString() : null;
    }

    public static long getLong(JsonObject obj, String key, long defaultVal) {
        return (obj.has(key) && !obj.get(key).isJsonNull()) ? obj.get(key).getAsLong() : defaultVal;
    }
}
