-- PostgreSQL 17: uuid_extract_version() and uuid_extract_timestamp().
-- In 17 the documented timestamp extraction is for version 1 UUIDs; other versions return NULL.

SELECT uuid_extract_version(gen_random_uuid())   AS random_version,   -- 4
       uuid_extract_timestamp(gen_random_uuid()) AS random_timestamp; -- NULL

SELECT uuid_extract_version('C232AB00-9414-11EC-B3C8-9F6BDECED846'::uuid)   AS v1_version,  -- 1
       uuid_extract_timestamp('C232AB00-9414-11EC-B3C8-9F6BDECED846'::uuid) AS v1_timestamp;
