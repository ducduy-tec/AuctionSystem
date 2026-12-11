package com.auction.server.pattern.observer;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;

import com.auction.server.service.AuctionService.PlacedBid;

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
    public void notifyBidPlaced(Auction auction, BidTransaction bid) {
        notifyBidPlaced(auction, new PlacedBid(bid, auction.getEndTime(), false), bid.getBidderId());
    }

    @Override
    public void notifyBidPlaced(Auction auction, PlacedBid placed, String bidderName) {
        Objects.requireNonNull(auction, "auction không được null");
        Objects.requireNonNull(placed.bid(), "bid không được null");

        for (AuctionObserver observer : observers) {
            try {
                observer.onBidPlaced(auction, placed, bidderName);
            } catch (RuntimeException e) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR,
                        "Không thể gửi thông báo cho lượt đặt giá " + placed.bid().getId(), e);
            }
        }
    }

    public int getObserverCount() {return observers.size();}
}
