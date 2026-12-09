package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;

import java.util.List;

public interface AuctionDao {

    void insert(Auction auction) throws DataAccessException;

    Auction findById(String id) throws DataAccessException;

    List<Auction> findAll() throws DataAccessException;

    List<Auction> findByStatus(AuctionStatus status) throws DataAccessException;

    void update(Auction auction) throws DataAccessException;

    void delete(String id) throws DataAccessException;
}
