-- Run on the TARGET (the new primary) before any application write is allowed on it.
CREATE PUBLICATION pub_rollback
    FOR TABLE public.users, public.products, public.orders, public.order_items
    WITH (publish = 'insert, update, delete, truncate');
