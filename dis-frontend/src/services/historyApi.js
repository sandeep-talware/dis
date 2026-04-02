const BASE = process.env.REACT_APP_API_BASE_URL || '/api/v1';
export const historyApi = {
  list:  (page=0, size=20) => fetch(BASE + '/history?page=' + page + '&size=' + size).then(r => r.json()),
  save:  (id, name) => fetch(BASE + '/history/' + id + '/save', { method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify({name}) }).then(r => r.json()),
};
