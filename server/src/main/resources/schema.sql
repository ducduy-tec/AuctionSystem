CREATE TABLE IF NOT EXISTS users (
                                     id       INTEGER PRIMARY KEY AUTOINCREMENT,
                                     username TEXT NOT NULL UNIQUE,
                                     password TEXT NOT NULL,
                                     email    TEXT,
                                     role     TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS items (
                                     id             INTEGER PRIMARY KEY AUTOINCREMENT,
                                     seller_id      INTEGER NOT NULL,
                                     type           TEXT NOT NULL,
                                     name           TEXT NOT NULL,
                                     description    TEXT,
                                     starting_price REAL NOT NULL,
                                     extra_info     TEXT,
                                     FOREIGN KEY (seller_id) REFERENCES users (id)
    );

CREATE TABLE IF NOT EXISTS auctions (
                                        id            INTEGER PRIMARY KEY AUTOINCREMENT,
                                        item_id       INTEGER NOT NULL,
                                        start_time    TEXT NOT NULL,
                                        end_time      TEXT NOT NULL,
                                        current_price REAL NOT NULL,
                                        leader_id     INTEGER,
                                        status        TEXT NOT NULL,
                                        FOREIGN KEY (item_id) REFERENCES items (id),
    FOREIGN KEY (leader_id) REFERENCES users (id)
    );

CREATE TABLE IF NOT EXISTS bids (
                                    id         INTEGER PRIMARY KEY AUTOINCREMENT,
                                    auction_id INTEGER NOT NULL,
                                    bidder_id  INTEGER NOT NULL,
                                    amount     REAL NOT NULL,
                                    bid_time   TEXT NOT NULL,
                                    FOREIGN KEY (auction_id) REFERENCES auctions (id),
    FOREIGN KEY (bidder_id) REFERENCES users (id)
    );