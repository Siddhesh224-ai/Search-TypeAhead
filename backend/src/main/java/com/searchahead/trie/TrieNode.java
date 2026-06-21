package com.searchahead.trie;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A single trie node. It keeps two precomputed leaderboards for the subtree
 * rooted here — one ordered by raw popularity, one by trending score — so that
 * either ranking mode is answered with no sorting at query time. Maintaining
 * both is what keeps "basic" a genuine top-by-count list rather than a re-sort
 * of the trending list.
 */
public class TrieNode {

    public final Map<Character, TrieNode> children = new ConcurrentHashMap<>();

    public final List<String> leadersByPopularity = new CopyOnWriteArrayList<>();
    public final List<String> leadersByTrending = new CopyOnWriteArrayList<>();

    public void refreshLeaders(String query, Comparator<String> byPopularity, Comparator<String> byTrending) {
        mergeInto(leadersByPopularity, query, byPopularity);
        mergeInto(leadersByTrending, query, byTrending);
    }

    /** Insert (if absent), re-rank, then clamp the board back to its top 10. */
    private void mergeInto(List<String> leaders, String query, Comparator<String> ranking) {
        if (!leaders.contains(query)) {
            leaders.add(query);
        }
        leaders.sort(ranking);
        if (leaders.size() > 10) {
            leaders.remove(10);
        }
    }
}
