import apiClient from "./client";
import type { SchemaObject, ColumnAttribute, Relation, DatabaseMetadata } from "@/types";

const base = (id: string) => `/schema/${encodeURIComponent(id)}`;

export const listObjects = (connectionId: string, schema?: string) =>
  apiClient.get<SchemaObject[]>(`${base(connectionId)}/objects`, { params: schema ? { schema } : {} }).then(r => r.data);

export const getAttributes = (connectionId: string, objectName: string, schema?: string) =>
  apiClient.get<ColumnAttribute[]>(
    `${base(connectionId)}/objects/${encodeURIComponent(objectName)}/attributes`,
    { params: schema ? { schema } : {} }
  ).then(r => r.data);

export const getRelations = (connectionId: string, objectName: string, schema?: string) =>
  apiClient.get<Relation[]>(
    `${base(connectionId)}/objects/${encodeURIComponent(objectName)}/relations`,
    { params: schema ? { schema } : {} }
  ).then(r => r.data);

export const getValues = (connectionId: string, objectName: string, column: string, schema?: string, limit = 20) =>
  apiClient.get<unknown[]>(
    `${base(connectionId)}/objects/${encodeURIComponent(objectName)}/values/${encodeURIComponent(column)}`,
    { params: { limit, ...(schema ? { schema } : {}) } }
  ).then(r => r.data);

export const getMetadata = (connectionId: string) =>
  apiClient.get<DatabaseMetadata>(`${base(connectionId)}/metadata`).then(r => r.data);
