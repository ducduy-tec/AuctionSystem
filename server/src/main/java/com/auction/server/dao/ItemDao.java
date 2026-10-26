package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.item.Item;
import java.util.List;

public interface ItemDao {

    void insert(Item item) throws DataAccessException;

    Item findById(int id) throws DataAccessException;

    List<Item> findAll() throws DataAccessException;

    List<Item> findBySellerId(int sellerId) throws DataAccessException;

    void update(Item item) throws DataAccessException;

    void delete(int id) throws DataAccessException;
}
