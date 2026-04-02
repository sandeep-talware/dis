import { Box, Typography } from "@mui/material";
import { Construction as WipIcon } from "@mui/icons-material";

interface Props { title: string }

export default function PlaceholderPage({ title }: Props) {
  return (
    <Box sx={{ flex: 1, display: "flex", flexDirection: "column", alignItems: "center", justifyContent: "center", gap: 2, opacity: 0.5 }}>
      <WipIcon sx={{ fontSize: 56, color: "text.disabled" }} />
      <Typography variant="h6" color="text.secondary">{title}</Typography>
      <Typography variant="body2" color="text.disabled">Coming soon</Typography>
    </Box>
  );
}
