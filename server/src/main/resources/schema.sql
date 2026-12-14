CREATE TABLE IF NOT EXISTS users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    username      TEXT    NOT NULL UNIQUE,
    password_hash TEXT    NOT NULL,
    full_name     TEXT,
    email         TEXT,
    role          TEXT    NOT NULL,
    extra_info    TEXT
);

CREATE TABLE IF NOT EXISTS items (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    seller_id      INTEGER NOT NULL,
    type           TEXT    NOT NULL,
    title          TEXT    NOT NULL,
    description    TEXT,
    starting_price REAL    NOT NULL,
    extra_info     TEXT,
    FOREIGN KEY (seller_id) REFERENCES users (id)
);

CREATE TABLE IF NOT EXISTS auctions (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id            INTEGER NOT NULL,
    seller_id          INTEGER NOT NULL,
    start_time         TEXT    NOT NULL,
    end_time           TEXT    NOT NULL,
    current_price      REAL    NOT NULL,
    step_price         REAL    NOT NULL DEFAULT 0,
    current_winner_id  INTEGER,
    status             TEXT    NOT NULL,
    FOREIGN KEY (item_id)           REFERENCES items (id),
    FOREIGN KEY (seller_id)         REFERENCES users (id),
    FOREIGN KEY (current_winner_id) REFERENCES users (id)
);

CREATE TABLE IF NOT EXISTS bids (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    auction_id INTEGER NOT NULL,
    bidder_id  INTEGER NOT NULL,
    amount     REAL    NOT NULL,
    bid_time   TEXT    NOT NULL,
    FOREIGN KEY (auction_id) REFERENCES auctions (id),
    FOREIGN KEY (bidder_id)  REFERENCES users (id)
);

CREATE TABLE IF NOT EXISTS automatic_bid_records (
    bid_id INTEGER PRIMARY KEY REFERENCES bids (id)
);

CREATE TABLE IF NOT EXISTS auto_bids (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    auction_id    INTEGER NOT NULL,
    bidder_id     INTEGER NOT NULL,
    max_bid       REAL    NOT NULL CHECK (max_bid > 0),
    increment     REAL    NOT NULL CHECK (increment > 0),
    registered_at TEXT    NOT NULL,
    active        INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    UNIQUE (auction_id, bidder_id),
    FOREIGN KEY (auction_id) REFERENCES auctions (id),
    FOREIGN KEY (bidder_id)  REFERENCES users (id)
);

CREATE INDEX IF NOT EXISTS idx_auto_bids_active_auction
    ON auto_bids (auction_id, active, max_bid DESC, registered_at ASC);

CREATE INDEX IF NOT EXISTS idx_bids_auction ON bids (auction_id);

CREATE TABLE IF NOT EXISTS websocket_sessions (
    token_hash TEXT PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at INTEGER NOT NULL
);
