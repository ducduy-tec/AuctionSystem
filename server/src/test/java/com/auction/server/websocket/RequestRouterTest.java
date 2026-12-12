package com.auction.server.websocket;

import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.protocol.*;
import com.auction.server.service.AuctionLockManager;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RequestRouterTest {
    private final Gson gson = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private final ClientSession session = new ClientSession();
    private final RequestRouter router = new RequestRouter(gson, new AuctionLockManager(),
            new AccountController(null), new ItemController(null, null, gson), null, null);

    private Message dispatch(String wire) {
        var replies = new ArrayList<String>();
        router.dispatch(session, wire, replies::add);
        assertEquals(1, replies.size());
        Message reply = gson.fromJson(replies.getFirst(), Message.class);
        assertEquals("RESPONSE", reply.kind);
        return reply;
    }

    private Message request(Action action) {
        Message message = new Message();
        message.kind = "REQUEST";
        message.id = "request-42";
        message.action = action;
        message.payload = new JsonObject();
        Message response = dispatch(gson.toJson(message));
        assertEquals(message.id, response.id);
        assertEquals(action, response.action);
        return response;
    }

    @Test
    void pingReturnsOneCorrelatedJsonResponse() {
        var reply = request(Action.PING);
        assertEquals("OK", reply.status);
        assertEquals(new JsonObject(), reply.payload);
        assertNull(reply.error);
    }

    @Test
    void malformedAndIncompleteMessagesReturnValidationErrors() {
        for (String text : List.of("{", "[]", "null", "{}",
                "{\"id\":\"a\",\"kind\":\"EVENT\",\"action\":\"PING\"}",
                "{\"id\":\"a\",\"kind\":\"REQUEST\",\"action\":\"UNKNOWN\"}")) {
            Message reply = dispatch(text);
            assertEquals("ERROR", reply.status);
            assertEquals(ErrorCode.VALIDATION_ERROR, reply.error.code);
        }
    }

    @Test
    void roleChecksRunBeforeItemCreationAndAdminListing() {
        session.setUser(new Bidder());
        assertEquals(ErrorCode.UNAUTHORIZED, request(Action.CREATE_ITEM).error.code);
        session.setUser(new Seller());
        assertEquals(ErrorCode.UNAUTHORIZED, request(Action.LIST_USERS).error.code);
        assertEquals("OK", request(Action.LOGOUT).status);
        assertEquals(ErrorCode.UNAUTHORIZED, request(Action.CREATE_ITEM).error.code);
    }
}
