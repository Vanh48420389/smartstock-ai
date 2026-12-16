import { Button, Card, Empty, Result, Tag } from 'antd';
import { createBrowserRouter, Navigate, useNavigate } from 'react-router-dom';
import { LoginPage } from '@/features/auth/LoginPage';
import { UserManagementPage } from '@/features/auth/UserManagementPage';
import { IssueCreatePage } from '@/features/issues/IssueCreatePage';
import { IssueListPage } from '@/features/issues/IssueListPage';
import { StockMovementLedgerPage } from '@/features/movements/StockMovementLedgerPage';
import { ProductListPage } from '@/features/products/ProductListPage';
import { ReceiptCreatePage } from '@/features/receipts/ReceiptCreatePage';
import { ReceiptListPage } from '@/features/receipts/ReceiptListPage';
import { SupplierListPage } from '@/features/suppliers/SupplierListPage';
import { MainLayout } from '@/shared/components/MainLayout';
import { PageHeader } from '@/shared/components/PageHeader';
import { ProtectedRoute } from '@/shared/components/ProtectedRoute';

interface ModulePlaceholderProps {
  screenId: string;
  title: string;
  sprint: string;
  description: string;
}

function ModulePlaceholderPage({ screenId, title, sprint, description }: ModulePlaceholderProps) {
  return (
    <div>
      <PageHeader
        title={title}
        subtitle={description}
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            {screenId}
          </Tag>
        }
      />
      <Card className="border-slate-200 shadow-xs">
        <Empty
          description={
            <div className="space-y-1 text-slate-600">
              <div className="font-medium text-slate-800">Phân hệ {title}</div>
              <div className="text-sm">
                Đã sẵn sàng khung định tuyến & API client. Giao diện chi tiết được triển khai ở{' '}
                <span className="font-semibold text-brand-navy">{sprint}</span>.
              </div>
            </div>
          }
        />
      </Card>
    </div>
  );
}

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

export const router = createBrowserRouter([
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
        element: <Navigate to="/products" replace />,
      },
      {
        path: 'dashboard',
        element: (
          <ModulePlaceholderPage
            screenId="SCR-02"
            title="Tổng quan kho"
            sprint="Sprint 3"
            description="Thống kê KPI tồn kho theo phân quyền, biểu đồ nhập xuất 7–30 ngày và top mặt hàng sắp hết."
          />
        ),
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
        element: (
          <ModulePlaceholderPage
            screenId="SCR-07"
            title="Quét hóa đơn AI (Split-View)"
            sprint="Sprint 2"
            description="Tải ảnh hóa đơn để AI Vision trích xuất và kiểm duyệt đối khớp song song trước khi nhập kho."
          />
        ),
      },
      {
        path: 'ai/alerts',
        element: (
          <ModulePlaceholderPage
            screenId="SCR-08"
            title="Cảnh báo tồn kho AI"
            sprint="Sprint 2"
            description="Tổng hợp tốc độ bán 30 ngày, giải thích nguyên nhân sắp hết hàng và gợi ý đặt nhập."
          />
        ),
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
]);
