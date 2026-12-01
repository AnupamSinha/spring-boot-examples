-- Returns tasks whose lease has expired to the FRONT of their ready queue (RPUSH, because workers
-- pop from the right). The attempt counter is kept.
--
-- KEYS[1] deadlines zset, KEYS[2] processing list, KEYS[3] priority hash
-- KEYS[4] ready HIGH, KEYS[5] ready NORMAL, KEYS[6] ready LOW
--
-- ARGV[1] current time in ms
--
-- Returns the ids that were reclaimed.
local ids = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
local reclaimed = {}
for _, id in ipairs(ids) do
  redis.call('ZREM', KEYS[1], id)
  redis.call('LREM', KEYS[2], 1, id)
  local slot = redis.call('HGET', KEYS[3], id)
  if slot then
    redis.call('RPUSH', KEYS[3 + tonumber(slot)], id)
    reclaimed[#reclaimed + 1] = id
  end
end
return reclaimed
