/**
 * Minimal type declaration for cytoscape-dagre layout plugin.
 * The official package does not ship its own types.
 */
declare module "cytoscape-dagre" {
  import type Cytoscape from "cytoscape";
  const dagreLayout: Cytoscape.Ext;
  export default dagreLayout;
}
