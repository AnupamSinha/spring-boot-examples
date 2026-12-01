-- Run on the SOURCE. Creating a publication does not start replication, it only defines what can be sent.
-- An explicit table list is used instead of FOR ALL TABLES (which also needs superuser and would pick up
-- tables nobody meant to migrate). All four operations are published (the default): leaving TRUNCATE
-- out would let the target silently diverge if the application ever truncates a table.
CREATE PUBLICATION pub_migrate
    FOR TABLE public.users, public.products, public.orders, public.order_items
    WITH (publish = 'insert, update, delete, truncate');
