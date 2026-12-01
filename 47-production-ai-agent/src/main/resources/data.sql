MERGE INTO orders (id, customer_id, status, total_cents, created_at) KEY (id) VALUES
    (48213, 'alice', 'SHIPPED', 4599, TIMESTAMP '2025-01-10 09:00:00'),
    (48214, 'alice', 'PAID',    1999, TIMESTAMP '2025-01-12 14:30:00'),
    (50001, 'bob',   'PENDING', 12900, TIMESTAMP '2025-01-15 11:15:00');
