import { createTheme } from '@mui/material/styles';
export const disTheme = createTheme({
  palette: {
    mode: 'dark',
    primary:   { main: '#1565C0' },
    secondary: { main: '#00BCD4' },
    background: { default: '#0a0a0f', paper: '#12121a' },
  },
  typography: { fontFamily: '"Inter","Roboto","Helvetica","Arial",sans-serif', h5: { fontWeight: 600 } },
  shape: { borderRadius: 8 },
});
