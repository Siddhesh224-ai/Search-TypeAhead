package com.searchahead.controller;

import com.searchahead.cache.ConsistentHashRouter;
import com.searchahead.cache.RedisShardClient;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Read-only window onto the hash ring: given a prefix, report which shard owns
 * its cache key and whether that key is currently warm.
 */
@RestController
@RequestMapping("/api/cache")
public class CacheDiagnosticsController {

    private final ConsistentHashRouter router;
    private final RedisShardClient shards;

    public CacheDiagnosticsController(ConsistentHashRouter router, RedisShardClient shards) {
        this.router = router;
        this.shards = shards;
    }

    @GetMapping("/debug")
    public Map<String, Object> debug(@RequestParam("prefix") String prefix) {
        String cacheKey = "suggest:trending:" + prefix.toLowerCase();
        String owner = router.resolveNode(cacheKey);
        String cached = owner != null ? shards.read(owner, cacheKey) : null;

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("prefix", prefix);
        report.put("cacheKey", cacheKey);
        report.put("hash", router.hashOf(cacheKey));
        report.put("assignedNode", owner);
        if (cached == null) {
            report.put("status", "MISS");
        } else {
            report.put("status", "HIT");
            report.put("ttlRemainingSeconds", shards.ttlOf(owner, cacheKey));
        }
        return report;
    }
}
