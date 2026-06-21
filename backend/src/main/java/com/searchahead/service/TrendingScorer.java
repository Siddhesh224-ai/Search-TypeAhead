package com.searchahead.service;

import com.searchahead.trie.QueryMetrics;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Computes the trending score: a log-damped historical term blended with an
 * exponentially time-decayed recency term whose half-life is configurable.
 */
@Service
public class TrendingScorer {

    @Value("${app.trending.half-life-hours}")
    private double halfLifeHours;

    @Value("${app.trending.weight-hist}")
    private double weightHistorical;

    @Value("${app.trending.weight-recent}")
    private double weightRecent;

    /** Ages the stored recency term forward to {@code now}. */
    public double decayRecency(QueryMetrics metrics, Instant now) {
        if (metrics.lastSeenAt == null) {
            return metrics.recencyScore;
        }
        double lambda = Math.log(2) / halfLifeHours;
        double elapsedHours = Duration.between(metrics.lastSeenAt, now).toMillis() / 3600000.0;
        return metrics.recencyScore * Math.exp(-lambda * elapsedHours);
    }

    public double blendedScore(QueryMetrics metrics) {
        return weightHistorical * Math.log10(1 + metrics.lifetimeHits)
                + weightRecent * metrics.recencyScore;
    }
}
