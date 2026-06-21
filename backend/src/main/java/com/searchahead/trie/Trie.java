package com.searchahead.trie;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prefix index. Every node along a query's path caches that subtree's current
 * top-10, which makes a lookup O(prefix length) and independent of corpus size.
 */
@Component
public class Trie {

    public final Map<String, QueryMetrics> statsByQuery = new ConcurrentHashMap<>();
    private final TrieNode root = new TrieNode();

    public void insert(String query, QueryMetrics metrics,
                       Comparator<String> byPopularity, Comparator<String> byTrending) {
        statsByQuery.put(query, metrics);
        String normalized = query.toLowerCase();
        TrieNode node = root;
        for (int i = 0; i < normalized.length(); i++) {
            node = node.children.computeIfAbsent(normalized.charAt(i), c -> new TrieNode());
            node.refreshLeaders(query, byPopularity, byTrending);
        }
    }

    public List<String> getTopForPrefix(String prefix, String mode) {
        String normalized = prefix.toLowerCase();
        TrieNode node = root;
        for (int i = 0; i < normalized.length(); i++) {
            node = node.children.get(normalized.charAt(i));
            if (node == null) {
                return Collections.emptyList();
            }
        }
        return "basic".equals(mode) ? node.leadersByPopularity : node.leadersByTrending;
    }
}
