import { Button, Card, Empty, Result, Tag } from 'antd';
import { createBrowserRouter, Navigate, useNavigate } from 'react-router-dom';
import { LoginPage } from '@/features/auth/LoginPage';
import { UserManagementPage } from '@/features/auth/UserManagementPage';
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
        element: (
          <ModulePlaceholderPage
            screenId="SCR-03"
            title="Quản lý Sản phẩm"
            sprint="Sprint 1 • Task 6"
            description="Tra cứu SKU, tìm kiếm mờ tiếng Việt, lọc sản phẩm sắp hết và quản lý danh mục hàng hóa."
          />
        ),
      },
      {
        path: 'suppliers',
        element: (
          <ModulePlaceholderPage
            screenId="SCR-04"
            title="Quản lý Nhà cung cấp"
            sprint="Sprint 1 • Task 6"
            description="Quản lý thông tin liên hệ, mã số thuế nhà cung cấp phục vụ nhập kho và đối khớp AI."
          />
        ),
      },
      {
        path: 'receipts',
        element: (
          <ModulePlaceholderPage
            screenId="SCR-05"
            title="Phiếu Nhập kho"
            sprint="Sprint 1 • Task 6"
            description="Tạo phiếu nhập thủ công, xác nhận tăng tồn kho và theo dõi chứng từ từ AI Scan."
          />
        ),
      },
      {
        path: 'issues',
        element: (
          <ModulePlaceholderPage
            screenId="SCR-06"
            title="Phiếu Xuất kho / Bán hàng"
            sprint="Sprint 1 • Task 6"
            description="Lập phiếu xuất bán hàng với kiểm tra tồn khả dụng và cơ chế khóa chống âm kho."
          />
        ),
      },
      {
        path: 'movements',
        element: (
          <ModulePlaceholderPage
            screenId="SCR-09"
            title="Sổ cái Biến động Tồn kho"
            sprint="Sprint 1 • Task 6"
            description="Theo dõi lịch sử nhập, xuất, hoàn phiếu bất biến và điều chỉnh kiểm kê dành cho ADMIN."
          />
        ),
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
