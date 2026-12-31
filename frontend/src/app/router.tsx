import { Button, Result } from 'antd';
import { createBrowserRouter, Navigate, useNavigate } from 'react-router-dom';
import { LowStockAlertPage } from '@/features/ai-alerts/LowStockAlertPage';
import { ReceiptScanPage } from '@/features/ai-scan/ReceiptScanPage';
import { LoginPage } from '@/features/auth/LoginPage';
import { UserManagementPage } from '@/features/auth/UserManagementPage';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import { IssueCreatePage } from '@/features/issues/IssueCreatePage';
import { IssueListPage } from '@/features/issues/IssueListPage';
import { StockMovementLedgerPage } from '@/features/movements/StockMovementLedgerPage';
import { ProductListPage } from '@/features/products/ProductListPage';
import { ReceiptCreatePage } from '@/features/receipts/ReceiptCreatePage';
import { ReceiptListPage } from '@/features/receipts/ReceiptListPage';
import { SupplierListPage } from '@/features/suppliers/SupplierListPage';
import { Warehouse3DPage } from '@/features/warehouse-3d/Warehouse3DPage';
import { MainLayout } from '@/shared/components/MainLayout';
import { ProtectedRoute } from '@/shared/components/ProtectedRoute';

function NotFoundPage() {
  const navigate = useNavigate();

  return (
    <div className="flex min-h-screen items-center justify-center bg-surface-canvas p-6">
      <Result
        status="404"
        title="404 — Không tìm thấy trang"
        subTitle="Đường dẫn bạn truy cập không tồn tại hoặc đã được thay đổi."
        extra={
          <Button type="primary" onClick={() => navigate('/', { replace: true })}>
            Về trang chính
          </Button>
        }
      />
    </div>
  );
}

export const router = createBrowserRouter(
  [
    {
      path: '/login',
      element: <LoginPage />,
    },
    {
      path: '/',
      element: (
        <ProtectedRoute>
          <MainLayout />
        </ProtectedRoute>
      ),
      children: [
        {
          index: true,
          element: <Navigate to="/dashboard" replace />,
        },
        {
          path: 'dashboard',
          element: <DashboardPage />,
        },
        {
          path: 'warehouse-3d',
          element: <Warehouse3DPage />,
        },
        {
          path: 'products',
          element: <ProductListPage />,
        },
        {
          path: 'suppliers',
          element: <SupplierListPage />,
        },
        {
          path: 'receipts',
          element: <ReceiptListPage />,
        },
        {
          path: 'receipts/new',
          element: <ReceiptCreatePage />,
        },
        {
          path: 'issues',
          element: <IssueListPage />,
        },
        {
          path: 'issues/new',
          element: <IssueCreatePage />,
        },
        {
          path: 'movements',
          element: <StockMovementLedgerPage />,
        },
        {
          path: 'ai/scan',
          element: <ReceiptScanPage />,
        },
        {
          path: 'ai/alerts',
          element: <LowStockAlertPage />,
        },
        {
          path: 'users',
          element: (
            <ProtectedRoute requiredRole="ADMIN">
              <UserManagementPage />
            </ProtectedRoute>
          ),
        },
      ],
    },
    {
      path: '*',
      element: <NotFoundPage />,
    },
  ],
  {
    future: {
      v7_relativeSplatPath: true,
      v7_fetcherPersist: true,
      v7_normalizeFormMethod: true,
      v7_partialHydration: true,
      v7_skipActionErrorRevalidation: true,
    },
  }
);
