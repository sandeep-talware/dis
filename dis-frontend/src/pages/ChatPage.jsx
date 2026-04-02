import React from 'react';
import { Box, Typography } from '@mui/material';
import ChatPanel from '../components/chat/ChatPanel';
export default function ChatPage() {
  return (
    <Box sx={{ display:'flex', height:'100vh', flexDirection:'column' }}>
      <Typography variant="h5" sx={{ p:2, borderBottom: '1px solid rgba(255,255,255,0.1)' }}>
        Database Intelligence System
      </Typography>
      <ChatPanel />
    </Box>
  );
}
