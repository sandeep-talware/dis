/**
 * TypeScript type definitions mirroring the Java DTOs and domain models.
 * All types are kept in sync with the Spring Boot API contracts.
 *
 * Naming convention: types that exactly mirror Java records use the same name.
 */

// ── Enums ────────────────────────────────────────────────────────────────────

export type DatabaseType = 'ORACLE' | 'POSTGRESQL' | 'MSSQL';

export type QueryStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'PARTIAL' | 'FAILED';

export type MigrationStatus =
  | 'PENDING'
  | 'RUNNING'
  | 'COMPLETED'
  | 'FAILED'
  | 'ROLLED_BACK';

export type ToolCategory = 'QUERY' | 'SCHEMA' | 'ANALYSIS' | 'HISTORY' | 'MIGRATION';

export type ConversationRole = 'user' | 'assistant' | 'system';

// ── Connection ────────────────────────────────────────────────────────────────

/** Credential-free profile summary returned by GET /api/connections */
export interface ConnectionProfileSummary {
  id:          string;
  name:        string;
  type:        DatabaseType;
  host:        string;
  port:        number;
  database:    string;
  schemaName:  string | null;
  sourceFile:  string;
}

/** Result of a connection health test */
export interface ConnectionTestResult {
  success:        boolean;
  message:        string;
  responseTimeMs: number;
  driverVersion:  string | null;
}

// ── Schema ────────────────────────────────────────────────────────────────────

export interface SchemaObject {
  name:       string;
  type:       string;    // TABLE | VIEW | INDEX | SEQUENCE | PROCEDURE
  schema:     string;
  remarks:    string | null;
  properties: Record<string, string>;
}

export interface ColumnAttribute {
  columnName:        string;
  dataType:          string;
  ordinalPosition:   number;
  nullable:          boolean;
  primaryKey:        boolean;
  foreignKey:        boolean;
  referencedTable:   string | null;
  referencedColumn:  string | null;
  charMaxLength:     number | null;
  numericPrecision:  number | null;
  defaultValue:      string | null;
}

export interface Relation {
  constraintName:  string;
  fromTable:       string;
  fromColumn:      string;
  toTable:         string;
  toColumn:        string;
  relationType:    'FK' | 'PK' | 'UK';
}

export interface DatabaseMetadata {
  productName:       string;
  productVersion:    string;
  driverName:        string;
  driverVersion:     string;
  defaultSchema:     string;
  availableSchemas:  string[];
  properties:        Record<string, string>;
}

// ── Query ─────────────────────────────────────────────────────────────────────

/** Structured query result rows with column metadata */
export interface QueryResult {
  requestId:       string;
  status:          QueryStatus;
  toolUsed:        string | null;
  rows:            Array<Record<string, unknown>>;
  columns:         string[];
  rawSql:          string | null;
  explanation:     string | null;
  executionTimeMs: number;
  error:           string | null;
  timestamp:       string;
  truncated:       boolean;
}

/** Full response from POST /api/query */
export interface QueryResponse {
  sessionId:             string;
  conversationId:        string;
  toolUsed:              string | null;
  explanation:           string | null;
  data:                  QueryResult | null;
  suggestions:           string[];
  needsClarification:    boolean;
  clarificationQuestion: string | null;
}

// ── Conversation ──────────────────────────────────────────────────────────────

export interface ConversationMessage {
  role:      ConversationRole;
  content:   string;
  timestamp: string;
  /** Optional structured result attached to assistant messages */
  result?:   QueryResponse;
}

// ── Tools ─────────────────────────────────────────────────────────────────────

export interface ToolParameter {
  name:         string;
  type:         string;
  description:  string;
  defaultValue: unknown | null;
}

export interface ToolParameterSchema {
  required:    ToolParameter[];
  optional:    ToolParameter[];
  exampleJson: string;
}

export interface Tool {
  name:        string;
  description: string;
  schema:      ToolParameterSchema;
  isBuiltIn:   boolean;
}

export interface ToolResult {
  success:     boolean;
  toolName:    string;
  data:        QueryResult | null;
  explanation: string | null;
  error:       string | null;
  metadata:    Record<string, unknown>;
}

// ── Migration ─────────────────────────────────────────────────────────────────

export interface MigrationPlanRequest {
  sourceConnectionId: string;
  targetConnectionId: string;
  tables:             string[];
  sourceSchema:       string | null;
  targetSchema:       string | null;
  includeSchema:      boolean;
  includeData:        boolean;
  dropTargetFirst:    boolean;
  batchSize:          number;
  continueOnError:    boolean;
  tableNameMapping:   Record<string, string>;
}

export interface TableMigrationResult {
  tableName:      string;
  targetTableName: string;
  schemaCreated:  boolean;
  rowsMigrated:   number;
  durationMs:     number;
  error:          string | null;
  warnings:       string[];
}

export interface MigrationReport {
  jobId:             string;
  status:            MigrationStatus;
  tableResults:      TableMigrationResult[];
  totalTables:       number;
  successCount:      number;
  failedCount:       number;
  totalRowsMigrated: number;
  durationMs:        number;
  warnings:          string[];
  errorSummary:      string | null;
}

export interface MigrationProgress {
  jobId:             string;
  status:            MigrationStatus;
  percentComplete:   number;
  currentTable:      string | null;
  completedTables:   number;
  totalTables:       number;
  rowsDone:          number;
  elapsedMs:         number;
  errors:            string[];
}

export interface ValidationResult {
  valid:         boolean;
  errors:        string[];
  warnings:      string[];
  typeConflicts: Record<string, string>;
}

// ── Saved Queries ─────────────────────────────────────────────────────────────

export interface SavedQuery {
  id:                    number;
  name:                  string;
  description:           string | null;
  naturalLanguageQuery:  string;
  generatedSql:          string | null;
  connectionId:          string;
  tags:                  string[];
  usageCount:            number;
  createdAt:             string;
  updatedAt:             string;
}

export interface SavedQueryRequest {
  name:                 string;
  description?:         string;
  naturalLanguageQuery: string;
  generatedSql?:        string;
  connectionId:         string;
  tags?:                string[];
}

// ── API Errors ────────────────────────────────────────────────────────────────

export interface ApiError {
  timestamp: string;
  status:    number;
  error:     string;
  message:   string;
  path:      string;
  traceId:   string;
}

// ── UI State ──────────────────────────────────────────────────────────────────

export type ActiveTab =
  | 'chat'
  | 'schema'
  | 'migration'
  | 'tools'
  | 'history';

export type ThemeMode = 'light' | 'dark';
