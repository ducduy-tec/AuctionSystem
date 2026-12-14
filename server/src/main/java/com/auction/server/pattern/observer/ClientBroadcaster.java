package com.auction.server.pattern.observer;

import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public class ClientBroadcaster implements AuctionSubject {
    private final CopyOnWriteArrayList<AuctionObserver> observers = new CopyOnWriteArrayList<>();

    @Override
    public void subscribe(AuctionObserver observer) {
        observers.addIfAbsent(Objects.requireNonNull(observer, "observer không được null"));
    }

    @Override
    public void unsubscribe(AuctionObserver observer) {
        if (observer != null) {
            observers.remove(observer);
        }
    }

    @Override
    public void notifyBidPlaced(AuctionDTO auction, BidDTO bid) {
        Objects.requireNonNull(auction, "auction không được null");
        Objects.requireNonNull(bid, "bid không được null");

        for (AuctionObserver observer : observers) {
            observer.onBidPlaced(auction, bid);
        }
    }

    public int getObserverCount() {return observers.size();}
}
