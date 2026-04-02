/**
 * SavedQueriesPage — browse, search, filter, and manage saved queries.
 *
 * Layout:
 * - Search bar + filter-by-tag chip bar
 * - Responsive masonry-style grid of SavedQueryCard
 * - Empty state illustration
 */
import { useMemo, useState } from "react";
import {
  Alert, Box, Chip, CircularProgress, Grid,
  InputAdornment, TextField, Typography,
} from "@mui/material";
import {
  Bookmark as BookmarkIcon,
  Search as SearchIcon,
} from "@mui/icons-material";
import { useQuery } from "@tanstack/react-query";
import * as savedQueryApi from "@/api/savedQueryApi";
import SavedQueryCard from "@/components/savedqueries/SavedQueryCard";

export default function SavedQueriesPage() {
  const [search,     setSearch]     = useState("");
  const [activeTag,  setActiveTag]  = useState<string | null>(null);

  const { data: queries = [], isLoading, error } = useQuery({
    queryKey:  ["saved-queries"],
    queryFn:   () => savedQueryApi.listSavedQueries(),
    staleTime: 30_000,
  });

  // Collect all unique tags across all queries
  const allTags = useMemo<string[]>(() => {
    const set = new Set<string>();
    queries.forEach(q => q.tags.forEach(t => set.add(t)));
    return Array.from(set).sort();
  }, [queries]);

  // Filter by search text + active tag
  const filtered = useMemo(() => {
    return queries.filter(q => {
      const matchesSearch =
        !search.trim() ||
        q.name.toLowerCase().includes(search.toLowerCase()) ||
        q.naturalLanguageQuery.toLowerCase().includes(search.toLowerCase()) ||
        (q.description ?? "").toLowerCase().includes(search.toLowerCase());
      const matchesTag = !activeTag || q.tags.includes(activeTag);
      return matchesSearch && matchesTag;
    });
  }, [queries, search, activeTag]);

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%", overflow: "hidden" }}>

      {/* Page header */}
      <Box
        sx={{
          display:      "flex",
          alignItems:   "center",
          gap:          1.5,
          px:           3,
          py:           1.5,
          borderBottom: "1px solid",
          borderColor:  "divider",
          flexShrink:   0,
        }}
      >
        <BookmarkIcon sx={{ color: "primary.main" }} />
        <Box>
          <Typography variant="h6" fontWeight={700}>Saved Queries</Typography>
          <Typography variant="caption" color="text.secondary">
            {queries.length} saved{queries.length !== 1 ? " queries" : " query"}
          </Typography>
        </Box>
      </Box>

      {/* Search + filter bar */}
      <Box sx={{ px: 3, py: 1.5, borderBottom: "1px solid", borderColor: "divider", flexShrink: 0 }}>
        <TextField
          fullWidth
          size="small"
          placeholder="Search name, description, or query…"
          value={search}
          onChange={e => setSearch(e.target.value)}
          InputProps={{
            startAdornment: (
              <InputAdornment position="start">
                <SearchIcon sx={{ fontSize: 18 }} />
              </InputAdornment>
            ),
          }}
          sx={{ mb: allTags.length > 0 ? 1.5 : 0 }}
        />

        {/* Tag filter chips */}
        {allTags.length > 0 && (
          <Box sx={{ display: "flex", gap: 0.75, flexWrap: "wrap" }}>
            <Chip
              label="All"
              size="small"
              variant={activeTag === null ? "filled" : "outlined"}
              color={activeTag === null ? "primary" : "default"}
              onClick={() => setActiveTag(null)}
              sx={{ fontWeight: 600 }}
            />
            {allTags.map(tag => (
              <Chip
                key={tag}
                label={tag}
                size="small"
                variant={activeTag === tag ? "filled" : "outlined"}
                color={activeTag === tag ? "primary" : "default"}
                onClick={() => setActiveTag(tag === activeTag ? null : tag)}
              />
            ))}
          </Box>
        )}
      </Box>

      {/* Content area */}
      <Box sx={{ flex: 1, overflowY: "auto", p: 3 }}>

        {isLoading && (
          <Box sx={{ display: "flex", justifyContent: "center", pt: 6 }}>
            <CircularProgress />
          </Box>
        )}

        {!isLoading && error && (
          <Alert severity="error">Failed to load saved queries. Is the backend running?</Alert>
        )}

        {!isLoading && !error && filtered.length === 0 && (
          <Box sx={{ textAlign: "center", pt: 8, opacity: 0.5 }}>
            <BookmarkIcon sx={{ fontSize: 56, color: "text.disabled", mb: 1 }} />
            <Typography variant="h6" color="text.secondary">
              {queries.length === 0 ? "No saved queries yet." : "No results match your filter."}
            </Typography>
            <Typography variant="body2" color="text.disabled" sx={{ mt: 0.5 }}>
              {queries.length === 0
                ? "Run a query in Chat and save it for quick access."
                : "Try clearing the search or tag filter."}
            </Typography>
          </Box>
        )}

        {!isLoading && filtered.length > 0 && (
          <Grid container spacing={2.5}>
            {filtered.map(query => (
              <Grid item key={query.id} xs={12} sm={6} lg={4} xl={3}>
                <SavedQueryCard query={query} />
              </Grid>
            ))}
          </Grid>
        )}
      </Box>
    </Box>
  );
}
