package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.BidTransaction;

import java.sql.Connection;
import java.util.List;

public interface BidDao {

    void insert(BidTransaction bid) throws DataAccessException;

    default void insert(Connection connection, BidTransaction bid) throws DataAccessException {
        insert(bid);
    }

    List<BidTransaction> findByAuctionId(String auctionId) throws DataAccessException;

    default List<BidTransaction> findByAuctionId(Connection connection, String auctionId)
            throws DataAccessException {
        return findByAuctionId(auctionId);
    }

    List<BidTransaction> findByBidderId(String bidderId) throws DataAccessException;
}
