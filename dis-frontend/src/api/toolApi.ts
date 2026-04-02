import apiClient from "./client";
import type { Tool, ToolResult } from "@/types";

export const listTools = () =>
  apiClient.get<Tool[]>("/tools").then(r => r.data);

export const executeTool = (toolName: string, sessionId: string, parameters: Record<string, unknown>, connectionId?: string) =>
  apiClient.post<ToolResult>("/tools/execute", {
    toolName, sessionId, parameters,
    ...(connectionId ? { connectionId } : {})
  }).then(r => r.data);
