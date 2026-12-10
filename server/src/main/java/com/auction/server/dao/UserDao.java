package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.user.User;

import java.util.List;

public interface UserDao {

    void insert(User user) throws DataAccessException;

    User findById(String id) throws DataAccessException;

    User findByUsername(String username) throws DataAccessException;

    List<User> findAll() throws DataAccessException;

    void update(User user) throws DataAccessException;

    void delete(String id) throws DataAccessException;
}
