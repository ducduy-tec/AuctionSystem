package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;

public interface AuctionDao {

    void insert(Auction auction) throws DataAccessException;

    Auction findById(String id) throws DataAccessException;

    default Auction findById(Connection connection, String id) throws DataAccessException {
        return findById(id);
    }

    List<Auction> findAll() throws DataAccessException;

    List<Auction> findByStatus(AuctionStatus status) throws DataAccessException;

    void update(Auction auction) throws DataAccessException;

    void startDueAuctions(LocalDateTime now);

    default void update(Connection connection, Auction auction) throws DataAccessException {
        update(auction);
    }

    void delete(String id, String itemIdToDeleteIfUnused) throws DataAccessException;
}
