package com.searchahead.service;

import com.searchahead.model.SearchQuery;
import com.searchahead.repository.SearchQueryRepository;
import com.searchahead.trie.QueryMetrics;
import com.searchahead.trie.Trie;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Owns the in-memory trie and mediates every interaction with it:
 *   - hydrates the trie from Postgres at startup,
 *   - applies live search events,
 *   - decorates raw prefix matches with their stats for the API layer.
 */
@Service
public class SuggestionService {

    public final Trie index;
    private final SearchQueryRepository repository;
    private final TrendingScorer scorer;
    private final AsyncWriteBuffer writeBuffer;

    public SuggestionService(Trie index, SearchQueryRepository repository,
                             TrendingScorer scorer, AsyncWriteBuffer writeBuffer) {
        this.index = index;
        this.repository = repository;
        this.scorer = scorer;
        this.writeBuffer = writeBuffer;
    }

    // ----- ranking helpers -------------------------------------------------

    /** Pure historical popularity — drives the "basic" ordering. */
    private double popularityScore(String query) {
        QueryMetrics m = index.statsByQuery.get(query);
        return m == null ? 0.0 : (double) m.lifetimeHits;
    }

    /** Recency-blended score — drives the "trending" ordering. */
    private double recencyScore(String query) {
        QueryMetrics m = index.statsByQuery.get(query);
        return m == null ? 0.0 : scorer.blendedScore(m);
    }

    private Comparator<String> byPopularity() {
        return Comparator.comparingDouble(this::popularityScore).reversed();
    }

    private Comparator<String> byTrending() {
        return Comparator.comparingDouble(this::recencyScore).reversed();
    }

    // ----- lifecycle / writes ---------------------------------------------

    @PostConstruct
    public void hydrateFromDatabase() {
        System.out.println("Loading from DB...");
        for (SearchQuery row : repository.findAll()) {
            QueryMetrics metrics = new QueryMetrics(row.getLifetimeCount(), row.getRecentCount(), row.getLastSearchedAt());
            index.insert(row.getText(), metrics, byPopularity(), byTrending());
        }
    }

    public void recordSearch(String query) {
        Instant now = Instant.now();
        QueryMetrics metrics = index.statsByQuery.computeIfAbsent(query, k -> new QueryMetrics(0, 0, now));
        metrics.lifetimeHits++;
        metrics.recencyScore = scorer.decayRecency(metrics, now) + 1;
        metrics.lastSeenAt = now;
        index.insert(query, metrics, byPopularity(), byTrending());
        writeBuffer.record(query);
    }

    // ----- reads -----------------------------------------------------------

    public List<Map<String, Object>> describe(List<String> queries, String mode) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String query : queries) {
            QueryMetrics m = index.statsByQuery.get(query);
            Map<String, Object> row = new HashMap<>();
            row.put("query", query);
            if (m != null) {
                row.put("totalCount", m.lifetimeHits);
                row.put("trendingScore", scorer.blendedScore(m));
            }
            rows.add(row);
        }
        Comparator<Map<String, Object>> order = "basic".equals(mode)
                ? Comparator.comparingLong((Map<String, Object> r) -> (Long) r.get("totalCount")).reversed()
                : Comparator.comparingDouble((Map<String, Object> r) -> (Double) r.get("trendingScore")).reversed();
        rows.sort(order);
        return rows;
    }
}
