package com.searchahead.trie;

import java.time.Instant;

/** Mutable per-query counters tracked live inside the trie. */
public class QueryMetrics {
    public long lifetimeHits;
    public double recencyScore;
    public Instant lastSeenAt;

    public QueryMetrics(long lifetimeHits, double recencyScore, Instant lastSeenAt) {
        this.lifetimeHits = lifetimeHits;
        this.recencyScore = recencyScore;
        this.lastSeenAt = lastSeenAt;
    }
}
