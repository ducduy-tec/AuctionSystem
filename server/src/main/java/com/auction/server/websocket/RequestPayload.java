package com.auction.server.websocket;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

final class RequestPayload {
    private RequestPayload() {}

    static String auctionId(JsonElement data) {
        return requireId(requireObject(data), "auctionId");
    }

    static String requireId(JsonObject data, String field) {
        String id = requireString(data, field);
        if (!id.matches("[1-9][0-9]{0,18}")) {
            throw new IllegalArgumentException(field + " phải là mã hợp lệ.");
        }
        return id;
    }

    static JsonObject requireObject(JsonElement data) {
        if (data == null || !data.isJsonObject()) {
            throw new IllegalArgumentException("payload phải là một đối tượng JSON.");
        }
        return data.getAsJsonObject();
    }

    static String requireString(JsonObject object, String name) {
        return requireString(object, name, false);
    }

    static String requireString(JsonObject object, String name, boolean allowBlank) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isEmpty() || (!allowBlank && value.getAsString().isBlank())) {
            throw new IllegalArgumentException(name + " phải là chuỗi có nội dung.");
        }
        return value.getAsString();
    }

    static LocalDateTime timestamp(JsonObject data, String key) {
        JsonElement value = data.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Thiếu thời gian " + key);
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(value.getAsLong()), ZoneId.systemDefault());
    }
}
