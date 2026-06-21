package com.searchahead.controller;

import com.searchahead.service.SuggestionService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Accepts a fired search and hands it to the service for indexing + buffering. */
@RestController
@RequestMapping("/api/search")
public class SearchEventController {

    private final SuggestionService suggestions;

    public SearchEventController(SuggestionService suggestions) {
        this.suggestions = suggestions;
    }

    /** JSON body of a submitted search, e.g. {@code {"query": "iphone 17"}}. */
    public record SearchPayload(String query) {}

    @PostMapping
    public Map<String, String> search(@RequestBody SearchPayload payload) {
        boolean hasQuery = payload != null
                && payload.query() != null
                && !payload.query().isEmpty();
        if (hasQuery) {
            suggestions.recordSearch(payload.query());
        }
        return Map.of("message", "Searched");
    }
}
