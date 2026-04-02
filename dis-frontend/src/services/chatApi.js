const BASE = process.env.REACT_APP_API_BASE_URL || '/api/v1';
export const chatApi = {
  send: async (message, connectionId = null) => {
    const res = await fetch(BASE + '/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ message, connectionId }),
    });
    if (!res.ok) { const err = await res.json(); throw new Error(err.message || 'API error'); }
    return res.json();
  },
};
