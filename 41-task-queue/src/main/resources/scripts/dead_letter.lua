-- Ends a lease and moves the task to the dead-letter queue.
--
-- KEYS[1] processing list, KEYS[2] deadlines zset
-- KEYS[3] tasks hash, KEYS[4] priority hash, KEYS[5] attempts hash
-- KEYS[6] dead-letter zset   score = failure time in ms
-- KEYS[7] dead-letter hash   id -> dead-letter JSON
--
-- ARGV[1] task id
-- ARGV[2] dead-letter JSON (task, attempts, reason, failedAt)
-- ARGV[3] failure time in ms
--
-- Returns 1 if moved, 0 if the task was not in the processing list.
if redis.call('LREM', KEYS[1], 1, ARGV[1]) == 0 then
  return 0
end
redis.call('ZREM', KEYS[2], ARGV[1])
redis.call('HDEL', KEYS[3], ARGV[1])
redis.call('HDEL', KEYS[4], ARGV[1])
redis.call('HDEL', KEYS[5], ARGV[1])
redis.call('ZADD', KEYS[6], ARGV[3], ARGV[1])
redis.call('HSET', KEYS[7], ARGV[1], ARGV[2])
return 1
