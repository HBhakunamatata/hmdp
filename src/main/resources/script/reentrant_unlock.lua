local key = KEYS[1]
local threadId = ARGV[1]
local expiryTime = ARGV[2]

if (redis.call('hexists', key, threadId) == 0) then
    return nil;
end;
local counter = redis.call('hincrby', key, threadId, -1);
if (counter > 0) then
    redis.call('pexpire', key, expiryTime);
    return 0;
else
    redis.call('del', key);
    return 1;
end;