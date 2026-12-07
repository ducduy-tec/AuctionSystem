package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.BidTransaction;

import java.util.List;

public interface BidDao {

    void insert(BidTransaction bid) throws DataAccessException;

    List<BidTransaction> findByAuctionId(String auctionId) throws DataAccessException;

    List<BidTransaction> findByBidderId(String bidderId) throws DataAccessException;
    int countByAuctionId(String auctionId) throws DataAccessException;
}
