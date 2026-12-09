package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.AutoBid;

import java.sql.Connection;
import java.util.List;

public interface AutoBidDao {

    void saveOrUpdate(Connection connection, AutoBid autoBid) throws DataAccessException;

    AutoBid findByAuctionAndBidder(Connection connection, String auctionId, String bidderId)
            throws DataAccessException;

    List<AutoBid> findActiveByAuctionId(Connection connection, String auctionId)
            throws DataAccessException;

    void deactivate(Connection connection, String auctionId, String bidderId)
            throws DataAccessException;
}
