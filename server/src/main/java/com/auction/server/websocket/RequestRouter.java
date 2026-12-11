package com.auction.server.websocket;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.AuthenticationException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.protocol.ErrorCode;
import com.auction.common.protocol.ErrorInfo;
import com.auction.common.protocol.Message;
import com.auction.server.service.AuctionLockManager;
import com.auction.server.service.RequestException;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.util.function.Consumer;

import static com.auction.server.websocket.RequestPayload.*;

final class RequestRouter {
    private static final System.Logger LOGGER = System.getLogger(RequestRouter.class.getName());
    private final Gson gson;
    private final AuctionLockManager locks;
    private final AccountController accounts;
    private final ItemController items;
    private final AuctionController auctions;
    private final BidController bids;

    RequestRouter(Gson gson, AuctionLockManager locks, AccountController accounts, ItemController items,
                  AuctionController auctions, BidController bids) {
        this.gson = gson;
        this.locks = locks;
        this.accounts = accounts;
        this.items = items;
        this.auctions = auctions;
        this.bids = bids;
    }

    void dispatch(ClientSession session, String text, Consumer<String> send) {
        Message response = new Message();
        response.kind = "RESPONSE";
        try {
            JsonObject json = gson.fromJson(text, JsonObject.class);
            if (json == null) {
                throw new IllegalArgumentException("Yêu cầu phải là một đối tượng JSON.");
            }
            response.id = requireString(json, "id");
            Message request = gson.fromJson(json, Message.class);
            response.action = request.action;
            if (!"REQUEST".equals(request.kind) || request.action == null) {
                throw new IllegalArgumentException("Yêu cầu cần kind là REQUEST và action hợp lệ.");
            }

            Consumer<Object> reply = result -> {
                response.payload = gson.toJsonTree(result);
                response.status = "OK";
                send.accept(gson.toJson(response));
            };
            switch (request.action) {
                case PING -> reply.accept(new JsonObject());
                case LOGIN -> reply.accept(accounts.login(session, requireObject(request.payload)));
                case REGISTER -> reply.accept(accounts.register(session, requireObject(request.payload)));
                case LOGOUT -> reply.accept(accounts.logout(session));
                case LIST_USERS -> reply.accept(accounts.list(session));
                case CREATE_ITEM -> reply.accept(items.save(session, request.payload, false));
                case UPDATE_ITEM -> reply.accept(items.save(session, request.payload, true));
                case DELETE_ITEM -> reply.accept(items.delete(session, request.payload));
                case LIST_MY_ITEMS -> reply.accept(items.list(session));
                case LIST_AUCTIONS -> reply.accept(auctions.list());
                case CREATE_AUCTION -> reply.accept(auctions.create(session, request.payload));
                case SET_AUTO_BID, CANCEL_AUTO_BID ->
                        throw new IllegalArgumentException("Máy chủ chưa hỗ trợ thao tác " + request.action + ".");
                case GET_AUCTION, SUBSCRIBE, UNSUBSCRIBE, PLACE_BID, CANCEL_AUCTION, DELETE_AUCTION, PAY_AUCTION ->
                        dispatchRoom(session, request, reply);
                default -> throw new IllegalArgumentException("Action chưa được định tuyến: " + request.action);
            }
            return;
        } catch (JsonParseException e) {
            setError(response, ErrorCode.VALIDATION_ERROR, "Yêu cầu JSON không hợp lệ.");
        } catch (RequestException e) {
            setError(response, e.code, e.getMessage());
        } catch (IllegalArgumentException e) {
            setError(response, ErrorCode.VALIDATION_ERROR, e.getMessage());
        } catch (AuthenticationException e) {
            setError(response, ErrorCode.AUTHENTICATION_FAILED, e.getMessage());
        } catch (InvalidBidException e) {
            setError(response, ErrorCode.INVALID_BID, e.getMessage());
        } catch (AuctionClosedException e) {
            setError(response, ErrorCode.AUCTION_CLOSED, e.getMessage());
        } catch (RuntimeException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Không thể xử lý yêu cầu WebSocket", e);
            setError(response, ErrorCode.SERVER_ERROR, "Máy chủ không thể xử lý yêu cầu.");
        }
        send.accept(gson.toJson(response));
    }

    private void dispatchRoom(ClientSession session, Message request, Consumer<Object> reply) {
        String id = auctionId(request.payload);
        // Keep the response, subscription snapshot and subsequent events ordered for this room.
        try (var guard = locks.acquire(id)) {
            switch (request.action) {
                case GET_AUCTION -> reply.accept(auctions.get(id));
                case SUBSCRIBE -> reply.accept(auctions.subscribe(session, id));
                case UNSUBSCRIBE -> reply.accept(auctions.unsubscribe(session, id));
                case PLACE_BID -> bids.place(session, id, requireObject(request.payload), reply);
                case CANCEL_AUCTION -> reply.accept(auctions.cancel(session, id));
                case DELETE_AUCTION -> reply.accept(auctions.delete(session, id));
                case PAY_AUCTION -> reply.accept(auctions.pay(session, id));
                default -> throw new IllegalStateException("Action không thuộc phòng đấu giá.");
            }
        }
    }

    private static void setError(Message response, ErrorCode code, String message) {
        response.status = "ERROR";
        response.error = new ErrorInfo(code, message);
    }

}
