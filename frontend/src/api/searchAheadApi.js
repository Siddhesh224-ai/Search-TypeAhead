// Thin fetch wrapper around the Search Ahead REST API. Every path sits under /api.
const API_ROOT = "/api";

async function getJson(path) {
  const response = await fetch(`${API_ROOT}${path}`);
  if (!response.ok) throw new Error("Network response was not ok");
  return response.json();
}

export async function getSuggestions(prefix, mode = "trending") {
  if (!prefix) return { suggestions: [] };
  return getJson(`/suggest?q=${encodeURIComponent(prefix)}&mode=${mode}`);
}

export async function getTrending() {
  return getJson("/trending");
}

export async function postSearch(query) {
  const response = await fetch(`${API_ROOT}/search`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ query }),
  });
  return response.json();
}
