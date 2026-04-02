/**
 * SuggestionChips — clickable chips shown below the last AI response.
 * Clicking a chip sends it as the next query.
 */
import { Box, Chip, Typography } from "@mui/material";
import { AutoAwesome as SparkleIcon } from "@mui/icons-material";

interface SuggestionChipsProps {
  suggestions: string[];
  onSelect:    (suggestion: string) => void;
  disabled?:   boolean;
}

export default function SuggestionChips({ suggestions, onSelect, disabled }: SuggestionChipsProps) {
  if (suggestions.length === 0) return null;

  return (
    <Box sx={{ mt: 1.5, ml: 6 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 0.5, mb: 0.75 }}>
        <SparkleIcon sx={{ fontSize: 13, color: "text.disabled" }} />
        <Typography variant="caption" color="text.disabled">
          Follow-up suggestions
        </Typography>
      </Box>
      <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75 }}>
        {suggestions.map((s, i) => (
          <Chip
            key={i}
            label={s}
            size="small"
            variant="outlined"
            clickable
            disabled={disabled}
            onClick={() => onSelect(s)}
            sx={{
              fontSize: 12,
              height: 26,
              cursor: "pointer",
              borderColor: "primary.main",
              color: "primary.main",
              "&:hover": {
                bgcolor: "primary.main",
                color:   "primary.contrastText",
              },
              transition: "all 0.15s",
              maxWidth: 280,
            }}
          />
        ))}
      </Box>
    </Box>
  );
}
