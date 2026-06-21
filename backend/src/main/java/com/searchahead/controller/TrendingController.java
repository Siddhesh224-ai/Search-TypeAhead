package com.searchahead.controller;

import com.searchahead.service.SuggestionService;
import com.searchahead.service.TrendingScorer;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Exposes the global top-10 trending list. A full scan is costly, so the result
 * is memoised and only recomputed once the cached copy ages past its window.
 */
@RestController
@RequestMapping("/api/trending")
public class TrendingController {

    /** Lifetime of a memoised list before a fresh scan is forced. */
    private static final long REFRESH_AFTER_MS = 30_000;

    private final SuggestionService suggestions;
    private final TrendingScorer scorer;

    /** Last computed list; null until the first request. */
    private final AtomicReference<List<Map<String, Object>>> snapshot = new AtomicReference<>(null);

    /** Epoch-ms of the last full scan. Volatile for cross-thread visibility. */
    private volatile long snapshotTakenAt = 0;

    public TrendingController(SuggestionService suggestions, TrendingScorer scorer) {
        this.suggestions = suggestions;
        this.scorer = scorer;
    }

    @GetMapping
    public List<Map<String, Object>> trending() {
        long now = System.currentTimeMillis();

        List<Map<String, Object>> memoised = snapshot.get();
        boolean stillFresh = memoised != null && (now - snapshotTakenAt) < REFRESH_AFTER_MS;
        if (stillFresh) {
            return memoised;
        }

        // Stale, or the very first call — rescan. If two threads race here the
        // later writer simply wins, which is fine for a best-effort list.
        List<Map<String, Object>> recomputed = scanTopTrending();
        snapshot.set(recomputed);
        snapshotTakenAt = now;
        return recomputed;
    }

    /** One full O(N) pass over every tracked query, keeping the 10 hottest. */
    private List<Map<String, Object>> scanTopTrending() {
        return suggestions.index.statsByQuery.entrySet().stream()
                .map(e -> Map.<String, Object>of(
                        "query", e.getKey(),
                        "trendingScore", scorer.blendedScore(e.getValue())))
                .sorted(Comparator.comparingDouble(
                        (Map<String, Object> m) -> (Double) m.get("trendingScore")).reversed())
                .limit(10)
                .collect(Collectors.toList());
    }
}
