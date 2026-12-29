import { useState } from 'react';
import { PlusOutlined, ReloadOutlined, TeamOutlined } from '@ant-design/icons';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
} from 'antd';
import type { TableProps } from 'antd';
import type { SorterResult } from 'antd/es/table/interface';
import { useAuthStore } from '@/app/authStore';
import { authApi, type CreateUserPayload } from '@/features/auth/authApi';
import { PageHeader } from '@/shared/components/PageHeader';
import type { Role, UserDto } from '@/shared/types/api';
import { extractErrorMessage, formatDateTime } from '@/shared/utils/format';

interface CreateUserFormValues {
  username: string;
  fullName: string;
  email?: string;
  password: string;
  role: Role;
}

const DEFAULT_SORT = 'createdAt,desc';

export function UserManagementPage() {
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState(DEFAULT_SORT);
  const [modalOpen, setModalOpen] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [togglingUserId, setTogglingUserId] = useState<number | null>(null);

  const [form] = Form.useForm<CreateUserFormValues>();
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const currentUser = useAuthStore((state) => state.user);

  const usersQuery = useQuery({
    queryKey: ['users', { page, size, sort }],
    queryFn: () => authApi.listUsers({ page, size, sort }),
    placeholderData: keepPreviousData,
  });

  const createUserMutation = useMutation({
    mutationFn: (payload: CreateUserPayload) => authApi.createUser(payload),
    onSuccess: (createdUser) => {
      setCreateError(null);
      setModalOpen(false);
      form.resetFields();
      message.success(`Đã tạo tài khoản @${createdUser.username} thành công`);
      void queryClient.invalidateQueries({ queryKey: ['users'] });
    },
    onError: (error) => {
      setCreateError(extractErrorMessage(error, 'Không thể tạo tài khoản. Vui lòng kiểm tra lại.'));
    },
  });

  const toggleStatusMutation = useMutation({
    mutationFn: ({ id, isActive }: { id: number; isActive: boolean }) =>
      authApi.updateUserStatus(id, isActive),
    onMutate: ({ id }) => {
      setTogglingUserId(id);
    },
    onSuccess: (updatedUser) => {
      message.success(
        updatedUser.isActive
          ? `Đã mở khóa tài khoản @${updatedUser.username}`
          : `Đã khóa tài khoản @${updatedUser.username}`
      );
      void queryClient.invalidateQueries({ queryKey: ['users'] });
    },
    onError: (error) => {
      message.error(extractErrorMessage(error, 'Không thể cập nhật trạng thái tài khoản'));
    },
    onSettled: () => {
      setTogglingUserId(null);
    },
  });

  const handleOpenCreateModal = () => {
    setCreateError(null);
    form.resetFields();
    form.setFieldsValue({ role: 'STAFF' });
    setModalOpen(true);
  };

  const handleCloseCreateModal = () => {
    setCreateError(null);
    setModalOpen(false);
  };

  const handleCreateSubmit = (values: CreateUserFormValues) => {
    setCreateError(null);
    const trimmedEmail = values.email?.trim();
    createUserMutation.mutate({
      username: values.username.trim(),
      fullName: values.fullName.trim(),
      email: trimmedEmail && trimmedEmail.length > 0 ? trimmedEmail : null,
      password: values.password,
      role: values.role,
    });
  };

  const handleTableChange: TableProps<UserDto>['onChange'] = (pagination, _filters, sorter) => {
    const nextPage = Math.max(0, (pagination.current ?? 1) - 1);
    const nextSize = pagination.pageSize ?? 20;

    let nextSort = DEFAULT_SORT;
    const singleSorter = Array.isArray(sorter)
      ? (sorter[0] as SorterResult<UserDto> | undefined)
      : (sorter as SorterResult<UserDto>);
    if (singleSorter?.field && singleSorter.order) {
      const direction = singleSorter.order === 'ascend' ? 'asc' : 'desc';
      nextSort = `${String(singleSorter.field)},${direction}`;
    }

    setPage(nextSize !== size ? 0 : nextPage);
    setSize(nextSize);
    setSort(nextSort);
  };

  const columns: TableProps<UserDto>['columns'] = [
    {
      title: 'Tên đăng nhập',
      dataIndex: 'username',
      key: 'username',
      sorter: true,
      width: 190,
      render: (username: string, record) => (
        <div className="flex items-center gap-2">
          <span className="font-mono-code font-medium text-slate-900">@{username}</span>
          {currentUser?.id === record.id ? (
            <Tag color="geekblue" className="!m-0 text-[11px]">
              Bạn
            </Tag>
          ) : null}
        </div>
      ),
    },
    {
      title: 'Họ và tên',
      dataIndex: 'fullName',
      key: 'fullName',
      sorter: true,
      render: (fullName: string) => <span className="font-medium text-slate-900">{fullName}</span>,
    },
    {
      title: 'Email',
      dataIndex: 'email',
      key: 'email',
      render: (email: string | null) =>
        email ? (
          <span className="text-slate-700">{email}</span>
        ) : (
          <span className="text-slate-400">—</span>
        ),
    },
    {
      title: 'Vai trò',
      dataIndex: 'role',
      key: 'role',
      sorter: true,
      width: 145,
      render: (role: Role) => (
        <Tag color={role === 'ADMIN' ? 'blue' : 'cyan'} className="!m-0 font-medium">
          {role === 'ADMIN' ? 'Quản trị viên' : 'Nhân viên kho'}
        </Tag>
      ),
    },
    {
      title: 'Đăng nhập gần nhất',
      dataIndex: 'lastLoginAt',
      key: 'lastLoginAt',
      sorter: true,
      width: 170,
      render: (value: string | null) => (
        <span className="tabular-nums text-slate-600">{formatDateTime(value)}</span>
      ),
    },
    {
      title: 'Ngày tạo',
      dataIndex: 'createdAt',
      key: 'createdAt',
      sorter: true,
      width: 165,
      render: (value: string) => (
        <span className="tabular-nums text-slate-600">{formatDateTime(value)}</span>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'isActive',
      key: 'isActive',
      sorter: true,
      width: 140,
      render: (isActive: boolean) => (
        <Tag color={isActive ? 'success' : 'default'} className="!m-0">
          {isActive ? 'Đang hoạt động' : 'Đã khóa'}
        </Tag>
      ),
    },
    {
      title: 'Kích hoạt',
      key: 'action',
      align: 'center',
      width: 110,
      render: (_value, record) => {
        const isSelf = currentUser?.id === record.id;
        const nextStatus = !record.isActive;
        const isUpdating = togglingUserId === record.id && toggleStatusMutation.isPending;

        if (isSelf && record.isActive) {
          return (
            <Tooltip title="Không thể tự vô hiệu hóa tài khoản quản trị đang đăng nhập">
              <span>
                <Switch checked={record.isActive} disabled size="small" />
              </span>
            </Tooltip>
          );
        }

        return (
          <Popconfirm
            title={nextStatus ? 'Mở khóa tài khoản?' : 'Khóa tài khoản nhân viên?'}
            description={
              nextStatus
                ? `Cho phép @${record.username} đăng nhập lại vào hệ thống.`
                : `Tài khoản @${record.username} sẽ bị chặn đăng nhập và làm mới token.`
            }
            okText={nextStatus ? 'Mở khóa' : 'Khóa tài khoản'}
            cancelText="Hủy"
            okButtonProps={{ danger: !nextStatus }}
            onConfirm={() => toggleStatusMutation.mutate({ id: record.id, isActive: nextStatus })}
          >
            <Switch
              checked={record.isActive}
              loading={isUpdating}
              size="small"
              aria-label={`Đổi trạng thái tài khoản ${record.username}`}
            />
          </Popconfirm>
        );
      },
    },
  ];

  return (
    <div>
      <PageHeader
        title="Quản lý tài khoản nhân viên"
        subtitle="Tạo tài khoản nhân viên kho và kiểm soát quyền truy cập theo vai trò ADMIN / STAFF."
        badge={
          <Tag icon={<TeamOutlined />} color="blue" className="!m-0">
            ADMIN
          </Tag>
        }
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void usersQuery.refetch()}
              loading={usersQuery.isFetching}
            >
              Làm mới
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={handleOpenCreateModal}>
              Thêm nhân viên
            </Button>
          </Space>
        }
      />

      {usersQuery.isError ? (
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải danh sách tài khoản"
          description={extractErrorMessage(usersQuery.error)}
        />
      ) : null}

      <Card className="border-slate-200 shadow-xs" styles={{ body: { padding: 0 } }}>
        <Table<UserDto>
          rowKey="id"
          columns={columns}
          dataSource={usersQuery.data?.items ?? []}
          loading={usersQuery.isLoading}
          onChange={handleTableChange}
          scroll={{ x: 960 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: usersQuery.data?.totalElements ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50'],
            showTotal: (total, range) =>
              total > 0 ? `${range[0]}–${range[1]} / ${total} tài khoản` : '0 tài khoản',
          }}
        />
      </Card>

      <Modal
        title="Thêm tài khoản nhân viên"
        open={modalOpen}
        onCancel={handleCloseCreateModal}
        onOk={() => form.submit()}
        okText="Tạo tài khoản"
        cancelText="Hủy"
        confirmLoading={createUserMutation.isPending}
        destroyOnHidden
        maskClosable={false}
      >
        {createError ? (
          <Alert
            role="alert"
            type="error"
            showIcon
            message="Tạo tài khoản thất bại"
            description={createError}
            className="mb-4"
          />
        ) : null}

        <Form<CreateUserFormValues>
          form={form}
          layout="vertical"
          validateTrigger={['onBlur', 'onSubmit']}
          initialValues={{ role: 'STAFF' }}
          onFinish={handleCreateSubmit}
        >
          <Form.Item
            name="username"
            label="Tên đăng nhập"
            rules={[
              { required: true, whitespace: true, message: 'Tên đăng nhập không được để trống' },
              { min: 3, max: 50, message: 'Tên đăng nhập phải từ 3 đến 50 ký tự' },
              {
                pattern: /^[A-Za-z0-9._-]+$/,
                message: 'Chỉ được chứa chữ cái, số và ký tự ., _, -',
              },
            ]}
          >
            <Input placeholder="VD: nhanvien.kho01" autoComplete="off" />
          </Form.Item>

          <Form.Item
            name="fullName"
            label="Họ và tên"
            rules={[
              { required: true, whitespace: true, message: 'Họ và tên không được để trống' },
              { max: 120, message: 'Họ và tên tối đa 120 ký tự' },
            ]}
          >
            <Input placeholder="VD: Trần Thị Bình" />
          </Form.Item>

          <Form.Item
            name="email"
            label="Email (tùy chọn)"
            rules={[
              { type: 'email', message: 'Email không đúng định dạng' },
              { max: 150, message: 'Email tối đa 150 ký tự' },
            ]}
          >
            <Input placeholder="binh.tran@smartstock.vn" />
          </Form.Item>

          <Form.Item
            name="password"
            label="Mật khẩu khởi tạo"
            rules={[
              { required: true, message: 'Mật khẩu không được để trống' },
              { min: 6, max: 100, message: 'Mật khẩu phải từ 6 đến 100 ký tự' },
            ]}
          >
            <Input.Password placeholder="Tối thiểu 6 ký tự" autoComplete="new-password" />
          </Form.Item>

          <Form.Item
            name="role"
            label="Vai trò hệ thống"
            rules={[{ required: true, message: 'Vui lòng chọn vai trò' }]}
          >
            <Select
              options={[
                { value: 'STAFF', label: 'Nhân viên kho (STAFF)' },
                { value: 'ADMIN', label: 'Quản trị viên (ADMIN)' },
              ]}
            />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
