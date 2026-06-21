package com.searchahead.cache;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Pooled, best-effort accessor for the Redis shards. A missing shard or a
 * connection error collapses to the supplied fallback rather than throwing,
 * so a flaky cache can never take down the read path.
 */
@Component
public class RedisShardClient {

    private final Map<String, JedisPool> poolsByShard = new ConcurrentHashMap<>();

    @Value("${app.redis.nodes}")
    private String redisNodes;

    @PostConstruct
    void openPools() {
        for (String entry : redisNodes.split(",")) {
            String[] hostPort = entry.split(":");
            poolsByShard.put(entry.trim(), new JedisPool(hostPort[0], Integer.parseInt(hostPort[1])));
        }
    }

    public String read(String shard, String key) {
        return onShard(shard, jedis -> jedis.get(key), null);
    }

    public void cache(String shard, String key, int ttlSeconds, String value) {
        onShard(shard, jedis -> {
            jedis.setex(key, ttlSeconds, value);
            return null;
        }, null);
    }

    public Long ttlOf(String shard, String key) {
        return onShard(shard, jedis -> jedis.ttl(key), null);
    }

    /** Borrow a connection for {@code shard}, run {@code work}, or yield {@code fallback}. */
    private <T> T onShard(String shard, Function<Jedis, T> work, T fallback) {
        JedisPool pool = poolsByShard.get(shard);
        if (pool == null) {
            return fallback;
        }
        try (Jedis jedis = pool.getResource()) {
            return work.apply(jedis);
        } catch (Exception e) {
            return fallback;
        }
    }
}
