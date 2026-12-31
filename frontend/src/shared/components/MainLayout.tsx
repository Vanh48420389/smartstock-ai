import { useEffect, useMemo, useState } from 'react';
import {
  AlertOutlined,
  AppstoreOutlined,
  CompassOutlined,
  DashboardOutlined,
  ExportOutlined,
  HistoryOutlined,
  ImportOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuOutlined,
  MenuUnfoldOutlined,
  PlusOutlined,
  ScanOutlined,
  ShopOutlined,
  TeamOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Avatar, Button, Drawer, Dropdown, Layout, Menu, Tag, Tooltip } from 'antd';
import type { MenuProps } from 'antd';
import { MotionConfig, motion } from 'framer-motion';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import { authApi } from '@/features/auth/authApi';
import { BrandMark } from '@/shared/components/BrandMark';

const { Sider, Header, Content } = Layout;

function BrandLogo({ collapsed, onClick }: { collapsed: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label="Về trang Tổng quan kho"
      className="flex h-[60px] w-full cursor-pointer items-center gap-3 border-0 border-b border-solid border-slate-800 bg-transparent px-4 text-left transition-colors hover:bg-slate-800/50"
    >
      <BrandMark size={34} className="shrink-0" />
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
  '/warehouse-3d',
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
          {
            key: '/warehouse-3d',
            icon: <CompassOutlined />,
            label: 'Kho 3D (Digital Twin)',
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
    <MotionConfig reducedMotion="user">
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
        <Header className="sticky top-0 z-20 flex h-[60px] items-center justify-between border-b border-solid border-slate-200/80 bg-white/85 px-4 backdrop-blur-md sm:px-6">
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
            <div className="hidden items-center gap-1.5 md:flex">
              <Button
                size="small"
                type="primary"
                icon={<PlusOutlined />}
                onClick={() => navigate('/receipts/new')}
              >
                Nhập kho
              </Button>
              <Button
                size="small"
                icon={<ExportOutlined />}
                onClick={() => navigate('/issues/new')}
              >
                Xuất kho
              </Button>
              <Button
                size="small"
                icon={<ScanOutlined />}
                onClick={() => navigate('/ai/scan')}
                className="border-teal-300 text-teal-700 hover:!border-teal-500 hover:!text-teal-800"
              >
                Quét AI
              </Button>
            </div>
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
          <motion.div
            key={location.pathname}
            initial={{ opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.22, ease: [0.22, 1, 0.36, 1] }}
            className="mx-auto max-w-[1440px]"
          >
            <Outlet />
          </motion.div>
        </Content>
      </Layout>
      </Layout>
    </MotionConfig>
  );
}
