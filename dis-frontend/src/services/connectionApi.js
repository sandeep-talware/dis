const BASE = process.env.REACT_APP_API_BASE_URL || '/api/v1';
export const connectionApi = {
  listAll:   () => fetch(BASE + '/connections').then(r => r.json()),
  getActive: () => fetch(BASE + '/connections/active').then(r => r.json()),
  activate:  (id) => fetch(BASE + '/connections/' + id + '/activate', { method:'POST' }).then(r => r.json()),
  reload:    () => fetch(BASE + '/connections/reload', { method:'POST' }).then(r => r.json()),
};
