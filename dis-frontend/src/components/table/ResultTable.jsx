import React from 'react';
import { DataGrid } from '@mui/x-data-grid';
/** Renders QueryResult rows in a sortable/pageable MUI DataGrid. */
export default function ResultTable({ queryResult }) {
  if (!queryResult?.columns?.length) return null;
  const columns = queryResult.columns.map(col => ({ field: col, headerName: col, flex: 1, minWidth: 120 }));
  const rows = queryResult.rows.map((row, i) => ({ id: i, ...row }));
  return (
    <DataGrid rows={rows} columns={columns} autoHeight
      initialState={{ pagination: { paginationModel: { pageSize: 25 }}}}
      pageSizeOptions={[25, 50, 100]} disableRowSelectionOnClick />
  );
}
