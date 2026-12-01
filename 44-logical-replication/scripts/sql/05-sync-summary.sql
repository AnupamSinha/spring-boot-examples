-- Run on the TARGET. One row: tables in state 'r' and the total number of tables in the subscription.
-- The subscription is complete when total > 0 and ready = total.
SELECT count(*) FILTER (WHERE sr.srsubstate = 'r') AS ready, count(*) AS total
FROM pg_subscription_rel sr
JOIN pg_subscription s ON s.oid = sr.srsubid
WHERE s.subname = 'sub_migrate';
