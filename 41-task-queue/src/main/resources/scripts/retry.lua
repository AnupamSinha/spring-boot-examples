-- Ends a lease and schedules the task to become ready again. The task data and attempt counter stay.
--
-- KEYS[1] processing list, KEYS[2] deadlines zset, KEYS[3] delayed zset
--
-- ARGV[1] task id
-- ARGV[2] time the task becomes ready, in ms
--
-- Returns 1 if rescheduled, 0 if the task was not in the processing list.
if redis.call('LREM', KEYS[1], 1, ARGV[1]) == 0 then
  return 0
end
redis.call('ZREM', KEYS[2], ARGV[1])
redis.call('ZADD', KEYS[3], ARGV[2], ARGV[1])
return 1
