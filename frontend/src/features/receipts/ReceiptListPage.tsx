import { useEffect, useState } from 'react';
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  EyeOutlined,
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
  DatePicker,
  Input,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
} from 'antd';
import type { TableProps } from 'antd';
import type { Dayjs } from 'dayjs';
import { useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import {
  canCancelReceipt,
  invalidateReceiptRelatedQueries,
  receiptApi,
  type ReceiptResponse,
} from '@/features/receipts/receiptApi';
import {
  ConfirmReceiptModal,
  ReceiptDetailDrawer,
} from '@/features/receipts/ReceiptDetailDrawer';
import { supplierApi } from '@/features/suppliers/supplierApi';
import { CancelDocumentModal } from '@/shared/components/CancelDocumentModal';
import {
  DocumentStatusTag,
  ReceiptSourceTag,
  type DocumentStatus,
  type ReceiptSource,
} from '@/shared/components/DocumentStatusTag';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatDate, formatDateTime, formatVnd } from '@/shared/utils/format';
import { matchesVietnameseSearch } from '@/shared/utils/inventoryMath';
import { resolveTableQueryParams } from '@/shared/utils/table';

const DEFAULT_SORT = 'createdAt,desc';

export function ReceiptListPage() {
  const [searchInput, setSearchInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [supplierId, setSupplierId] = useState<number | undefined>(undefined);
  const [status, setStatus] = useState<DocumentStatus | undefined>(undefined);
  const [source, setSource] = useState<ReceiptSource | undefined>(undefined);
  const [dateRange, setDateRange] = useState<[Dayjs | null, Dayjs | null] | null>(null);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState(DEFAULT_SORT);

  const [detailReceiptId, setDetailReceiptId] = useState<number | null>(null);
  const [confirmTarget, setConfirmTarget] = useState<ReceiptResponse | null>(null);
  const [cancelTarget, setCancelTarget] = useState<ReceiptResponse | null>(null);
  const [cancelError, setCancelError] = useState<unknown>(null);

  const navigate = useNavigate();
  const isAdmin = useAuthStore((state) => state.isAdmin);
  const user = useAuthStore((state) => state.user);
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

  const fromDate = dateRange?.[0]?.format('YYYY-MM-DD');
  const toDate = dateRange?.[1]?.format('YYYY-MM-DD');

  const receiptsQuery = useQuery({
    queryKey: [
      'stock-receipts',
      { keyword, supplierId, status, source, fromDate, toDate, page, size, sort },
    ],
    queryFn: () =>
      receiptApi.listReceipts({
        keyword: keyword || undefined,
        supplierId,
        status,
        source,
        fromDate,
        toDate,
        page,
        size,
        sort,
      }),
    placeholderData: keepPreviousData,
  });

  const suppliersQuery = useQuery({
    queryKey: ['suppliers', 'filter-options'],
    queryFn: () => supplierApi.listSuppliers({ includeInactive: true, size: 100, sort: 'name,asc' }),
    staleTime: 60_000,
  });

  const cancelMutation = useMutation({
    mutationFn: ({ id, cancelReason }: { id: number; cancelReason: string | null }) =>
      receiptApi.cancelReceipt(id, { cancelReason }),
    onSuccess: (cancelled) => {
      setCancelError(null);
      setCancelTarget(null);
      message.success(`Đã hủy phiếu nhập ${cancelled.receiptCode}`);
      invalidateReceiptRelatedQueries(queryClient, cancelled.id);
    },
    onError: (error) => {
      setCancelError(error);
    },
  });

  const handleResetFilters = () => {
    setSearchInput('');
    setKeyword('');
    setSupplierId(undefined);
    setStatus(undefined);
    setSource(undefined);
    setDateRange(null);
    setPage(0);
  };

  const handleTableChange: TableProps<ReceiptResponse>['onChange'] = (pagination, _filters, sorter) => {
    const next = resolveTableQueryParams(pagination, sorter, size, DEFAULT_SORT);
    setPage(next.page);
    setSize(next.size);
    setSort(next.sort);
  };

  const hasActiveFilters = Boolean(keyword || supplierId || status || source || fromDate || toDate);

  const columns: NonNullable<TableProps<ReceiptResponse>['columns']> = [
    {
      title: 'Mã phiếu',
      dataIndex: 'receiptCode',
      key: 'receiptCode',
      sorter: true,
      width: 170,
      render: (code: string, record) => (
        <button
          type="button"
          onClick={() => setDetailReceiptId(record.id)}
          className="font-mono-code cursor-pointer border-0 bg-transparent p-0 font-semibold text-brand-navy hover:underline"
        >
          {code}
        </button>
      ),
    },
    {
      title: 'Nhà cung cấp',
      dataIndex: 'supplierName',
      key: 'supplierName',
      minWidth: 210,
      render: (supplierName: string, record) => (
        <div>
          <div className="font-medium text-slate-900">{supplierName}</div>
          <div className="font-mono-code text-[11px] text-slate-500">{record.supplierCode}</div>
        </div>
      ),
    },
    {
      title: 'Số hóa đơn',
      dataIndex: 'invoiceNumber',
      key: 'invoiceNumber',
      width: 145,
      render: (invoiceNumber: string | null) =>
        invoiceNumber ? (
          <span className="font-mono-code text-slate-700">{invoiceNumber}</span>
        ) : (
          <span className="text-slate-400">—</span>
        ),
    },
    {
      title: 'Ngày nhập',
      dataIndex: 'receiptDate',
      key: 'receiptDate',
      sorter: true,
      width: 120,
      render: (value: string) => (
        <span className="tabular-nums text-slate-700">{formatDate(value)}</span>
      ),
    },
    {
      title: 'Nguồn',
      dataIndex: 'source',
      key: 'source',
      sorter: true,
      width: 115,
      render: (src: ReceiptSource) => <ReceiptSourceTag source={src} />,
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      sorter: true,
      width: 145,
      render: (docStatus: DocumentStatus) => <DocumentStatusTag status={docStatus} />,
    },
    {
      title: 'Số mặt hàng',
      key: 'itemCount',
      align: 'right',
      width: 110,
      render: (_value, record) => (
        <span className="tabular-nums text-slate-700">{record.items.length}</span>
      ),
    },
    {
      title: 'Tổng tiền',
      dataIndex: 'totalAmount',
      key: 'totalAmount',
      sorter: true,
      align: 'right',
      width: 150,
      render: (amount: number) => (
        <span className="tabular-nums font-semibold text-slate-900">{formatVnd(amount)}</span>
      ),
    },
    {
      title: 'Ngày tạo',
      dataIndex: 'createdAt',
      key: 'createdAt',
      sorter: true,
      width: 165,
      render: (value: string, record) => (
        <div>
          <div className="tabular-nums text-xs text-slate-700">{formatDateTime(value)}</div>
          {record.createdBy ? (
            <div className="text-[11px] text-slate-500">{record.createdBy}</div>
          ) : null}
        </div>
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      align: 'center',
      width: 135,
      fixed: 'right',
      render: (_value, record) => {
        const allowCancel = canCancelReceipt(record, isAdmin, user?.fullName);
        return (
          <Space size={4}>
            <Tooltip title="Xem chi tiết phiếu">
              <Button
                type="text"
                size="small"
                icon={<EyeOutlined />}
                onClick={() => setDetailReceiptId(record.id)}
                aria-label={`Chi tiết ${record.receiptCode}`}
              />
            </Tooltip>
            {record.status === 'DRAFT' ? (
              <Tooltip title="Xác nhận nhập kho">
                <Button
                  type="text"
                  size="small"
                  className="text-emerald-700"
                  icon={<CheckCircleOutlined />}
                  onClick={() => setConfirmTarget(record)}
                  aria-label={`Xác nhận ${record.receiptCode}`}
                />
              </Tooltip>
            ) : null}
            {allowCancel ? (
              <Tooltip title="Hủy phiếu nhập">
                <Button
                  type="text"
                  size="small"
                  danger
                  icon={<CloseCircleOutlined />}
                  onClick={() => {
                    setCancelError(null);
                    setCancelTarget(record);
                  }}
                  aria-label={`Hủy ${record.receiptCode}`}
                />
              </Tooltip>
            ) : null}
          </Space>
        );
      },
    },
  ];

  return (
    <div>
      <PageHeader
        title="Phiếu Nhập kho"
        subtitle="Tạo phiếu nhập thủ công, xác nhận tăng tồn kho và theo dõi chứng từ từ AI Scan."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-05
          </Tag>
        }
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void receiptsQuery.refetch()}
              loading={receiptsQuery.isFetching}
            >
              Làm mới
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/receipts/new')}>
              Tạo phiếu nhập
            </Button>
          </Space>
        }
      />

      <Card className="mb-4 border-slate-200 shadow-xs">
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-5">
          <Input
            allowClear
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            onPressEnter={() => {
              setKeyword(searchInput.trim());
              setPage(0);
            }}
            prefix={<SearchOutlined className="text-slate-400" />}
            placeholder="Mã phiếu, số HĐ, tên NCC..."
          />

          <Select<number>
            allowClear
            showSearch
            placeholder="Nhà cung cấp"
            value={supplierId}
            loading={suppliersQuery.isLoading}
            onChange={(val) => {
              setSupplierId(val);
              setPage(0);
            }}
            filterOption={(input, option) =>
              matchesVietnameseSearch(input, String(option?.label ?? ''))
            }
            options={(suppliersQuery.data?.items ?? []).map((sup) => ({
              value: sup.id,
              label: `${sup.code} — ${sup.name}`,
            }))}
          />

          <Select<DocumentStatus>
            allowClear
            placeholder="Trạng thái phiếu"
            value={status}
            onChange={(val) => {
              setStatus(val);
              setPage(0);
            }}
            options={[
              { value: 'DRAFT', label: 'Nháp (DRAFT)' },
              { value: 'CONFIRMED', label: 'Đã xác nhận' },
              { value: 'CANCELLED', label: 'Đã hủy' },
            ]}
          />

          <Select<ReceiptSource>
            allowClear
            placeholder="Nguồn tạo"
            value={source}
            onChange={(val) => {
              setSource(val);
              setPage(0);
            }}
            options={[
              { value: 'MANUAL', label: 'Nhập tay (MANUAL)' },
              { value: 'AI_SCAN', label: 'AI Vision (AI_SCAN)' },
            ]}
          />

          <div className="flex items-center gap-2">
            <DatePicker.RangePicker
              value={dateRange}
              format="DD/MM/YYYY"
              placeholder={['Từ ngày', 'Đến ngày']}
              className="w-full"
              onChange={(values) => {
                setDateRange(values);
                setPage(0);
              }}
            />
            {hasActiveFilters ? (
              <Button onClick={handleResetFilters}>Xóa lọc</Button>
            ) : null}
          </div>
        </div>
      </Card>

      {receiptsQuery.isError ? (
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải danh sách phiếu nhập kho"
          description={extractErrorMessage(receiptsQuery.error)}
        />
      ) : null}

      <Card className="border-slate-200 shadow-xs" styles={{ body: { padding: 0 } }}>
        <Table<ReceiptResponse>
          rowKey="id"
          columns={columns}
          dataSource={receiptsQuery.data?.items ?? []}
          loading={receiptsQuery.isLoading}
          onChange={handleTableChange}
          scroll={{ x: 1280 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: receiptsQuery.data?.totalElements ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50'],
            showTotal: (total, range) =>
              total > 0 ? `${range[0]}–${range[1]} / ${total} phiếu nhập` : '0 phiếu nhập',
          }}
        />
      </Card>

      <ReceiptDetailDrawer
        receiptId={detailReceiptId}
        open={detailReceiptId !== null}
        onClose={() => setDetailReceiptId(null)}
      />

      <ConfirmReceiptModal
        receipt={confirmTarget}
        open={confirmTarget !== null}
        onCancel={() => setConfirmTarget(null)}
      />

      <CancelDocumentModal
        open={cancelTarget !== null}
        title="Hủy phiếu nhập kho"
        documentCode={cancelTarget?.receiptCode ?? ''}
        warningText={
          cancelTarget?.status === 'CONFIRMED'
            ? 'Phiếu nhập đã xác nhận. Khi hủy, hệ thống sẽ tạo bút toán đảo trừ tồn kho tương ứng (từ chối nếu tồn hiện tại không đủ).'
            : 'Phiếu nháp sẽ chuyển sang trạng thái Đã hủy và không thể xác nhận lại.'
        }
        requireReason={cancelTarget?.status === 'CONFIRMED'}
        loading={cancelMutation.isPending}
        error={cancelError}
        onCancel={() => {
          setCancelError(null);
          setCancelTarget(null);
        }}
        onConfirm={(cancelReason) => {
          if (cancelTarget) {
            cancelMutation.mutate({ id: cancelTarget.id, cancelReason });
          }
        }}
      />
    </div>
  );
}
