/**
 * StatCard — animated metric card for the Dashboard overview row.
 *
 * Features:
 * - Smooth count-up animation on mount (CSS counter trick via keyframes + JS)
 * - Trend arrow (up/down/flat) with colour coding
 * - Gradient accent strip on the left border
 * - Hover lift effect
 */
import { useEffect, useRef } from "react";
import {
  Box, Card, CardContent, Skeleton, Tooltip, Typography,
} from "@mui/material";
import { TrendingDown, TrendingFlat, TrendingUp } from "@mui/icons-material";
import type { SvgIconComponent } from "@mui/icons-material";

export interface StatCardProps {
  label:       string;
  value:       number | null;       // null → loading skeleton
  icon:        SvgIconComponent;
  iconColor?:  string;              // CSS colour string
  gradient?:   string;             // left-border gradient, defaults to primary
  trend?:      "up" | "down" | "flat";
  trendLabel?: string;             // e.g. "+12% vs yesterday"
  loading?:    boolean;
}

/** Animates a <span> textContent from 0 → target over `duration` ms */
function animateCounter(el: HTMLSpanElement, target: number, duration = 900) {
  const start = performance.now();
  const step  = (now: number) => {
    const elapsed  = now - start;
    const progress = Math.min(elapsed / duration, 1);
    // easeOutCubic
    const eased = 1 - Math.pow(1 - progress, 3);
    el.textContent = String(Math.round(eased * target));
    if (progress < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

const TREND_ICONS: Record<"up" | "down" | "flat", SvgIconComponent> = {
  up:   TrendingUp,
  down: TrendingDown,
  flat: TrendingFlat,
};

const TREND_COLORS: Record<"up" | "down" | "flat", string> = {
  up:   "#4caf50",
  down: "#f44336",
  flat: "#9e9e9e",
};

export default function StatCard({
  label, value, icon: Icon, iconColor = "#1565C0",
  gradient = "linear-gradient(180deg, #1565C0 0%, #00BCD4 100%)",
  trend, trendLabel, loading = false,
}: StatCardProps) {
  const counterRef = useRef<HTMLSpanElement>(null);

  useEffect(() => {
    if (value !== null && counterRef.current) {
      animateCounter(counterRef.current, value);
    }
  }, [value]);

  const TrendIcon = trend ? TREND_ICONS[trend] : null;

  return (
    <Card
      elevation={0}
      sx={{
        position:     "relative",
        overflow:     "visible",
        border:       "1px solid",
        borderColor:  "divider",
        borderRadius: 2,
        transition:   "transform 0.18s ease, box-shadow 0.18s ease",
        "&:hover":    { transform: "translateY(-3px)", boxShadow: 6 },
      }}
    >
      {/* Gradient left accent */}
      <Box
        sx={{
          position:     "absolute",
          left:         0, top: 16, bottom: 16,
          width:        4,
          borderRadius: "0 4px 4px 0",
          background:   gradient,
        }}
      />

      <CardContent sx={{ pl: 3 }}>
        {/* Top row: icon + label */}
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, mb: 1.5 }}>
          <Box
            sx={{
              width:        36, height: 36,
              borderRadius: "50%",
              display:      "flex", alignItems: "center", justifyContent: "center",
              bgcolor:      `${iconColor}22`,
            }}
          >
            <Icon sx={{ fontSize: 20, color: iconColor }} />
          </Box>
          <Typography variant="body2" color="text.secondary" fontWeight={500}>
            {label}
          </Typography>
        </Box>

        {/* Value */}
        {loading ? (
          <Skeleton variant="text" width={80} height={44} />
        ) : (
          <Typography variant="h4" fontWeight={700} sx={{ lineHeight: 1 }}>
            <span ref={counterRef}>0</span>
          </Typography>
        )}

        {/* Trend */}
        {trend && !loading && (
          <Tooltip title={trendLabel ?? ""} placement="bottom-start">
            <Box
              sx={{
                display:    "flex", alignItems: "center", gap: 0.5,
                mt:         1, cursor: trendLabel ? "help" : "default",
              }}
            >
              {TrendIcon && (
                <TrendIcon sx={{ fontSize: 14, color: TREND_COLORS[trend] }} />
              )}
              {trendLabel && (
                <Typography variant="caption" sx={{ color: TREND_COLORS[trend] }}>
                  {trendLabel}
                </Typography>
              )}
            </Box>
          </Tooltip>
        )}
      </CardContent>
    </Card>
  );
}
