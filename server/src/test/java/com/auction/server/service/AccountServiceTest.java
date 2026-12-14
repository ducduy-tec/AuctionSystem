package com.auction.server.service;

import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.server.dao.UserDao;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AccountServiceTest {
    private static final String USERNAME = "lan";
    private static final String PASSWORD = "test-password";

    private final UserDao users = new InMemoryUserDao();
    private final AccountService service = new AccountService(users);

    @Test
    void registersBidderWithDefaultsAndStoresHashedPassword() {
        User registered = service.register(USERNAME, PASSWORD, null, null, null);

        User saved = users.findByUsername(USERNAME);
        assertInstanceOf(Bidder.class, saved);
        assertNotNull(saved.getId());
        assertEquals(registered.getId(), saved.getId());
        assertEquals(USERNAME, saved.getFullName());
        assertEquals(USERNAME + "@auction.local", saved.getEmail());
        assertNotNull(saved.getPasswordHash());
        assertNotEquals(PASSWORD, saved.getPasswordHash());
    }

    @Test
    void authenticatesWithCorrectPasswordAndReturnsRegisteredSeller() {
        User registered = service.register(USERNAME, PASSWORD, "seller", "Lan Nguyen", "lan@example.com");

        User authenticated = service.authenticate(USERNAME, PASSWORD);

        assertInstanceOf(Seller.class, authenticated);
        assertEquals(registered.getId(), authenticated.getId());
        assertEquals(USERNAME, authenticated.getUsername());
        assertEquals("Lan Nguyen", authenticated.getFullName());
        assertEquals("lan@example.com", authenticated.getEmail());
    }

    @Test
    void rejectsIncorrectPasswordAndUnknownUsername() {
        service.register(USERNAME, PASSWORD, null, null, null);

        assertNull(service.authenticate(USERNAME, "wrong-password"));
        assertNull(service.authenticate("unknown-user", PASSWORD));
    }

    @Test
    void rejectsMissingLoginCredentials() {
        assertThrows(IllegalArgumentException.class, () -> service.authenticate(null, PASSWORD));
        assertThrows(IllegalArgumentException.class, () -> service.authenticate(USERNAME, null));
    }

    @Test
    void rejectsDuplicateUsernameAndPreservesOriginalAccount() {
        User registered = service.register(USERNAME, PASSWORD, null, null, null);

        assertThrows(IllegalArgumentException.class,
                () -> service.register(USERNAME, "other-password", "seller", null, null));

        assertEquals(1, users.findAll().size());
        assertEquals(registered.getId(), service.authenticate(USERNAME, PASSWORD).getId());
        assertNull(service.authenticate(USERNAME, "other-password"));
    }

    @Test
    void rejectsBlankRegistrationCredentialsWithoutSavingUser() {
        assertThrows(IllegalArgumentException.class, () -> service.register(" ", PASSWORD, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> service.register(USERNAME, " ", null, null, null));
        assertTrue(users.findAll().isEmpty());
    }

    private static final class InMemoryUserDao implements UserDao {
        private final Map<String, User> users = new HashMap<>();

        @Override
        public void insert(User user) {
            users.put(user.getId(), user);
        }

        @Override
        public User findById(String id) {
            return users.get(id);
        }

        @Override
        public User findByUsername(String username) {
            return users.values().stream().filter(user -> user.getUsername().equals(username))
                    .findFirst().orElse(null);
        }

        @Override
        public List<User> findAll() {
            return List.copyOf(users.values());
        }

        @Override
        public void update(User user) {
            users.put(user.getId(), user);
        }

        @Override
        public void delete(String id) {
            users.remove(id);
        }
    }
}
