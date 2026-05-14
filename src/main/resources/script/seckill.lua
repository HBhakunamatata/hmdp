-- voucherId
local voucherId = ARGV[1]
-- userId
local userId = ARGV[2]

-- stock-key
local stockKey = "hmdp:seckill:stock:" .. voucherId
-- payer-key
local payerKey = "hmdp:seckill:payer:" .. voucherId

-- 判断逻辑
-- 查看库存，如果已经耗尽，返回1
local stock = redis.call("get", stockKey)
if (not stock or tonumber(stock) <= 0) then
    return 1
end

-- 查看购买者集合，如果用户id已经存在于购买者集合，返回2
if (redis.call("sismember", payerKey, userId) == 1) then
    return 2
end

redis.call("incrby", stockKey, -1)
redis.call("sadd", payerKey, userId)

return 0