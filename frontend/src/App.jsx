import { useEffect, useId, useRef, useState } from "react";
import { LoaderCircle, Search, TrendingUp, X } from "lucide-react";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import useDebounce from "@/hooks/useDebounce";
import { getSuggestions, postSearch, getTrending } from "@/api/searchAheadApi";
import "./App.css";

// Rendered body of the suggestions dropdown. Mirrors the original precedence:
// an error message wins, then an empty-state hint, otherwise the match rows.
function SuggestionList({ matches, cursor, error, loading, onHover, onPick }) {
  if (error) {
    return <div className="hint error">Couldn't load suggestions</div>;
  }
  if (!loading && matches.length === 0) {
    return <div className="hint">No matches found</div>;
  }
  return matches.map((item, i) => (
    <div
      key={item.query}
      className={`option ${i === cursor ? "active" : ""}`}
      role="option"
      aria-selected={i === cursor}
      onMouseEnter={() => onHover(i)}
      onClick={() => onPick(item.query)}
    >
      <Search size={15} strokeWidth={2} aria-hidden="true" className="option-icon" />
      <span className="option-text">{item.query}</span>
      {typeof item.totalCount === "number" && (
        <span className="option-count">{item.totalCount.toLocaleString()}</span>
      )}
    </div>
  ));
}

// The "Trending" chip row shown beneath the search box.
function TrendingPanel({ items, onPick }) {
  if (items.length === 0) return null;
  return (
    <section className="trending">
      <div className="trending-title">
        <TrendingUp size={14} strokeWidth={2} aria-hidden="true" />
        Trending
      </div>
      <div className="trending-chips">
        {items.map((entry) => (
          <button key={entry.query} type="button" className="chip" onClick={() => onPick(entry.query)}>
            {entry.query}
          </button>
        ))}
      </div>
    </section>
  );
}

export default function App() {
  const inputId = useId();
  const [query, setQuery] = useState("");
  const [matches, setMatches] = useState([]);
  const [isOpen, setIsOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(false);
  const [cursor, setCursor] = useState(-1);
  const [trendingList, setTrendingList] = useState([]);
  const boxRef = useRef(null);

  const debouncedQuery = useDebounce(query, 250);

  const refreshTrending = () =>
    getTrending()
      .then((data) => setTrendingList(Array.isArray(data) ? data : []))
      .catch(() => {});

  // On mount: load the trending list and dismiss the dropdown on outside clicks.
  useEffect(() => {
    refreshTrending();

    const dismiss = (event) => {
      if (boxRef.current && !boxRef.current.contains(event.target)) {
        setIsOpen(false);
      }
    };
    document.addEventListener("mousedown", dismiss);
    return () => document.removeEventListener("mousedown", dismiss);
  }, []);

  // Re-query suggestions every time the debounced term settles.
  useEffect(() => {
    setCursor(-1);
    const term = debouncedQuery.trim();
    if (!term) {
      setMatches([]);
      setLoading(false);
      setError(false);
      return;
    }

    let stale = false;
    setLoading(true);
    getSuggestions(term)
      .then((data) => {
        if (stale) return;
        setMatches(data.suggestions || []);
        setError(false);
      })
      .catch(() => {
        if (!stale) setError(true);
      })
      .finally(() => {
        if (!stale) setLoading(false);
      });

    return () => {
      stale = true;
    };
  }, [debouncedQuery]);

  const choose = (picked) => {
    setQuery(picked);
    setIsOpen(false);
    setMatches([]);
    // Record the pick, then refresh trending so the panel stays live.
    postSearch(picked).then(refreshTrending).catch(() => {});
  };

  const clear = () => {
    setQuery("");
    setMatches([]);
    setIsOpen(false);
  };

  const handleKeys = (event) => {
    if (!isOpen) return;
    switch (event.key) {
      case "ArrowDown":
        event.preventDefault();
        setCursor((i) => (i < matches.length - 1 ? i + 1 : i));
        break;
      case "ArrowUp":
        event.preventDefault();
        setCursor((i) => (i > 0 ? i - 1 : -1));
        break;
      case "Enter":
        if (cursor >= 0 && cursor < matches.length) {
          event.preventDefault();
          choose(matches[cursor].query);
        }
        break;
      case "Escape":
        setIsOpen(false);
        break;
      default:
        break;
    }
  };

  const dropdownVisible = isOpen && query.trim().length > 0;

  return (
    <main className="page">
      <h1 className="title">Search Ahead</h1>

      <div className="search" ref={boxRef}>
        <Label htmlFor={inputId} className="sr-only">
          Search
        </Label>

        {/* Search bar: a single bordered row holding [icon] [field] [clear]. */}
        <div className="searchbox" data-open={dropdownVisible}>
          <span className="searchbox-icon">
            {loading ? (
              <LoaderCircle
                className="animate-spin"
                size={16}
                strokeWidth={2}
                role="status"
                aria-label="Loading..."
              />
            ) : (
              <Search size={16} strokeWidth={2} aria-hidden="true" />
            )}
          </span>

          <Input
            id={inputId}
            className="searchbox-input"
            placeholder="Search…"
            type="search"
            value={query}
            autoComplete="off"
            spellCheck="false"
            aria-autocomplete="list"
            aria-expanded={dropdownVisible}
            onChange={(event) => {
              setQuery(event.target.value);
              setIsOpen(true);
            }}
            onFocus={() => setIsOpen(true)}
            onKeyDown={handleKeys}
          />

          {query.length > 0 && (
            <button
              type="button"
              className="searchbox-clear"
              aria-label="Clear search"
              onClick={clear}
            >
              <X size={15} strokeWidth={2} aria-hidden="true" />
            </button>
          )}
        </div>

        {dropdownVisible && (
          <div className="dropdown" role="listbox" aria-label="Search suggestions">
            <SuggestionList
              matches={matches}
              cursor={cursor}
              error={error}
              loading={loading}
              onHover={setCursor}
              onPick={choose}
            />
          </div>
        )}
      </div>

      <TrendingPanel items={trendingList} onPick={choose} />
    </main>
  );
}
