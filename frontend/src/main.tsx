import { StrictMode } from 'react';
import { QueryClientProvider } from '@tanstack/react-query';
import { App as AntdApp, ConfigProvider } from 'antd';
import viVN from 'antd/locale/vi_VN';
import dayjs from 'dayjs';
import 'dayjs/locale/vi';
import { createRoot } from 'react-dom/client';
import { App as RootApp } from '@/App';
import { queryClient } from '@/app/queryClient';
import { smartStockTheme } from '@/app/theme';
import '@/index.css';

dayjs.locale('vi');

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <ConfigProvider locale={viVN} theme={smartStockTheme}>
        <AntdApp>
          <RootApp />
        </AntdApp>
      </ConfigProvider>
    </QueryClientProvider>
  </StrictMode>
);
