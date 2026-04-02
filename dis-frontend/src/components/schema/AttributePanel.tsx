/**
 * AttributePanel — displays column metadata for a selected table/view.
 *
 * Highlights:
 *  - PK columns: gold key icon
 *  - FK columns: blue link icon (click → emit navigation event)
 *  - NOT NULL: red asterisk
 *  - Nullable: dimmed
 *  - Data type with precision/scale
 *  - Default value shown as a chip
 */
import {
  Box, Chip, IconButton, Paper, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow,
  Tooltip, Typography,
} from "@mui/material";
import {
  Key as PkIcon,
  Link as FkIcon,
  Close as CloseIcon,
} from "@mui/icons-material";
import type { ColumnAttribute } from "@/types";

interface Props {
  tableName:      string;
  schemaName?:    string;
  columns:        ColumnAttribute[];
  onFkClick?:     (referencedTable: string) => void;
  onClose?:       () => void;
  loading?:       boolean;
}

function typeSummary(col: ColumnAttribute): string {
  if (col.charMaxLength != null) return `${col.dataType}(${col.charMaxLength})`;
  if (col.numericPrecision != null) return `${col.dataType}(${col.numericPrecision})`;
  return col.dataType;
}

export default function AttributePanel({
  tableName, schemaName, columns, onFkClick, onClose, loading,
}: Props) {
  return (
    <Box sx={{ height: "100%", display: "flex", flexDirection: "column" }}>
      {/* Header */}
      <Box sx={{
        display: "flex", alignItems: "center", justifyContent: "space-between",
        px: 2, py: 1.5, bgcolor: "primary.main",
      }}>
        <Box>
          <Typography variant="subtitle2" color="white" fontWeight={700}>
            {schemaName ? `${schemaName}.` : ""}{tableName}
          </Typography>
          {!loading && (
            <Typography variant="caption" sx={{ color: "rgba(255,255,255,0.7)" }}>
              {columns.length} column{columns.length !== 1 ? "s" : ""}
            </Typography>
          )}
        </Box>
        {onClose && (
          <IconButton size="small" onClick={onClose} sx={{ color: "white" }}>
            <CloseIcon sx={{ fontSize: 16 }} />
          </IconButton>
        )}
      </Box>

      {/* Legend */}
      <Box sx={{ display: "flex", gap: 1.5, px: 2, py: 0.75, borderBottom: "1px solid", borderColor: "divider" }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
          <PkIcon sx={{ fontSize: 12, color: "#f9a825" }} />
          <Typography variant="caption" color="text.secondary">Primary Key</Typography>
        </Box>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
          <FkIcon sx={{ fontSize: 12, color: "#1565C0" }} />
          <Typography variant="caption" color="text.secondary">Foreign Key</Typography>
        </Box>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
          <Typography variant="caption" sx={{ color: "error.main", fontWeight: 700 }}>*</Typography>
          <Typography variant="caption" color="text.secondary">Not Null</Typography>
        </Box>
      </Box>

      {/* Table */}
      <TableContainer sx={{ flex: 1, overflowY: "auto" }}>
        <Table size="small" stickyHeader>
          <TableHead>
            <TableRow>
              <TableCell sx={{ fontSize: 11, py: 0.75, width: 32 }}>#</TableCell>
              <TableCell sx={{ fontSize: 11, py: 0.75 }}>Column</TableCell>
              <TableCell sx={{ fontSize: 11, py: 0.75 }}>Type</TableCell>
              <TableCell sx={{ fontSize: 11, py: 0.75 }}>Default</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {columns.map(col => (
              <TableRow
                key={col.columnName}
                hover
                sx={{
                  "&:hover": { bgcolor: "action.hover" },
                  ...(col.primaryKey ? { bgcolor: "rgba(249,168,37,0.05)" } : {}),
                }}
              >
                {/* Ordinal position */}
                <TableCell sx={{ fontSize: 11, color: "text.disabled", py: 0.5 }}>
                  {col.ordinalPosition}
                </TableCell>

                {/* Column name with icons */}
                <TableCell sx={{ py: 0.5 }}>
                  <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
                    {col.primaryKey && (
                      <Tooltip title="Primary Key">
                        <PkIcon sx={{ fontSize: 13, color: "#f9a825", flexShrink: 0 }} />
                      </Tooltip>
                    )}
                    {col.foreignKey && (
                      <Tooltip title={`FK → ${col.referencedTable}.${col.referencedColumn}`}>
                        <FkIcon
                          sx={{ fontSize: 13, color: "primary.main", cursor: "pointer", flexShrink: 0 }}
                          onClick={() => col.referencedTable && onFkClick?.(col.referencedTable)}
                        />
                      </Tooltip>
                    )}
                    <Typography
                      variant="body2"
                      sx={{ fontSize: 12, fontFamily: "monospace", fontWeight: col.primaryKey ? 700 : 400 }}
                    >
                      {col.columnName}
                    </Typography>
                    {!col.nullable && (
                      <Typography component="span" sx={{ color: "error.main", fontSize: 12, lineHeight: 1 }}>
                        *
                      </Typography>
                    )}
                  </Box>
                </TableCell>

                {/* Type */}
                <TableCell sx={{ py: 0.5 }}>
                  <Typography variant="caption" sx={{ fontFamily: "monospace", fontSize: 11 }}>
                    {typeSummary(col)}
                  </Typography>
                </TableCell>

                {/* Default */}
                <TableCell sx={{ py: 0.5 }}>
                  {col.defaultValue && (
                    <Chip
                      label={col.defaultValue.slice(0, 20)}
                      size="small"
                      variant="outlined"
                      sx={{ fontSize: 10, height: 18, maxWidth: 100 }}
                    />
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}
