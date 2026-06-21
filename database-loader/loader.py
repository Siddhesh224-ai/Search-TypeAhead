#!/usr/bin/env python3
"""Seed pipeline for Search Ahead.

Pulls Wikipedia titles, synthesizes Zipf-shaped popularity plus engineered
recency, and bulk-loads the result into Postgres for the backend to hydrate
its in-memory trie from on startup.
"""
import csv
import datetime
import gzip
import os
import random
import time
from datetime import timedelta, timezone

import numpy as np
import psycopg2
import requests

DUMP_URL = "https://dumps.wikimedia.org/enwiki/latest/enwiki-latest-all-titles-in-ns0.gz"
CSV_FILE = "dataset.csv"
TARGET_ROWS = 1000000
SAMPLE_EVERY = 15
MAX_TITLE_LEN = 60
TRENDING_TAIL = 2000

DB_HOST = os.getenv("DB_HOST", "localhost")
DB_NAME = DB_USER = DB_PASSWORD = "searchahead"

CREATE_TABLE_SQL = """
CREATE TABLE IF NOT EXISTS search_queries (
    query_text TEXT PRIMARY KEY,
    total_count BIGINT NOT NULL DEFAULT 0,
    recent_count_24h BIGINT NOT NULL DEFAULT 0,
    last_searched_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
"""


def connect_and_inspect():
    """Wait for Postgres, make sure the table exists, and report its row count."""
    print(f"Connecting to Postgres at {DB_HOST}...")
    last_error = None
    for _ in range(30):
        try:
            conn = psycopg2.connect(
                host=DB_HOST,
                database=DB_NAME,
                user=DB_USER,
                password=DB_PASSWORD,
                port=5432,
            )
            cur = conn.cursor()
            cur.execute(CREATE_TABLE_SQL)
            cur.execute("SELECT count(*) FROM search_queries;")
            row_count = cur.fetchone()[0]
            conn.commit()
            return conn, cur, row_count
        except psycopg2.OperationalError as exc:
            last_error = exc
            time.sleep(2)
    raise Exception("Could not connect to database after 60 seconds") from last_error


def _is_usable(title):
    """Accept/reject a stripped title using the original pipeline's rules, in order."""
    if len(title) > MAX_TITLE_LEN:
        return False
    if "(" in title or ")" in title:
        return False
    if all(ch == "_" for ch in title):
        return False
    if not title or not title[0].isalpha():
        return False
    return True


def stream_titles():
    """Stream the gzip dump and keep every Nth line that survives the filters."""
    print(f"Streaming data from {DUMP_URL} (in-memory)...")
    response = requests.get(DUMP_URL, stream=True)
    response.raise_for_status()

    kept = []
    with gzip.open(response.raw, "rt", encoding="utf-8") as handle:
        next(handle, None)  # drop the header row
        seen = 0
        for line in handle:
            if len(kept) >= TARGET_ROWS:
                break
            seen += 1
            if seen % SAMPLE_EVERY != 0:
                continue
            title = line.strip()
            if _is_usable(title):
                kept.append(title.replace("_", " "))
    return kept


def synthesize_dataset(titles):
    """Give each title a Zipf-shaped lifetime count and engineered recency, then CSV it."""
    print(f"Computing Zipf distributions for {len(titles)} titles...")
    np.random.seed(42)
    counts = np.clip(np.random.zipf(a=1.07, size=len(titles)), 1, 200000)
    counts = np.sort(counts)[::-1]  # descending, so popular titles lead

    print("Engineering trending queries logic...")
    now = datetime.datetime.now(timezone.utc)
    hot_from = len(titles) - TRENDING_TAIL
    rows = []
    for i, title in enumerate(titles):
        total_count = int(counts[i])
        if i >= hot_from:
            recent_count = random.randint(50, 500)
            last_searched = now - timedelta(minutes=random.randint(5, 180))
        else:
            recent_count = 0
            last_searched = now - timedelta(days=random.randint(1, 30), minutes=random.randint(0, 1440))
        rows.append([title, total_count, recent_count, last_searched.isoformat()])

    print("Writing records to CSV...")
    with open(CSV_FILE, "w", newline="", encoding="utf-8") as out:
        writer = csv.writer(out)
        writer.writerow(["query_text", "total_count", "recent_count_24h", "last_searched_at"])
        writer.writerows(rows)


def bulk_load(conn, cur):
    """Truncate, COPY the freshly built CSV into Postgres, then tidy up."""
    print("Loading data via COPY into PostgreSQL...")
    cur.execute("TRUNCATE TABLE search_queries;")
    with open(CSV_FILE, "r", encoding="utf-8") as src:
        next(src)  # COPY expects data rows only — skip the header
        cur.copy_expert(
            "COPY search_queries(query_text, total_count, recent_count_24h, last_searched_at) FROM STDIN WITH CSV",
            src,
        )
    conn.commit()
    cur.close()
    conn.close()
    print("Successfully bulk loaded rows to database!")
    if os.path.exists(CSV_FILE):
        os.remove(CSV_FILE)


def main():
    conn, cur, existing_rows = connect_and_inspect()
    if existing_rows > 0:
        print(f"Database already populated with {existing_rows} rows. Skipping load.")
        cur.close()
        conn.close()
        return

    print("Database is empty. Starting processing pipeline...")
    titles = stream_titles()
    synthesize_dataset(titles)
    bulk_load(conn, cur)


if __name__ == "__main__":
    main()
