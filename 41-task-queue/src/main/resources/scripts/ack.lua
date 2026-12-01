-- Ends a lease successfully and deletes the task. Does nothing if the task is not in the processing
-- list (for example the lease expired and the reaper already returned it to a ready queue).
--
-- KEYS[1] processing list, KEYS[2] deadlines zset
-- KEYS[3] tasks hash, KEYS[4] priority hash, KEYS[5] attempts hash
--
-- ARGV[1] task id
--
-- Returns 1 if the lease was ended, 0 otherwise.
if redis.call('LREM', KEYS[1], 1, ARGV[1]) == 0 then
  return 0
end
redis.call('ZREM', KEYS[2], ARGV[1])
redis.call('HDEL', KEYS[3], ARGV[1])
redis.call('HDEL', KEYS[4], ARGV[1])
redis.call('HDEL', KEYS[5], ARGV[1])
return 1
