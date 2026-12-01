-- Stores a task and puts it in a ready queue or the delayed set. Optionally dedupes by idempotency key.
--
-- KEYS[1] idempotency key (unused when ARGV[6] is empty)
-- KEYS[2] tasks hash        id -> task JSON
-- KEYS[3] priority hash     id -> 1 (HIGH), 2 (NORMAL), 3 (LOW)
-- KEYS[4] delayed zset      score = run time in ms
-- KEYS[5] ready HIGH list, KEYS[6] ready NORMAL list, KEYS[7] ready LOW list
--
-- ARGV[1] task id
-- ARGV[2] task JSON
-- ARGV[3] priority slot (1..3)
-- ARGV[4] run time in ms, or '' for "now"
-- ARGV[5] current time in ms
-- ARGV[6] idempotency TTL in ms, or '' for no idempotency check
--
-- Returns {1, id} for a new task, {0, existingId} for a duplicate.
if ARGV[6] ~= '' then
  local ok = redis.call('SET', KEYS[1], ARGV[1], 'NX', 'PX', ARGV[6])
  if not ok then
    return {0, redis.call('GET', KEYS[1])}
  end
end
redis.call('HSET', KEYS[2], ARGV[1], ARGV[2])
redis.call('HSET', KEYS[3], ARGV[1], ARGV[3])
if ARGV[4] ~= '' and tonumber(ARGV[4]) > tonumber(ARGV[5]) then
  redis.call('ZADD', KEYS[4], ARGV[4], ARGV[1])
else
  redis.call('LPUSH', KEYS[4 + tonumber(ARGV[3])], ARGV[1])
end
return {1, ARGV[1]}
