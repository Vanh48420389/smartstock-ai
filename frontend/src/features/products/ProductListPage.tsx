import { useEffect, useMemo, useState } from 'react';
import {
  DeleteOutlined,
  EditOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  AutoComplete,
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
import { useSearchParams } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import { productApi, type ProductResponse } from '@/features/products/productApi';
import { ProductFormModal } from '@/features/products/ProductFormModal';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatNumber, formatVnd } from '@/shared/utils/format';
import { resolveTableQueryParams } from '@/shared/utils/table';

const DEFAULT_SORT = 'createdAt,desc';

export function ProductListPage() {
  const [searchParams] = useSearchParams();
  const initialCategory = searchParams.get('category')?.trim() ?? '';
  const initialLowStock = searchParams.get('lowStockOnly') === 'true';

  const [searchInput, setSearchInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [categoryInput, setCategoryInput] = useState(initialCategory);
  const [category, setCategory] = useState(initialCategory);
  const [lowStockOnly, setLowStockOnly] = useState(initialLowStock);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState(DEFAULT_SORT);

  const [knownCategories, setKnownCategories] = useState<string[]>([]);
  const [modalOpen, setModalOpen] = useState(false);
  const [editingProduct, setEditingProduct] = useState<ProductResponse | null>(null);
  const [deletingId, setDeletingId] = useState<number | null>(null);

  const isAdmin = useAuthStore((state) => state.isAdmin);
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = searchInput.trim();
      if (trimmed !== keyword) {
        setKeyword(trimmed);
        setPage(0);
      }
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput, keyword]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = categoryInput.trim();
      if (trimmed !== category) {
        setCategory(trimmed);
        setPage(0);
      }
    }, 300);
    return () => window.clearTimeout(timer);
  }, [categoryInput, category]);

  const productsQuery = useQuery({
    queryKey: [
      'products',
      {
        keyword,
        category,
        lowStockOnly,
        includeInactive: isAdmin ? includeInactive : false,
        page,
        size,
        sort,
      },
    ],
    queryFn: () =>
      productApi.listProducts({
        keyword: keyword || undefined,
        category: category || undefined,
        lowStockOnly,
        includeInactive: isAdmin ? includeInactive : false,
        page,
        size,
        sort,
      }),
    placeholderData: keepPreviousData,
  });

  useEffect(() => {
    const items = productsQuery.data?.items;
    if (!items || items.length === 0) {
      return;
    }
    setKnownCategories((prev) => {
      const merged = new Set(prev);
      let changed = false;
      for (const item of items) {
        const cat = item.category?.trim();
        if (cat && !merged.has(cat)) {
          merged.add(cat);
          changed = true;
        }
      }
      return changed ? Array.from(merged).sort((a, b) => a.localeCompare(b, 'vi')) : prev;
    });
  }, [productsQuery.data?.items]);

  const categoryOptions = useMemo(
    () => knownCategories.map((cat) => ({ value: cat, label: cat })),
    [knownCategories]
  );

  const deleteMutation = useMutation({
    mutationFn: (id: number) => productApi.deleteProduct(id),
    onMutate: (id) => {
      setDeletingId(id);
    },
    onSuccess: () => {
      message.success('Đã ngừng kinh doanh sản phẩm (xóa mềm)');
      void queryClient.invalidateQueries({ queryKey: ['products'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
    },
    onError: (error) => {
      message.error(extractErrorMessage(error, 'Không thể ngừng kinh doanh sản phẩm'));
    },
    onSettled: () => {
      setDeletingId(null);
    },
  });

  const handleOpenCreate = () => {
    setEditingProduct(null);
    setModalOpen(true);
  };

  const handleOpenEdit = (product: ProductResponse) => {
    setEditingProduct(product);
    setModalOpen(true);
  };

  const handleTableChange: TableProps<ProductResponse>['onChange'] = (pagination, _filters, sorter) => {
    const next = resolveTableQueryParams(pagination, sorter, size, DEFAULT_SORT);
    setPage(next.page);
    setSize(next.size);
    setSort(next.sort);
  };

  const columns: NonNullable<TableProps<ProductResponse>['columns']> = [
    {
      title: 'SKU / Barcode',
      dataIndex: 'sku',
      key: 'sku',
      sorter: true,
      width: 170,
      render: (sku: string, record) => (
        <div>
          <div className="font-mono-code font-semibold text-brand-navy">{sku}</div>
          {record.barcode ? (
            <div className="font-mono-code mt-0.5 text-[11px] text-slate-500">{record.barcode}</div>
          ) : null}
        </div>
      ),
    },
    {
      title: 'Tên sản phẩm',
      dataIndex: 'name',
      key: 'name',
      sorter: true,
      minWidth: 230,
      render: (name: string, record) => (
        <div>
          <div className="font-medium text-slate-900">{name}</div>
          {record.category ? (
            <Tag className="!mt-1 !mr-0 text-[11px] text-slate-600">{record.category}</Tag>
          ) : null}
        </div>
      ),
    },
    {
      title: 'ĐVT',
      dataIndex: 'unit',
      key: 'unit',
      width: 85,
      render: (unit: string) => <span className="text-slate-700">{unit}</span>,
    },
    {
      title: 'Giá nhập',
      dataIndex: 'importPrice',
      key: 'importPrice',
      sorter: true,
      align: 'right',
      width: 140,
      render: (value: number) => (
        <span className="tabular-nums text-slate-700">{formatVnd(value)}</span>
      ),
    },
    {
      title: 'Giá bán',
      dataIndex: 'sellPrice',
      key: 'sellPrice',
      sorter: true,
      align: 'right',
      width: 145,
      render: (value: number, record) => (
        <div className="inline-flex items-center justify-end gap-1.5">
          {value < record.importPrice ? (
            <Tooltip title="Giá bán đang thấp hơn giá nhập">
              <WarningOutlined className="text-amber-600" />
            </Tooltip>
          ) : null}
          <span className="tabular-nums font-medium text-slate-900">{formatVnd(value)}</span>
        </div>
      ),
    },
    {
      title: 'Tồn kho',
      dataIndex: 'currentStock',
      key: 'currentStock',
      sorter: true,
      align: 'right',
      width: 110,
      render: (value: number, record) => {
        const colorClass =
          value <= 0
            ? 'text-red-600'
            : record.isLowStock
              ? 'text-amber-600'
              : 'text-emerald-700';
        return (
          <span className={`tabular-nums font-semibold ${colorClass}`}>
            {formatNumber(value)}
          </span>
        );
      },
    },
    {
      title: 'Ngưỡng tối thiểu',
      dataIndex: 'minStockThreshold',
      key: 'minStockThreshold',
      sorter: true,
      align: 'right',
      width: 140,
      render: (value: number) => (
        <span className="tabular-nums text-slate-600">{formatNumber(value)}</span>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'isActive',
      key: 'isActive',
      sorter: true,
      width: 155,
      render: (isActive: boolean, record) => {
        if (!isActive) {
          return (
            <Tag color="default" className="!m-0">
              Ngừng kinh doanh
            </Tag>
          );
        }
        if (record.currentStock <= 0) {
          return (
            <Tag color="error" className="!m-0 font-medium">
              Hết hàng
            </Tag>
          );
        }
        if (record.isLowStock) {
          return (
            <Tag color="warning" className="!m-0 font-medium">
              Sắp hết hàng
            </Tag>
          );
        }
        return (
          <Tag color="success" className="!m-0">
            Đủ hàng
          </Tag>
        );
      },
    },
    {
      title: 'Thao tác',
      key: 'actions',
      align: 'center',
      width: isAdmin ? 115 : 80,
      fixed: 'right',
      render: (_value, record) => (
        <Space size={4}>
          <Tooltip title={isAdmin ? 'Chỉnh sửa sản phẩm' : 'Chỉnh sửa thông tin cơ bản'}>
            <Button
              type="text"
              size="small"
              icon={<EditOutlined />}
              onClick={() => handleOpenEdit(record)}
              aria-label={`Sửa ${record.sku}`}
            />
          </Tooltip>
          {isAdmin ? (
            record.isActive ? (
              <Popconfirm
                title="Ngừng kinh doanh sản phẩm?"
                description={`Sản phẩm ${record.sku} sẽ được xóa mềm (isActive = false) và bảo toàn lịch sử phiếu nhập/xuất.`}
                okText="Ngừng KD"
                cancelText="Hủy"
                okButtonProps={{ danger: true }}
                onConfirm={() => deleteMutation.mutate(record.id)}
              >
                <Tooltip title="Ngừng kinh doanh (xóa mềm)">
                  <Button
                    type="text"
                    size="small"
                    danger
                    icon={<DeleteOutlined />}
                    loading={deletingId === record.id && deleteMutation.isPending}
                    aria-label={`Ngừng kinh doanh ${record.sku}`}
                  />
                </Tooltip>
              </Popconfirm>
            ) : (
              <Tooltip title="Sản phẩm đã ngừng kinh doanh">
                <Button type="text" size="small" icon={<DeleteOutlined />} disabled />
              </Tooltip>
            )
          ) : null}
        </Space>
      ),
    },
  ];

  return (
    <div>
      <PageHeader
        title="Quản lý Sản phẩm"
        subtitle="Tra cứu SKU, tìm kiếm mờ tiếng Việt, theo dõi tồn kho hiện tại và ngưỡng cảnh báo tối thiểu."
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void productsQuery.refetch()}
              loading={productsQuery.isFetching}
            >
              Làm mới
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={handleOpenCreate}>
              Thêm sản phẩm
            </Button>
          </Space>
        }
      />

      <Card className="mb-4 border-slate-200 shadow-xs">
        <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
          <div className="flex flex-1 flex-col gap-3 sm:flex-row sm:items-center">
            <Input
              allowClear
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              onPressEnter={() => {
                setKeyword(searchInput.trim());
                setPage(0);
              }}
              prefix={<SearchOutlined className="text-slate-400" />}
              placeholder="Tìm theo SKU, barcode hoặc tên sản phẩm..."
              className="w-full sm:max-w-sm"
            />

            <AutoComplete
              allowClear
              value={categoryInput}
              options={categoryOptions}
              onChange={(val) => setCategoryInput(val ?? '')}
              onSelect={(val) => {
                setCategoryInput(val);
                setCategory(val.trim());
                setPage(0);
              }}
              placeholder="Lọc theo danh mục..."
              className="w-full sm:w-52"
              filterOption={(inputValue, option) =>
                String(option?.value ?? '')
                  .toLowerCase()
                  .includes(inputValue.trim().toLowerCase())
              }
            />
          </div>

          <div className="flex flex-wrap items-center gap-5">
            <label className="flex cursor-pointer items-center gap-2 text-sm text-slate-700">
              <Switch
                checked={lowStockOnly}
                onChange={(checked) => {
                  setLowStockOnly(checked);
                  setPage(0);
                }}
                size="small"
              />
              <span>Chỉ hiện SP sắp hết</span>
            </label>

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
                <span>Hiện SP ngừng KD</span>
              </label>
            ) : null}
          </div>
        </div>
      </Card>

      {productsQuery.isError ? (
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải danh sách sản phẩm"
          description={extractErrorMessage(productsQuery.error)}
        />
      ) : null}

      <Card className="border-slate-200 shadow-xs" styles={{ body: { padding: 0 } }}>
        <Table<ProductResponse>
          rowKey="id"
          columns={columns}
          dataSource={productsQuery.data?.items ?? []}
          loading={productsQuery.isLoading}
          onChange={handleTableChange}
          scroll={{ x: 1180 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: productsQuery.data?.totalElements ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50'],
            showTotal: (total, range) =>
              total > 0 ? `${range[0]}–${range[1]} / ${total} sản phẩm` : '0 sản phẩm',
          }}
        />
      </Card>

      <ProductFormModal
        open={modalOpen}
        product={editingProduct}
        onCancel={() => setModalOpen(false)}
      />
    </div>
  );
}
