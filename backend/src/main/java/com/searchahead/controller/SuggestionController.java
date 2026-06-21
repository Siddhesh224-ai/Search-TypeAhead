package com.searchahead.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchahead.cache.ConsistentHashRouter;
import com.searchahead.cache.RedisShardClient;
import com.searchahead.service.SuggestionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Serves prefix suggestions. The Redis ring is consulted first; on a miss we
 * fall back to the in-memory trie and then warm the cache for the next caller.
 */
@RestController
@RequestMapping("/api")
public class SuggestionController {

    private final SuggestionService suggestions;
    private final ConsistentHashRouter router;
    private final RedisShardClient shards;
    private final ObjectMapper json = new ObjectMapper();

    @Value("${app.redis.ttl-seconds}")
    private int ttlSeconds;

    public SuggestionController(SuggestionService suggestions, ConsistentHashRouter router, RedisShardClient shards) {
        this.suggestions = suggestions;
        this.router = router;
        this.shards = shards;
    }

    @GetMapping("/suggest")
    public Map<String, Object> suggest(@RequestParam(value = "q", defaultValue = "") String q,
                                       @RequestParam(value = "mode", defaultValue = "trending") String mode) throws Exception {
        long startedAt = System.currentTimeMillis();

        Map<String, Object> body = new HashMap<>();
        body.put("prefix", q);
        body.put("mode", mode);

        if (q.isEmpty()) {
            body.put("suggestions", List.of());
            body.put("tookMs", 0);
            return body;
        }

        String cacheKey = "suggest:" + mode + ":" + q.toLowerCase();
        String owner = router.resolveNode(cacheKey);

        String cached = owner != null ? shards.read(owner, cacheKey) : null;
        if (cached != null) {
            body.put("source", "cache");
            body.put("suggestions", json.readValue(cached, List.class));
            body.put("tookMs", System.currentTimeMillis() - startedAt);
            return body;
        }

        List<String> matches = suggestions.index.getTopForPrefix(q, mode);
        List<Map<String, Object>> described = suggestions.describe(matches, mode);

        body.put("source", "trie");
        body.put("suggestions", described);
        body.put("tookMs", System.currentTimeMillis() - startedAt);

        if (owner != null) {
            shards.cache(owner, cacheKey, ttlSeconds, json.writeValueAsString(described));
        }
        return body;
    }
}
