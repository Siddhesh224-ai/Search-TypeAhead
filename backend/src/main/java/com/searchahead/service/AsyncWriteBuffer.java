package com.searchahead.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;

/**
 * Coalesces individual search increments into periodic bulk UPSERTs.
 *
 * The live counter map sits behind an AtomicReference. A flush swaps in a fresh
 * empty map in one atomic move, so whichever thread wins the swap solely owns
 * the detached batch and applies each count exactly once — even if the size
 * trigger and the scheduled tick fire at the same instant.
 */
@Service
public class AsyncWriteBuffer {

    private static final String UPSERT_SQL =
            "INSERT INTO search_queries (query_text, total_count, recent_count_24h, last_searched_at) VALUES (?, ?, ?, ?) " +
            "ON CONFLICT (query_text) DO UPDATE SET total_count = search_queries.total_count + EXCLUDED.total_count, " +
            "recent_count_24h = search_queries.recent_count_24h + EXCLUDED.recent_count_24h, last_searched_at = EXCLUDED.last_searched_at";

    private final AtomicReference<ConcurrentHashMap<String, LongAdder>> pending =
            new AtomicReference<>(new ConcurrentHashMap<>());
    private final JdbcTemplate jdbc;

    @Value("${app.batch.flush-size}")
    private int flushSize;

    public AsyncWriteBuffer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Buffer one hit for {@code query}; flush eagerly once the map fills up. */
    public void record(String query) {
        ConcurrentHashMap<String, LongAdder> buffer = pending.get();
        buffer.computeIfAbsent(query, k -> new LongAdder()).increment();
        if (buffer.size() >= flushSize) {
            flush();
        }
    }

    @Scheduled(fixedDelayString = "${app.batch.flush-interval-ms}")
    public void flush() {
        ConcurrentHashMap<String, LongAdder> batch = pending.getAndSet(new ConcurrentHashMap<>());
        if (batch.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(UPSERT_SQL, batch.entrySet(), batch.size(),
                (PreparedStatement ps, Map.Entry<String, LongAdder> row) -> {
                    long count = row.getValue().longValue();
                    ps.setString(1, row.getKey());
                    ps.setLong(2, count);
                    ps.setLong(3, count); // recent ≈ total for this buffered slice
                    ps.setObject(4, LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC));
                });
    }
}
