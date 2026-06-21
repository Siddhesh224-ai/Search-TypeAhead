package com.searchahead.cache;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Routes cache keys to Redis shards over a SHA-256 hash ring. Each physical
 * shard is scattered across {@link #REPLICAS_PER_NODE} virtual points so that
 * adding or dropping a shard only reshuffles a thin slice of the key space
 * instead of triggering a full cache eviction storm.
 */
@Component
public class ConsistentHashRouter {

    private static final int REPLICAS_PER_NODE = 150;

    private final TreeMap<Long, String> ringSlots = new TreeMap<>();

    @Value("${app.redis.nodes}")
    private String redisNodes;

    @PostConstruct
    void buildRing() {
        Arrays.stream(redisNodes.split(","))
              .map(String::trim)
              .forEach(this::placeReplicas);
    }

    private void placeReplicas(String shardId) {
        IntStream.range(0, REPLICAS_PER_NODE)
                 .forEach(i -> ringSlots.put(digestToLong(shardId + "#" + i), shardId));
    }

    /** Shard that owns {@code key}, found by walking clockwise on the ring. */
    public String resolveNode(String key) {
        if (ringSlots.isEmpty()) {
            return null;
        }
        Map.Entry<Long, String> owner = ringSlots.ceilingEntry(digestToLong(key));
        return owner != null ? owner.getValue() : ringSlots.firstEntry().getValue();
    }

    public long hashOf(String key) {
        return digestToLong(key);
    }

    /** First eight bytes of the SHA-256 digest, read big-endian into a signed long. */
    private long digestToLong(String text) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest(text.getBytes("UTF-8"));
            return ByteBuffer.wrap(digest).getLong();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
