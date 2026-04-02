/**
 * ChartViewer — auto-detects chart type from QueryResult columns and renders
 * Recharts visualisations with axis/series selector dropdowns.
 *
 * Chart selection logic:
 *  - 1 categorical + 1 numeric column → Bar chart
 *  - Date column + numeric column     → Line chart
 *  - ≤8 rows, 1 categorical + 1 numeric → Pie chart option
 *  - Multiple numeric columns         → Multi-series Bar/Line
 */
import { useMemo, useState } from "react";
import {
  Box, FormControl, InputLabel, MenuItem, Select,
  SelectChangeEvent, ToggleButton, ToggleButtonGroup, Typography,
} from "@mui/material";
import {
  BarChart, Bar, LineChart, Line, PieChart, Pie, Cell,
  XAxis, YAxis, CartesianGrid, Tooltip as RechartsTooltip,
  Legend, ResponsiveContainer,
} from "recharts";
import { useTheme } from "@mui/material/styles";
import type { QueryResult } from "@/types";

type ChartKind = "bar" | "line" | "pie";

// ── Helpers ───────────────────────────────────────────────────────────────────

function isNumericColumn(col: string, rows: Array<Record<string, unknown>>): boolean {
  const sample = rows.slice(0, 20).map(r => r[col]).filter(v => v !== null && v !== undefined);
  if (sample.length === 0) return false;
  return sample.every(v => typeof v === "number" || !isNaN(Number(v)));
}

function isDateColumn(col: string, rows: Array<Record<string, unknown>>): boolean {
  const sample = rows.slice(0, 5).map(r => r[col]).filter(Boolean);
  if (sample.length === 0) return false;
  return sample.every(v => /^\d{4}-\d{2}-\d{2}/.test(String(v)));
}

const CHART_COLOURS = [
  "#1565C0", "#00897B", "#F57C00", "#C62828",
  "#6A1B9A", "#00838F", "#558B2F", "#AD1457",
];

// ── Component ─────────────────────────────────────────────────────────────────

interface Props {
  result: QueryResult;
}

