-- Moves due delayed tasks to their ready queue. The whole script runs atomically, and ZREM must
-- succeed before a task is pushed, so two schedulers can never promote the same task twice.
--
-- KEYS[1] delayed zset
-- KEYS[2] priority hash
-- KEYS[3] ready HIGH list, KEYS[4] ready NORMAL list, KEYS[5] ready LOW list
--
-- ARGV[1] current time in ms
-- ARGV[2] maximum number of tasks to promote in this call
--
-- Returns the number of tasks promoted.
local ids = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1], 'LIMIT', 0, tonumber(ARGV[2]))
local promoted = 0
for _, id in ipairs(ids) do
  if redis.call('ZREM', KEYS[1], id) == 1 then
    local slot = redis.call('HGET', KEYS[2], id)
    if slot then
      redis.call('LPUSH', KEYS[2 + tonumber(slot)], id)
      promoted = promoted + 1
    end
  end
end
return promoted
