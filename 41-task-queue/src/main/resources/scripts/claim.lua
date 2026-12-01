-- Leases the next task: HIGH first, then NORMAL, then LOW. LMOVE moves the id from the ready list to
-- the processing list; the deadline goes into a zset so the reaper can find expired leases by score.
-- The attempt counter is incremented here, so a claim that never finishes still counts.
--
-- KEYS[1] ready HIGH, KEYS[2] ready NORMAL, KEYS[3] ready LOW
-- KEYS[4] processing list
-- KEYS[5] deadlines zset   score = lease deadline in ms
-- KEYS[6] attempts hash    id -> claim count
-- KEYS[7] tasks hash       id -> task JSON
--
-- ARGV[1] current time in ms
-- ARGV[2] visibility timeout in ms
--
-- Returns {id, taskJson, attempts, deadlineMs}, or an empty table when nothing is ready.
for i = 1, 3 do
  local id = redis.call('LMOVE', KEYS[i], KEYS[4], 'RIGHT', 'LEFT')
  if id then
    local deadline = tonumber(ARGV[1]) + tonumber(ARGV[2])
    local attempts = redis.call('HINCRBY', KEYS[6], id, 1)
    redis.call('ZADD', KEYS[5], deadline, id)
    local json = redis.call('HGET', KEYS[7], id)
    return {id, json or '', attempts, deadline}
  end
end
return {}
