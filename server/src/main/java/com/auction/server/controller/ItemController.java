package com.auction.server.controller;

import com.auction.common.model.item.Item;
import com.auction.common.model.user.User;
import com.auction.common.protocol.ErrorCode;
import com.auction.server.service.ItemService;
import com.google.gson.JsonObject;

import static com.auction.server.controller.RequestData.*;

public class ItemController {
    private final ItemService items = new ItemService();

    public JsonObject create(User user, JsonObject payload) {
        if (!"SELLER".equalsIgnoreCase(user.getRole()) && !"ADMIN".equalsIgnoreCase(user.getRole())) {
            throw new RequestFailure(ErrorCode.FORBIDDEN, "Chỉ SELLER mới có quyền tạo sản phẩm");
        }
        Item item = items.create(user.getId(), getString(payload, "type"), getString(payload, "name"),
                getString(payload, "description"), getLong(payload, "startingPrice", 0));
        JsonObject result = new JsonObject();
        result.add("item", gson.toJsonTree(ItemService.describe(item)));
        return result;
    }
}
