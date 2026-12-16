import { useEffect, useState } from 'react';
import {
  DeleteOutlined,
  EditOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Input,
  Popconfirm,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
} from 'antd';
import type { TableProps } from 'antd';
import { useAuthStore } from '@/app/authStore';
import { supplierApi, type SupplierResponse } from '@/features/suppliers/supplierApi';
import { SupplierFormModal } from '@/features/suppliers/SupplierFormModal';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatDateTime } from '@/shared/utils/format';
import { resolveTableQueryParams } from '@/shared/utils/table';

const DEFAULT_SORT = 'createdAt,desc';

export function SupplierListPage() {
  const [searchInput, setSearchInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [includeInactive, setIncludeInactive] = useState(false);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState(DEFAULT_SORT);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingSupplier, setEditingSupplier] = useState<SupplierResponse | null>(null);
  const [deletingId, setDeletingId] = useState<number | null>(null);

  const isAdmin = useAuthStore((state) => state.isAdmin);
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = searchInput.trim();
      setKeyword((prev) => {
        if (prev !== trimmed) {
          setPage(0);
        }
        return trimmed;
      });
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  const suppliersQuery = useQuery({
    queryKey: ['suppliers', { keyword, includeInactive: isAdmin ? includeInactive : false, page, size, sort }],
    queryFn: () =>
      supplierApi.listSuppliers({
        keyword: keyword || undefined,
        includeInactive: isAdmin ? includeInactive : false,
        page,
        size,
        sort,
      }),
    placeholderData: keepPreviousData,
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => supplierApi.deleteSupplier(id),
    onMutate: (id) => {
      setDeletingId(id);
    },
    onSuccess: () => {
      message.success('Đã vô hiệu hóa nhà cung cấp');
      void queryClient.invalidateQueries({ queryKey: ['suppliers'] });
    },
    onError: (error) => {
      message.error(extractErrorMessage(error, 'Không thể vô hiệu hóa nhà cung cấp'));
    },
    onSettled: () => {
      setDeletingId(null);
    },
  });

  const handleOpenCreate = () => {
    setEditingSupplier(null);
    setModalOpen(true);
  };

  const handleOpenEdit = (supplier: SupplierResponse) => {
    setEditingSupplier(supplier);
    setModalOpen(true);
  };

  const handleTableChange: TableProps<SupplierResponse>['onChange'] = (pagination, _filters, sorter) => {
    const next = resolveTableQueryParams(pagination, sorter, size, DEFAULT_SORT);
    setPage(next.page);
    setSize(next.size);
    setSort(next.sort);
  };

  const baseColumns: NonNullable<TableProps<SupplierResponse>['columns']> = [
    {
      title: 'Mã NCC',
      dataIndex: 'code',
      key: 'code',
      sorter: true,
      width: 150,
      render: (code: string) => (
        <span className="font-mono-code font-semibold text-brand-navy">{code}</span>
      ),
    },
    {
      title: 'Tên nhà cung cấp',
      dataIndex: 'name',
      key: 'name',
      sorter: true,
      minWidth: 220,
      render: (name: string, record) => (
        <div>
          <div className="font-medium text-slate-900">{name}</div>
          {record.address ? (
            <div className="mt-0.5 line-clamp-1 text-xs text-slate-500">{record.address}</div>
          ) : null}
        </div>
      ),
    },
    {
      title: 'Số điện thoại',
      dataIndex: 'phone',
      key: 'phone',
      sorter: true,
      width: 140,
      render: (phone: string | null) =>
        phone ? (
          <span className="tabular-nums text-slate-700">{phone}</span>
        ) : (
          <span className="text-slate-400">—</span>
        ),
    },
    {
      title: 'Email',
      dataIndex: 'email',
      key: 'email',
      width: 200,
      render: (email: string | null) =>
        email ? <span className="text-slate-700">{email}</span> : <span className="text-slate-400">—</span>,
    },
    {
      title: 'Mã số thuế',
      dataIndex: 'taxCode',
      key: 'taxCode',
      sorter: true,
      width: 140,
      render: (taxCode: string | null) =>
        taxCode ? (
          <span className="font-mono-code text-slate-700">{taxCode}</span>
        ) : (
          <span className="text-slate-400">—</span>
        ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'isActive',
      key: 'isActive',
      sorter: true,
      width: 150,
      render: (isActive: boolean) => (
        <Tag color={isActive ? 'success' : 'default'} className="!m-0">
          {isActive ? 'Đang hoạt động' : 'Ngừng hợp tác'}
        </Tag>
      ),
    },
    {
      title: 'Ngày tạo',
      dataIndex: 'createdAt',
      key: 'createdAt',
      sorter: true,
      width: 160,
      render: (value: string) => (
        <span className="tabular-nums text-slate-600">{formatDateTime(value)}</span>
      ),
    },
  ];

  const columns: NonNullable<TableProps<SupplierResponse>['columns']> = isAdmin
    ? [
        ...baseColumns,
        {
          title: 'Thao tác',
          key: 'actions',
          align: 'center',
          width: 120,
          fixed: 'right',
          render: (_value, record) => (
            <Space size={4}>
              <Tooltip title="Chỉnh sửa nhà cung cấp">
                <Button
                  type="text"
                  size="small"
                  icon={<EditOutlined />}
                  onClick={() => handleOpenEdit(record)}
                  aria-label={`Sửa ${record.code}`}
                />
              </Tooltip>
              {record.isActive ? (
                <Popconfirm
                  title="Vô hiệu hóa nhà cung cấp?"
                  description={`Nhà cung cấp ${record.code} sẽ chuyển sang ngừng hoạt động (xóa mềm) và giữ nguyên lịch sử phiếu nhập.`}
                  okText="Vô hiệu hóa"
                  cancelText="Hủy"
                  okButtonProps={{ danger: true }}
                  onConfirm={() => deleteMutation.mutate(record.id)}
                >
                  <Tooltip title="Ngừng hợp tác (xóa mềm)">
                    <Button
                      type="text"
                      size="small"
                      danger
                      icon={<DeleteOutlined />}
                      loading={deletingId === record.id && deleteMutation.isPending}
                      aria-label={`Vô hiệu hóa ${record.code}`}
                    />
                  </Tooltip>
                </Popconfirm>
              ) : (
                <Tooltip title="Nhà cung cấp đã ngừng hoạt động">
                  <Button type="text" size="small" icon={<DeleteOutlined />} disabled />
                </Tooltip>
              )}
            </Space>
          ),
        },
      ]
    : baseColumns;

  return (
    <div>
      <PageHeader
        title="Quản lý Nhà cung cấp"
        subtitle="Danh mục nhà cung cấp phục vụ nhập kho thủ công và đối khớp hóa đơn AI Vision."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-04
          </Tag>
        }
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void suppliersQuery.refetch()}
              loading={suppliersQuery.isFetching}
            >
              Làm mới
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={handleOpenCreate}>
              Thêm nhà cung cấp
            </Button>
          </Space>
        }
      />

      <Card className="mb-4 border-slate-200 shadow-xs">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <Input
            allowClear
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            onPressEnter={() => {
              setKeyword(searchInput.trim());
              setPage(0);
            }}
            prefix={<SearchOutlined className="text-slate-400" />}
            placeholder="Tìm theo mã NCC, tên công ty, SĐT hoặc mã số thuế..."
            className="w-full sm:max-w-md"
          />

          {isAdmin ? (
            <label className="flex cursor-pointer items-center gap-2 text-sm text-slate-600">
              <Switch
                checked={includeInactive}
                onChange={(checked) => {
                  setIncludeInactive(checked);
                  setPage(0);
                }}
                size="small"
              />
              <span>Hiển thị NCC ngừng hợp tác</span>
            </label>
          ) : null}
        </div>
      </Card>

      {suppliersQuery.isError ? (
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải danh sách nhà cung cấp"
          description={extractErrorMessage(suppliersQuery.error)}
        />
      ) : null}

      <Card className="border-slate-200 shadow-xs" styles={{ body: { padding: 0 } }}>
        <Table<SupplierResponse>
          rowKey="id"
          columns={columns}
          dataSource={suppliersQuery.data?.items ?? []}
          loading={suppliersQuery.isLoading}
          onChange={handleTableChange}
          scroll={{ x: 1020 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: suppliersQuery.data?.totalElements ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50'],
            showTotal: (total, range) =>
              total > 0 ? `${range[0]}–${range[1]} / ${total} nhà cung cấp` : '0 nhà cung cấp',
          }}
        />
      </Card>

      <SupplierFormModal
        open={modalOpen}
        supplier={editingSupplier}
        onCancel={() => setModalOpen(false)}
      />
    </div>
  );
}
