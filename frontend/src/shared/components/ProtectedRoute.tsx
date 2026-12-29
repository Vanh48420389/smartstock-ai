import type { ReactNode } from 'react';
import { Button, Result } from 'antd';
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import type { Role } from '@/shared/types/api';

export interface ProtectedRouteProps {
  requiredRole?: Role;
  children?: ReactNode;
}

export function ProtectedRoute({ requiredRole, children }: ProtectedRouteProps) {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const user = useAuthStore((state) => state.user);
  const location = useLocation();
  const navigate = useNavigate();

  if (!isAuthenticated || !user) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (requiredRole && user.role !== requiredRole) {
    return (
      <div className="flex min-h-[60vh] items-center justify-center p-6">
        <Result
          status="403"
          title="403 — Không có quyền truy cập"
          subTitle="Chức năng này chỉ dành cho Quản trị viên (ADMIN). Tài khoản Nhân viên (STAFF) không được phép truy cập."
          extra={
            <Button type="primary" onClick={() => navigate('/products', { replace: true })}>
              Quay về trang Sản phẩm
            </Button>
          }
        />
      </div>
    );
  }

  return children ? <>{children}</> : <Outlet />;
}