export default function ChartViewer({ result }: Props) {
  const theme = useTheme();
  const isDark = theme.palette.mode === "dark";
  const { columns, rows } = result;

  // Classify columns
  const numericCols   = useMemo(() => columns.filter(c => isNumericColumn(c, rows)), [columns, rows]);
  const categoricCols = useMemo(() => columns.filter(c => !isNumericColumn(c, rows)), [columns, rows]);
  const dateCols      = useMemo(() => columns.filter(c => isDateColumn(c, rows)), [columns, rows]);

  const defaultXAxis  = dateCols[0] ?? categoricCols[0] ?? columns[0] ?? "";
  const defaultYAxis  = numericCols[0] ?? "";

  const [chartKind, setChartKind] = useState<ChartKind>(() => {
    if (dateCols.length > 0 && numericCols.length > 0) return "line";
    if (rows.length <= 8 && categoricCols.length > 0 && numericCols.length === 1) return "pie";
    return "bar";
  });
  const [xAxis, setXAxis] = useState(defaultXAxis);
  const [yAxis, setYAxis] = useState(defaultYAxis);

  // Normalise data for charting
  const chartData = useMemo(() =>
    rows.map(row => ({
      ...row,
      [xAxis]: String(row[xAxis] ?? ""),
      [yAxis]: Number(row[yAxis] ?? 0),
    })),
    [rows, xAxis, yAxis]
  );

  const axisColour  = isDark ? "#aaa" : "#666";
  const gridColour  = isDark ? "rgba(255,255,255,0.08)" : "rgba(0,0,0,0.06)";

  if (numericCols.length === 0) {
    return (
      <Box sx={{ p: 4, textAlign: "center", opacity: 0.5 }}>
        <Typography color="text.secondary">
          No numeric columns detected. Charts require at least one numeric column.
        </Typography>
      </Box>
    );
  }

  return (
    <Box sx={{ height: "100%", display: "flex", flexDirection: "column", gap: 1 }}>
      {/* Controls */}
      <Box sx={{ display: "flex", gap: 1.5, px: 2, pt: 1.5, flexWrap: "wrap", alignItems: "center" }}>
        <ToggleButtonGroup
          value={chartKind}
          exclusive
          size="small"
          onChange={(_, v: ChartKind | null) => v && setChartKind(v)}
        >
          <ToggleButton value="bar"  sx={{ fontSize: 12, py: 0.5 }}>Bar</ToggleButton>
          <ToggleButton value="line" sx={{ fontSize: 12, py: 0.5 }}>Line</ToggleButton>
          {rows.length <= 20 && (
            <ToggleButton value="pie" sx={{ fontSize: 12, py: 0.5 }}>Pie</ToggleButton>
          )}
        </ToggleButtonGroup>

        <FormControl size="small" sx={{ minWidth: 140 }}>
          <InputLabel sx={{ fontSize: 12 }}>X axis</InputLabel>
          <Select
            value={xAxis}
            label="X axis"
            onChange={(e: SelectChangeEvent) => setXAxis(e.target.value)}
            sx={{ fontSize: 12 }}
          >
            {columns.map(c => <MenuItem key={c} value={c} sx={{ fontSize: 12 }}>{c}</MenuItem>)}
          </Select>
        </FormControl>

        {chartKind !== "pie" && (
          <FormControl size="small" sx={{ minWidth: 140 }}>
            <InputLabel sx={{ fontSize: 12 }}>Y axis</InputLabel>
            <Select
              value={yAxis}
              label="Y axis"
              onChange={(e: SelectChangeEvent) => setYAxis(e.target.value)}
              sx={{ fontSize: 12 }}
            >
              {numericCols.map(c => <MenuItem key={c} value={c} sx={{ fontSize: 12 }}>{c}</MenuItem>)}
            </Select>
          </FormControl>
        )}
      </Box>

      {/* Chart */}
      <Box sx={{ flex: 1, minHeight: 0, pr: 2, pb: 1 }}>
        <ResponsiveContainer width="100%" height="100%">
          {chartKind === "bar" ? (
            <BarChart data={chartData} margin={{ top: 8, right: 16, bottom: 32, left: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke={gridColour} />
              <XAxis
                dataKey={xAxis}
                tick={{ fill: axisColour, fontSize: 11 }}
                angle={rows.length > 10 ? -35 : 0}
                textAnchor={rows.length > 10 ? "end" : "middle"}
              />
              <YAxis tick={{ fill: axisColour, fontSize: 11 }} />
              <RechartsTooltip
                contentStyle={{
                  bgcolor: theme.palette.background.paper,
                  border: `1px solid ${theme.palette.divider}`,
                  borderRadius: 8, fontSize: 12,
                }}
              />
              <Bar dataKey={yAxis} fill={CHART_COLOURS[0]} radius={[3, 3, 0, 0]} maxBarSize={60} />
            </BarChart>
          ) : chartKind === "line" ? (
            <LineChart data={chartData} margin={{ top: 8, right: 16, bottom: 32, left: 0 }}>
              <CartesianGrid strokeDasharray="3 3" stroke={gridColour} />
              <XAxis dataKey={xAxis} tick={{ fill: axisColour, fontSize: 11 }} />
              <YAxis tick={{ fill: axisColour, fontSize: 11 }} />
              <RechartsTooltip
                contentStyle={{ backgroundColor: theme.palette.background.paper, fontSize: 12 }}
              />
              <Line
                type="monotone"
                dataKey={yAxis}
                stroke={CHART_COLOURS[0]}
                dot={rows.length < 30}
                strokeWidth={2}
              />
            </LineChart>
          ) : (
            <PieChart>
              <Pie
                data={chartData}
                dataKey={yAxis}
                nameKey={xAxis}
                cx="50%"
                cy="50%"
                outerRadius="70%"
                label={({ name, percent }) =>
                  `${String(name).slice(0, 10)} ${(percent * 100).toFixed(0)}%`
                }
                labelLine
              >
                {chartData.map((_, i) => (
                  <Cell key={i} fill={CHART_COLOURS[i % CHART_COLOURS.length]} />
                ))}
              </Pie>
              <RechartsTooltip contentStyle={{ fontSize: 12 }} />
              <Legend iconSize={12} iconType="circle" />
            </PieChart>
          )}
        </ResponsiveContainer>
      </Box>
    </Box>
  );
}
