import React, { useState } from 'react';
import { Box, TextField, Button, Paper, CircularProgress, Typography } from '@mui/material';
import SendIcon from '@mui/icons-material/Send';
import { chatApi } from '../../services/chatApi';

export default function ChatPanel() {
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');
  const [loading, setLoading] = useState(false);

  const handleSend = async () => {
    if (!input.trim()) return;
    setMessages(prev => [...prev, { role:'user', content: input }]);
    setInput('');
    setLoading(true);
    try {
      const res = await chatApi.send(input);
      setMessages(prev => [...prev, { role:'assistant', content: res }]);
    } catch(err) {
      setMessages(prev => [...prev, { role:'error', content: err.message }]);
    } finally { setLoading(false); }
  };

  return (
    <Box sx={{ flex:1, display:'flex', flexDirection:'column', p:2, gap:2 }}>
      <Box sx={{ flex:1, overflowY:'auto', display:'flex', flexDirection:'column', gap:1 }}>
        {messages.map((m,i) => (
          <Paper key={i} elevation={1} sx={{ p:1.5, alignSelf: m.role==='user' ? 'flex-end' : 'flex-start', maxWidth:'80%', bgcolor: m.role==='error' ? 'error.dark' : undefined }}>
            <Typography variant="caption" sx={{ opacity:0.6, display:'block', mb:0.5 }}>{m.role}</Typography>
            <Typography variant="body2" component="pre" sx={{ whiteSpace:'pre-wrap', fontFamily:'inherit' }}>
              {typeof m.content === 'string' ? m.content : JSON.stringify(m.content, null, 2)}
            </Typography>
          </Paper>
        ))}
      </Box>
      <Box sx={{ display:'flex', gap:1 }}>
        <TextField fullWidth value={input} onChange={e => setInput(e.target.value)}
          onKeyDown={e => e.key==='Enter' && !e.shiftKey && handleSend()}
          placeholder="Ask anything about your database..." multiline maxRows={4} disabled={loading} />
        <Button variant="contained" onClick={handleSend} disabled={loading || !input.trim()} sx={{ minWidth:56 }}>
          {loading ? <CircularProgress size={22} /> : <SendIcon />}
        </Button>
      </Box>
    </Box>
  );
}
