package com.searchahead.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Durable row for one tracked query string. Column names are pinned explicitly
 * so the Java fields can read naturally without drifting the underlying schema.
 */
@Entity
@Table(name = "search_queries")
public class SearchQuery {

    @Id
    @Column(name = "query_text")
    private String text;

    @Column(name = "total_count")
    private long lifetimeCount;

    @Column(name = "recent_count_24h")
    private long recentCount;

    @Column(name = "last_searched_at")
    private Instant lastSearchedAt;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public long getLifetimeCount() { return lifetimeCount; }
    public void setLifetimeCount(long lifetimeCount) { this.lifetimeCount = lifetimeCount; }

    public long getRecentCount() { return recentCount; }
    public void setRecentCount(long recentCount) { this.recentCount = recentCount; }

    public Instant getLastSearchedAt() { return lastSearchedAt; }
    public void setLastSearchedAt(Instant lastSearchedAt) { this.lastSearchedAt = lastSearchedAt; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
