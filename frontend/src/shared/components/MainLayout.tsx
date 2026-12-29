import { useEffect, useMemo, useState } from 'react';
import {
  AlertOutlined,
  AppstoreOutlined,
  DashboardOutlined,
  ExportOutlined,
  HistoryOutlined,
  ImportOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuOutlined,
  MenuUnfoldOutlined,
  ScanOutlined,
  ShopOutlined,
  TeamOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Avatar, Button, Drawer, Dropdown, Layout, Menu, Tag, Tooltip } from 'antd';
import type { MenuProps } from 'antd';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import { authApi } from '@/features/auth/authApi';

const { Sider, Header, Content } = Layout;

function BrandLogo({ collapsed, onClick }: { collapsed: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label="Về trang Tổng quan kho"
      className="flex h-[60px] w-full cursor-pointer items-center gap-3 border-0 border-b border-solid border-slate-800 bg-transparent px-4 text-left transition-colors hover:bg-slate-800/50"
    >
      <svg
        width="34"
        height="34"
        viewBox="0 0 36 36"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
        className="shrink-0"
      >
        <rect width="36" height="36" rx="9" fill="#1E3A5F" />
        <path
          d="M18 7L27 12.2V23.8L18 29L9 23.8V12.2L18 7Z"
          stroke="#2DD4BF"
          strokeWidth="2.1"
          strokeLinejoin="round"
        />
        <path
          d="M9 12.2L18 17.4L27 12.2M18 17.4V29"
          stroke="#F8FAFC"
          strokeWidth="1.9"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        <circle cx="27" cy="11.5" r="2.6" fill="#2DD4BF" />
      </svg>
      {!collapsed ? (
        <div className="min-w-0 leading-tight">
          <div className="truncate text-[15px] font-semibold tracking-tight text-white">
            SmartStock <span className="text-teal-400">AI</span>
          </div>
          <div className="truncate text-[11px] font-normal text-slate-400">Quản lý kho bán lẻ</div>
        </div>
      ) : null}
    </button>
  );
}

const ROUTE_KEYS = [
  '/dashboard',
  '/products',
  '/suppliers',
  '/receipts',
  '/issues',
  '/movements',
  '/ai/scan',
  '/ai/alerts',
  '/users',
] as const;

function resolveSelectedMenuKey(pathname: string): string {
  const matched = ROUTE_KEYS.find((route) => pathname === route || pathname.startsWith(`${route}/`));
  return matched ?? '/dashboard';
}

