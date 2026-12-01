-- Token bucket with partial grants.
--
-- KEYS[1]  bucket key. Stored as a hash with fields: tokens, ts (ms).
--          Example: rl:{apiKey}:policy:bucket  (the {apiKey} hash tag pins the cluster slot)
--
-- ARGV[1]  capacity        maximum tokens the bucket can hold (integer > 0)
-- ARGV[2]  refillPerSec    tokens added per second (number > 0)
-- ARGV[3]  requested       tokens the caller wants (integer >= 1)
-- ARGV[4]  nowMs           current time in ms, or '' to use the Redis server clock
--
-- Returns a 3-element array:
--   [1] granted       tokens granted, from 0 up to requested
--   [2] remaining     whole tokens left in the bucket after the grant
--   [3] retryAfterMs  0 if anything was granted; otherwise ms until 1 token exists

local capacity  = tonumber(ARGV[1])
local rate      = tonumber(ARGV[2])
local requested = tonumber(ARGV[3])

local now
if ARGV[4] ~= nil and ARGV[4] ~= '' then
  now = tonumber(ARGV[4])
else
  local t = redis.call('TIME')
  now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
end

local state  = redis.call('HMGET', KEYS[1], 'tokens', 'ts')
local tokens = tonumber(state[1])
local ts     = tonumber(state[2])

if tokens == nil or ts == nil then
  -- First use: start with a full bucket.
  tokens = capacity
  ts = now
end

-- Refill for the elapsed time. Guard against a clock that moved backwards.
local elapsedMs = math.max(0, now - ts)
tokens = math.min(capacity, tokens + (elapsedMs * rate / 1000))

local granted = math.min(requested, math.floor(tokens))
tokens = tokens - granted

redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'ts', tostring(math.max(now, ts)))
-- Expire idle buckets after twice the time needed to refill from empty.
redis.call('PEXPIRE', KEYS[1], math.ceil(capacity / rate * 1000) * 2)

local retryAfterMs = 0
if granted == 0 then
  retryAfterMs = math.ceil((1 - tokens) * 1000 / rate)
end

return { granted, math.floor(tokens), retryAfterMs }
