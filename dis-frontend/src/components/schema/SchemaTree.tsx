/**
 * SchemaTree — lazy-loading hierarchical tree of database objects.
 *
 * Structure: Connection → Schema → Tables/Views → Columns
 *
 * Features:
 *  - Lazy child loading on node expand
 *  - Icons: database, schema folder, table, view, column, PK key, FK link
 *  - Click on table/view → fires onTableSelect callback
 *  - Right-click context menu: "Query this table", "Show relations", "Sample data"
 *  - Loading skeletons while children are fetching
 */
import { useState } from "react";
import {
  Box, CircularProgress, Collapse, Divider, List, ListItem,
  ListItemButton, ListItemIcon, ListItemText, Menu, MenuItem,
  Skeleton, Tooltip, Typography,
} from "@mui/material";
import {
  Storage as DbIcon,
  FolderOpen as SchemaIcon,
  TableChart as TableIcon,
  Visibility as ViewIcon,
  KeyboardArrowRight as ArrowIcon,
  KeyboardArrowDown as ArrowDownIcon,
  Key as PkIcon,
  Link as FkIcon,
  Circle as ColIcon,
} from "@mui/icons-material";
import { useQuery } from "@tanstack/react-query";
import * as schemaApi from "@/api/schemaApi";
import type { ColumnAttribute, SchemaObject } from "@/types";

interface Props {
  connectionId:    string;
  connectionName?: string;
  onTableSelect?:  (tableName: string, schema?: string) => void;
  onQueryTable?:   (tableName: string, schema?: string) => void;
  onShowRelations?:(tableName: string, schema?: string) => void;
  onSampleData?:   (tableName: string, schema?: string) => void;
}

// ── Object icon ───────────────────────────────────────────────────────────────

function ObjectIcon({ type }: { type: string }) {
  switch (type.toUpperCase()) {
    case "VIEW":   return <ViewIcon  sx={{ fontSize: 14, color: "#00897B" }} />;
    default:       return <TableIcon sx={{ fontSize: 14, color: "#1565C0" }} />;
  }
}

// ── Column row ────────────────────────────────────────────────────────────────

function ColumnRow({ col }: { col: ColumnAttribute }) {
  return (
    <ListItem dense disablePadding sx={{ pl: 8 }}>
      <ListItemIcon sx={{ minWidth: 22 }}>
        {col.primaryKey
          ? <Tooltip title="Primary Key"><PkIcon sx={{ fontSize: 12, color: "#f9a825" }} /></Tooltip>
          : col.foreignKey
            ? <Tooltip title={`FK → ${col.referencedTable}`}><FkIcon sx={{ fontSize: 12, color: "#1565C0" }} /></Tooltip>
            : <ColIcon sx={{ fontSize: 8, color: "text.disabled", ml: 0.25 }} />
        }
      </ListItemIcon>
      <ListItemText
        primary={
          <Box component="span" sx={{ display: "flex", gap: 0.5, alignItems: "baseline" }}>
            <Typography variant="caption" sx={{ fontFamily: "monospace", fontSize: 11 }}>
              {col.columnName}
            </Typography>
            {!col.nullable && (
              <Typography component="span" variant="caption" sx={{ color: "error.main", lineHeight: 1 }}>*</Typography>
            )}
            <Typography variant="caption" color="text.disabled" sx={{ fontSize: 10 }}>
              {col.dataType}
            </Typography>
          </Box>
        }
        primaryTypographyProps={{ component: "div" }}
      />
    </ListItem>
  );
}

// ── Object node (table / view with lazy columns) ──────────────────────────────

interface ObjectNodeProps extends Pick<Props, "connectionId" | "onTableSelect" | "onQueryTable" | "onShowRelations" | "onSampleData"> {
  object:     SchemaObject;
  schemaName: string;
}

function ObjectNode({ object, schemaName, connectionId, onTableSelect, onQueryTable, onShowRelations, onSampleData }: ObjectNodeProps) {
  const [expanded, setExpanded] = useState(false);
  const [menuAnchor, setMenuAnchor] = useState<null | HTMLElement>(null);

  const { data: columns, isLoading } = useQuery({
    queryKey: ["attributes", connectionId, schemaName, object.name],
    queryFn:  () => schemaApi.getAttributes(connectionId, object.name, schemaName),
    enabled:  expanded,
    staleTime: 120_000,
  });

  const handleContextMenu = (e: React.MouseEvent) => {
    e.preventDefault();
    setMenuAnchor(e.currentTarget as HTMLElement);
  };

  return (
    <>
      <ListItem dense disablePadding>
        <ListItemButton
          dense
          onClick={() => {
            setExpanded(x => !x);
            onTableSelect?.(object.name, schemaName);
          }}
          onContextMenu={handleContextMenu}
          sx={{ pl: 5, "&:hover": { bgcolor: "action.hover" } }}
        >
          <ListItemIcon sx={{ minWidth: 20 }}>
            {expanded ? <ArrowDownIcon sx={{ fontSize: 14 }} /> : <ArrowIcon sx={{ fontSize: 14 }} />}
          </ListItemIcon>
          <ListItemIcon sx={{ minWidth: 20 }}>
            <ObjectIcon type={object.type} />
          </ListItemIcon>
          <ListItemText
            primary={object.name}
            primaryTypographyProps={{ fontSize: 12, fontFamily: "monospace" }}
          />
        </ListItemButton>
      </ListItem>

      <Collapse in={expanded} unmountOnExit>
        {isLoading ? (
          <Box sx={{ pl: 8, py: 0.5 }}>
            {[1, 2, 3].map(i => <Skeleton key={i} height={18} sx={{ my: 0.25 }} />)}
          </Box>
        ) : (
          <List disablePadding>
            {(columns ?? []).map(col => (
              <ColumnRow key={col.columnName} col={col} />
            ))}
          </List>
        )}
      </Collapse>

      {/* Context menu */}
      <Menu
        open={!!menuAnchor}
        anchorEl={menuAnchor}
        onClose={() => setMenuAnchor(null)}
        anchorOrigin={{ vertical: "center", horizontal: "right" }}
        slotProps={{ paper: { elevation: 4, sx: { fontSize: 13 } } }}
      >
        <MenuItem dense onClick={() => { setMenuAnchor(null); onQueryTable?.(object.name, schemaName); }}>
          Query this table
        </MenuItem>
        <MenuItem dense onClick={() => { setMenuAnchor(null); onShowRelations?.(object.name, schemaName); }}>
          Show relations
        </MenuItem>
        <MenuItem dense onClick={() => { setMenuAnchor(null); onSampleData?.(object.name, schemaName); }}>
          Sample data (top 20)
        </MenuItem>
      </Menu>
    </>
  );
}

