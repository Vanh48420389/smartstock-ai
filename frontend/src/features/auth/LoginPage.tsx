import { useState } from 'react';
import {
  LineChartOutlined,
  LockOutlined,
  SafetyCertificateOutlined,
  ScanOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { useMutation } from '@tanstack/react-query';
import { Alert, App, Button, Card, Form, Input, Typography } from 'antd';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import { authApi, type LoginPayload } from '@/features/auth/authApi';
import { extractErrorMessage } from '@/shared/utils/format';

interface LocationState {
  from?: {
    pathname?: string;
    search?: string;
  };
}

const HIGHLIGHTS = [
  {
    icon: <SafetyCertificateOutlined className="text-lg text-teal-400" />,
    title: 'Khoá chống âm kho 3 lớp',
    description: 'Mọi giao dịch nhập xuất được xử lý ACID và ghi sổ cái tồn kho bất biến.',
  },
  {
    icon: <ScanOutlined className="text-lg text-teal-400" />,
    title: 'AI Vision nhập hóa đơn nhanh',
    description: 'Chụp hóa đơn nhà cung cấp, đối khớp sản phẩm song song trước khi chốt tồn.',
  },
  {
    icon: <LineChartOutlined className="text-lg text-teal-400" />,
    title: 'Dự báo & cảnh báo đứt hàng',
    description: 'Phân tích tốc độ bán 30 ngày, giải thích nguyên nhân và gợi ý số lượng nhập.',
  },
];

export function LoginPage() {
  const [form] = Form.useForm<LoginPayload>();
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const { message } = App.useApp();
  const navigate = useNavigate();
  const location = useLocation();

  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const setSession = useAuthStore((state) => state.setSession);

  const locationState = location.state as LocationState | null;
  const rawFrom = locationState?.from?.pathname;
  const targetRoute =
    rawFrom && rawFrom !== '/login'
      ? `${rawFrom}${locationState?.from?.search ?? ''}`
      : '/dashboard';

  const loginMutation = useMutation({
    mutationFn: authApi.login,
    onSuccess: (tokenResponse) => {
      setErrorMessage(null);
      setSession(tokenResponse);
      message.success(`Xin chào, ${tokenResponse.user.fullName}`);
      navigate(targetRoute, { replace: true });
    },
    onError: (error) => {
      setErrorMessage(extractErrorMessage(error, 'Đăng nhập thất bại. Vui lòng kiểm tra lại thông tin.'));
    },
  });

  if (isAuthenticated) {
    return <Navigate to={targetRoute} replace />;
  }

  const handleFinish = (values: LoginPayload) => {
    setErrorMessage(null);
    loginMutation.mutate({
      username: values.username.trim(),
      password: values.password,
    });
  };

  return (
    <div className="flex min-h-screen bg-surface-canvas">
      {/* Left Brand Showcase Panel (Desktop) */}
      <aside className="relative hidden w-[46%] flex-col justify-between overflow-hidden bg-brand-sider p-10 text-white lg:flex xl:p-14">
        <div
          className="pointer-events-none absolute inset-0 opacity-15"
          style={{
            backgroundImage:
              'radial-gradient(circle at 1px 1px, rgba(148, 163, 184, 0.45) 1px, transparent 0)',
            backgroundSize: '24px 24px',
          }}
        />

        <div className="relative z-10 flex items-center gap-3.5">
          <svg
            width="42"
            height="42"
            viewBox="0 0 36 36"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
            aria-hidden="true"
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
          <div>
            <div className="text-xl font-bold tracking-tight text-white">
              SmartStock <span className="text-teal-400">AI</span>
            </div>
            <div className="text-xs text-slate-400">Retail Warehouse Management</div>
          </div>
        </div>

        <div className="relative z-10 my-auto max-w-lg py-10">
          <span className="inline-block rounded-full border border-teal-500/30 bg-teal-500/10 px-3 py-1 text-xs font-medium text-teal-300">
            Vận hành kho bán lẻ SME
          </span>
          <h1 className="mt-4 text-3xl font-bold leading-snug tracking-tight text-white">
            Kiểm soát tồn kho chính xác, nhập liệu hóa đơn nhanh bằng AI
          </h1>
          <p className="mt-3 text-sm leading-relaxed text-slate-300">
            Nền tảng quản trị kho tập trung dành cho cửa hàng bán lẻ và siêu thị mini — kết nối dữ
            liệu tồn kho thời gian thực với trợ lý AI có con người kiểm duyệt.
          </p>

          <div className="mt-8 space-y-4">
            {HIGHLIGHTS.map((item) => (
              <div
                key={item.title}
                className="flex items-start gap-3.5 rounded-xl border border-slate-800 bg-slate-900/70 p-4"
              >
                <div className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-slate-800">
                  {item.icon}
                </div>
                <div>
                  <div className="text-sm font-semibold text-white">{item.title}</div>
                  <div className="mt-0.5 text-xs leading-relaxed text-slate-400">
                    {item.description}
                  </div>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="relative z-10 flex items-center justify-between border-t border-slate-800 pt-5 text-xs text-slate-400">
          <span>SmartStock AI Platform</span>
          <span className="font-mono-code">PostgreSQL • Spring Boot • React</span>
        </div>
      </aside>

      {/* Right Login Card */}
      <main className="flex flex-1 flex-col items-center justify-center p-4 sm:p-8">
        <div className="mb-6 flex items-center gap-2.5 lg:hidden">
          <svg
            width="36"
            height="36"
            viewBox="0 0 36 36"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
            aria-hidden="true"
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
          </svg>
          <span className="text-xl font-bold text-slate-900">
            SmartStock <span className="text-teal-600">AI</span>
          </span>
        </div>

        <Card className="w-full max-w-[430px] border-slate-200 shadow-sm">
          <div className="mb-6">
            <Typography.Title level={3} className="!mb-1 !text-2xl !font-bold !text-slate-900">
              Đăng nhập hệ thống
            </Typography.Title>
            <Typography.Text className="text-sm text-slate-500">
              Sử dụng tài khoản Quản trị viên hoặc Nhân viên kho để tiếp tục
            </Typography.Text>
          </div>

          {errorMessage ? (
            <Alert
              role="alert"
              type="error"
              showIcon
              message="Không thể đăng nhập"
              description={errorMessage}
              className="mb-5"
            />
          ) : null}

          <Form<LoginPayload>
            form={form}
            layout="vertical"
            size="large"
            validateTrigger={['onBlur', 'onSubmit']}
            onFinish={handleFinish}
            requiredMark={false}
          >
            <Form.Item
              name="username"
              label={<span className="font-medium text-slate-700">Tên đăng nhập</span>}
              rules={[
                { required: true, whitespace: true, message: 'Vui lòng nhập tên đăng nhập' },
                { min: 3, message: 'Tên đăng nhập tối thiểu 3 ký tự' },
              ]}
            >
              <Input
                prefix={<UserOutlined className="text-slate-400" />}
                placeholder="Nhập tên đăng nhập"
                autoComplete="username"
                autoFocus
              />
            </Form.Item>

            <Form.Item
              name="password"
              label={<span className="font-medium text-slate-700">Mật khẩu</span>}
              rules={[{ required: true, message: 'Vui lòng nhập mật khẩu' }]}
            >
              <Input.Password
                prefix={<LockOutlined className="text-slate-400" />}
                placeholder="Nhập mật khẩu"
                autoComplete="current-password"
              />
            </Form.Item>

            <Form.Item className="!mb-2 !mt-6">
              <Button
                type="primary"
                htmlType="submit"
                block
                size="large"
                loading={loginMutation.isPending}
                className="h-11 font-semibold"
              >
                Đăng nhập
              </Button>
            </Form.Item>
          </Form>
        </Card>
      </main>
    </div>
  );
}
