-- Moves a dead-lettered task back to its ready queue. The attempt counter was deleted when the task
-- was dead-lettered, so it starts again at zero. ZREM succeeds for only one caller.
--
-- KEYS[1] dead-letter zset, KEYS[2] dead-letter hash
-- KEYS[3] tasks hash, KEYS[4] priority hash
-- KEYS[5] ready HIGH, KEYS[6] ready NORMAL, KEYS[7] ready LOW
--
-- ARGV[1] task id
-- ARGV[2] task JSON
-- ARGV[3] priority slot (1..3)
--
-- Returns 1 if requeued, 0 if there was no such dead letter.
if redis.call('ZREM', KEYS[1], ARGV[1]) == 0 then
  return 0
end
redis.call('HDEL', KEYS[2], ARGV[1])
redis.call('HSET', KEYS[3], ARGV[1], ARGV[2])
redis.call('HSET', KEYS[4], ARGV[1], ARGV[3])
redis.call('LPUSH', KEYS[4 + tonumber(ARGV[3])], ARGV[1])
return 1
