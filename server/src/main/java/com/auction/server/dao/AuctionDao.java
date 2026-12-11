package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;

import java.time.LocalDateTime;
import java.util.List;

public interface AuctionDao {

    void insert(Auction auction) throws DataAccessException;

    Auction findById(String id) throws DataAccessException;

    List<Auction> findAll() throws DataAccessException;

    List<Auction> findByStatus(AuctionStatus status) throws DataAccessException;

    List<String> findDueIds(LocalDateTime now, LocalDateTime paymentCutoff);

    void update(Auction auction) throws DataAccessException;
    boolean updateStatus(Auction current, AuctionStatus status) throws DataAccessException;
    void recordBid(Auction current, BidTransaction bid, LocalDateTime endTime) throws DataAccessException;

    void delete(String id) throws DataAccessException;
}
