CREATE TABLE IF NOT EXISTS orders (
    id BIGINT PRIMARY KEY,
    description VARCHAR(255) NOT NULL
);
MERGE INTO orders (id, description) KEY (id) VALUES (1, 'first order');
MERGE INTO orders (id, description) KEY (id) VALUES (2, 'second order');
