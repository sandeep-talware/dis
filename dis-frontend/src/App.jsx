import React from 'react';
import { ThemeProvider, CssBaseline } from '@mui/material';
import { disTheme } from './theme/disTheme';
import ChatPage from './pages/ChatPage';

export default function App() {
  return (
    <ThemeProvider theme={disTheme}>
      <CssBaseline />
      <ChatPage />
    </ThemeProvider>
  );
}