// ── Schema group ──────────────────────────────────────────────────────────────

interface SchemaGroupProps extends Omit<ObjectNodeProps, "object" | "schemaName"> {
  schemaName: string;
  objects:    SchemaObject[];
}

function SchemaGroup({ schemaName, objects, ...rest }: SchemaGroupProps) {
  const [expanded, setExpanded] = useState(false);

  const tables = objects.filter(o => o.type.toUpperCase() !== "VIEW");
  const views  = objects.filter(o => o.type.toUpperCase() === "VIEW");

  return (
    <>
      <ListItem dense disablePadding>
        <ListItemButton dense onClick={() => setExpanded(x => !x)} sx={{ pl: 3 }}>
          <ListItemIcon sx={{ minWidth: 20 }}>
            {expanded ? <ArrowDownIcon sx={{ fontSize: 14 }} /> : <ArrowIcon sx={{ fontSize: 14 }} />}
          </ListItemIcon>
          <ListItemIcon sx={{ minWidth: 20 }}>
            <SchemaIcon sx={{ fontSize: 14, color: "#FF8F00" }} />
          </ListItemIcon>
          <ListItemText
            primary={schemaName}
            primaryTypographyProps={{ fontSize: 12 }}
          />
          <Typography variant="caption" color="text.disabled" sx={{ mr: 1 }}>
            {objects.length}
          </Typography>
        </ListItemButton>
      </ListItem>

      <Collapse in={expanded} unmountOnExit>
        <List disablePadding>
          {tables.map(o => (
            <ObjectNode key={o.name} object={o} schemaName={schemaName} {...rest} />
          ))}
          {views.length > 0 && <Divider sx={{ my: 0.5, ml: 5 }} />}
          {views.map(o => (
            <ObjectNode key={o.name} object={o} schemaName={schemaName} {...rest} />
          ))}
        </List>
      </Collapse>
    </>
  );
}

// ── Root Component ────────────────────────────────────────────────────────────

export default function SchemaTree({ connectionId, connectionName, ...rest }: Props) {
  const [expanded, setExpanded] = useState(true);

  const { data: objects = [], isLoading, error } = useQuery({
    queryKey: ["objects", connectionId],
    queryFn:  () => schemaApi.listObjects(connectionId),
    enabled:  !!connectionId,
    staleTime: 120_000,
  });

  // Group by schema
  const bySchema: Record<string, SchemaObject[]> = {};
  for (const obj of objects) {
    if (!bySchema[obj.schema]) bySchema[obj.schema] = [];
    bySchema[obj.schema]?.push(obj);
  }
  const schemaNames = Object.keys(bySchema).sort();

  return (
    <Box sx={{ height: "100%", overflowY: "auto" }}>
      <List disablePadding>
        {/* Connection root */}
        <ListItem dense disablePadding>
          <ListItemButton dense onClick={() => setExpanded(x => !x)} sx={{ pl: 1 }}>
            <ListItemIcon sx={{ minWidth: 20 }}>
              {expanded ? <ArrowDownIcon sx={{ fontSize: 14 }} /> : <ArrowIcon sx={{ fontSize: 14 }} />}
            </ListItemIcon>
            <ListItemIcon sx={{ minWidth: 22 }}>
              <DbIcon sx={{ fontSize: 16, color: "primary.main" }} />
            </ListItemIcon>
            <ListItemText
              primary={connectionName ?? connectionId}
              primaryTypographyProps={{ fontSize: 13, fontWeight: 600 }}
            />
            {isLoading && <CircularProgress size={12} sx={{ mr: 1 }} />}
          </ListItemButton>
        </ListItem>

        <Collapse in={expanded} unmountOnExit>
          {error && (
            <Box sx={{ pl: 4, py: 1 }}>
              <Typography variant="caption" color="error">Failed to load schema</Typography>
            </Box>
          )}
          <List disablePadding>
            {schemaNames.map(schema => (
              <SchemaGroup
                key={schema}
                schemaName={schema}
                objects={bySchema[schema] ?? []}
                connectionId={connectionId}
                {...rest}
              />
            ))}
          </List>
        </Collapse>
      </List>
    </Box>
  );
}