export function MainLayout() {
  const [collapsed, setCollapsed] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();

  const user = useAuthStore((state) => state.user);
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const isAdmin = useAuthStore((state) => state.isAdmin);
  const updateUser = useAuthStore((state) => state.updateUser);
  const clearSession = useAuthStore((state) => state.clearSession);

  const meQuery = useQuery({
    queryKey: ['auth', 'me'],
    queryFn: authApi.getMe,
    enabled: isAuthenticated,
    staleTime: 5 * 60_000,
  });

  useEffect(() => {
    if (meQuery.data) {
      updateUser(meQuery.data);
    }
  }, [meQuery.data, updateUser]);

  const selectedKey = resolveSelectedMenuKey(location.pathname);

  const menuItems = useMemo<MenuProps['items']>(() => {
    const items: NonNullable<MenuProps['items']> = [
      {
        type: 'group',
        label: collapsed ? '' : 'TỔNG QUAN',
        children: [
          {
            key: '/dashboard',
            icon: <DashboardOutlined />,
            label: 'Tổng quan kho',
          },
        ],
      },
      {
        type: 'group',
        label: collapsed ? '' : 'KHO & DANH MỤC',
        children: [
          {
            key: '/products',
            icon: <AppstoreOutlined />,
            label: 'Sản phẩm',
          },
          {
            key: '/suppliers',
            icon: <ShopOutlined />,
            label: 'Nhà cung cấp',
          },
          {
            key: '/receipts',
            icon: <ImportOutlined />,
            label: 'Phiếu nhập kho',
          },
          {
            key: '/issues',
            icon: <ExportOutlined />,
            label: 'Phiếu xuất kho',
          },
          {
            key: '/movements',
            icon: <HistoryOutlined />,
            label: 'Sổ cái tồn kho',
          },
        ],
      },
      {
        type: 'group',
        label: collapsed ? '' : 'TRỢ LÝ AI',
        children: [
          {
            key: '/ai/scan',
            icon: <ScanOutlined />,
            label: 'Quét hóa đơn AI',
          },
          {
            key: '/ai/alerts',
            icon: <AlertOutlined />,
            label: 'Cảnh báo tồn kho AI',
          },
        ],
      },
    ];

    if (isAdmin) {
      items.push({
        type: 'group',
        label: collapsed ? '' : 'QUẢN TRỊ HỆ THỐNG',
        children: [
          {
            key: '/users',
            icon: <TeamOutlined />,
            label: 'Quản lý nhân viên',
          },
        ],
      });
    }

    return items;
  }, [collapsed, isAdmin]);

  const handleBrandClick = () => {
    navigate('/dashboard');
    setMobileMenuOpen(false);
  };

  const handleMenuSelect: MenuProps['onClick'] = ({ key }) => {
    navigate(key);
    setMobileMenuOpen(false);
  };

  const handleLogout = () => {
    clearSession();
    queryClient.clear();
    navigate('/login', { replace: true });
  };

  const userDropdownItems: MenuProps['items'] = [
    {
      key: 'profile-summary',
      disabled: true,
      label: (
        <div className="py-0.5">
          <div className="font-medium text-slate-900">{user?.fullName ?? 'Người dùng'}</div>
          <div className="font-mono-code text-xs text-slate-500">@{user?.username}</div>
        </div>
      ),
    },
    { type: 'divider' },
    {
      key: 'logout',
      icon: <LogoutOutlined />,
      danger: true,
      label: 'Đăng xuất',
      onClick: handleLogout,
    },
  ];

  const navigationMenu = (
    <Menu
      theme="dark"
      mode="inline"
      selectedKeys={[selectedKey]}
      items={menuItems}
      onClick={handleMenuSelect}
      className="border-r-0 py-2"
    />
  );

  return (
    <Layout className="min-h-screen bg-surface-canvas">
      {/* Desktop Sider */}
      <Sider
        width={248}
        collapsedWidth={76}
        collapsible
        trigger={null}
        collapsed={collapsed}
        className="hidden border-r border-slate-800 lg:block"
      >
        <div className="sticky top-0 flex h-screen flex-col">
          <BrandLogo collapsed={collapsed} onClick={handleBrandClick} />
          <div className="flex-1 overflow-y-auto">{navigationMenu}</div>
          {!collapsed ? (
            <div className="border-t border-slate-800 px-4 py-3 text-xs text-slate-400">
              <div className="flex items-center justify-between">
                <span>Phiên bản</span>
                <span className="font-mono-code text-slate-300">v1.0</span>
              </div>
            </div>
          ) : null}
        </div>
      </Sider>

      {/* Mobile Navigation Drawer */}
      <Drawer
        placement="left"
        width={260}
        open={mobileMenuOpen}
        onClose={() => setMobileMenuOpen(false)}
        styles={{
          body: { padding: 0, backgroundColor: '#0F172A' },
          header: { display: 'none' },
        }}
      >
        <BrandLogo collapsed={false} onClick={handleBrandClick} />
        {navigationMenu}
      </Drawer>

      <Layout>
        <Header className="sticky top-0 z-20 flex h-[60px] items-center justify-between border-b border-slate-200 bg-white px-4 sm:px-6">
          <div className="flex items-center gap-2">
            <Button
              type="text"
              icon={<MenuOutlined />}
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Mở menu điều hướng"
              className="lg:hidden"
            />
            <Tooltip title={collapsed ? 'Mở rộng thanh điều hướng' : 'Thu gọn thanh điều hướng'}>
              <Button
                type="text"
                icon={collapsed ? <MenuUnfoldOutlined /> : <MenuFoldOutlined />}
                onClick={() => setCollapsed((prev) => !prev)}
                aria-label={collapsed ? 'Mở rộng menu' : 'Thu gọn menu'}
                className="hidden lg:inline-flex"
              />
            </Tooltip>
            <span className="hidden text-sm font-medium text-slate-500 sm:inline">
              Hệ thống Quản lý Kho Bán lẻ
            </span>
          </div>

          <div className="flex items-center gap-3">
            <Tag color={isAdmin ? 'blue' : 'cyan'} className="!m-0 font-medium">
              {isAdmin ? 'ADMIN • Quản trị viên' : 'STAFF • Nhân viên kho'}
            </Tag>

            <Dropdown menu={{ items: userDropdownItems }} trigger={['click']} placement="bottomRight">
              <button
                type="button"
                className="flex cursor-pointer items-center gap-2.5 rounded-lg border border-transparent bg-transparent px-2 py-1 text-left transition-colors hover:border-slate-200 hover:bg-slate-50"
              >
                <Avatar
                  size={32}
                  icon={<UserOutlined />}
                  className="bg-brand-navy text-white"
                />
                <div className="hidden leading-tight sm:block">
                  <div className="max-w-[160px] truncate text-sm font-medium text-slate-900">
                    {user?.fullName ?? 'Người dùng'}
                  </div>
                  <div className="font-mono-code text-[11px] text-slate-500">@{user?.username}</div>
                </div>
              </button>
            </Dropdown>
          </div>
        </Header>

        <Content className="p-4 sm:p-6">
          <div className="mx-auto max-w-[1440px]">
            <Outlet />
          </div>
        </Content>
      </Layout>
    </Layout>
  );
}
