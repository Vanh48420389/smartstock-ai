import { useEffect, useMemo, useState } from 'react';
import { EditOutlined, ReloadOutlined } from '@ant-design/icons';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import {
  Alert,
  Button,
  Card,
  DatePicker,
  Select,
  Space,
  Table,
  Tag,
} from 'antd';
import type { TableProps } from 'antd';
import type { Dayjs } from 'dayjs';
import { useAuthStore } from '@/app/authStore';
import { IssueDetailDrawer } from '@/features/issues/IssueDetailDrawer';
import { movementApi, type StockMovementResponse } from '@/features/movements/movementApi';
import { StockAdjustmentModal } from '@/features/movements/StockAdjustmentModal';
import { productApi, type ProductResponse } from '@/features/products/productApi';
import { ReceiptDetailDrawer } from '@/features/receipts/ReceiptDetailDrawer';
import {
  MOVEMENT_TYPE_META,
  MovementTypeTag,
  REFERENCE_TYPE_LABELS,
  type MovementType,
} from '@/shared/components/DocumentStatusTag';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatDateTime, formatNumber, formatVnd } from '@/shared/utils/format';
import { resolveTableQueryParams } from '@/shared/utils/table';

const DEFAULT_SORT = 'createdAt,desc';

const MOVEMENT_TYPE_OPTIONS = (Object.keys(MOVEMENT_TYPE_META) as MovementType[]).map((key) => ({
  value: key,
  label: MOVEMENT_TYPE_META[key].label,
}));

export function StockMovementLedgerPage() {
  const [productId, setProductId] = useState<number | undefined>(undefined);
  const [movementType, setMovementType] = useState<MovementType | undefined>(undefined);
  const [dateRange, setDateRange] = useState<[Dayjs | null, Dayjs | null] | null>(null);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState(DEFAULT_SORT);

  const [productSearchInput, setProductSearchInput] = useState('');
  const [productKeyword, setProductKeyword] = useState('');
  const [selectedProductCache, setSelectedProductCache] = useState<Record<number, ProductResponse>>({});

  const [inspectReceiptId, setInspectReceiptId] = useState<number | null>(null);
  const [inspectIssueId, setInspectIssueId] = useState<number | null>(null);
  const [adjustModalOpen, setAdjustModalOpen] = useState(false);

  const isAdmin = useAuthStore((state) => state.isAdmin);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setProductKeyword(productSearchInput.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [productSearchInput]);

  const fromDate = dateRange?.[0]?.format('YYYY-MM-DD');
  const toDate = dateRange?.[1]?.format('YYYY-MM-DD');

  const movementsQuery = useQuery({
    queryKey: ['stock-movements', { productId, movementType, fromDate, toDate, page, size, sort }],
    queryFn: () =>
      movementApi.listMovements({
        productId,
        movementType,
        fromDate,
        toDate,
        page,
        size,
        sort,
      }),
    placeholderData: keepPreviousData,
  });

  const productsQuery = useQuery({
    queryKey: ['products', 'ledger-filter', productKeyword],
    queryFn: () =>
      productApi.listProducts({
        keyword: productKeyword || undefined,
        includeInactive: true,
        size: 100,
        sort: 'name,asc',
      }),
    staleTime: 60_000,
  });

  const productById = useMemo(() => {
    const map = new Map<number, ProductResponse>();
    for (const prod of Object.values(selectedProductCache)) {
      map.set(prod.id, prod);
    }
    for (const prod of productsQuery.data?.items ?? []) {
      map.set(prod.id, prod);
    }
    return map;
  }, [productsQuery.data?.items, selectedProductCache]);

  const productOptions = useMemo(() => {
    const sourceItems = productKeyword
      ? (productsQuery.data?.items ?? [])
      : Array.from(productById.values());
    return sourceItems.map((prod) => ({
      value: prod.id,
      label: `${prod.sku} — ${prod.name}`,
    }));
  }, [productKeyword, productsQuery.data?.items, productById]);

  const handleResetFilters = () => {
    setProductId(undefined);
    setMovementType(undefined);
    setDateRange(null);
    setPage(0);
  };

  const handleTableChange: TableProps<StockMovementResponse>['onChange'] = (
    pagination,
    _filters,
    sorter
  ) => {
    const next = resolveTableQueryParams(pagination, sorter, size, DEFAULT_SORT);
    setPage(next.page);
    setSize(next.size);
    setSort(next.sort);
  };

  const hasActiveFilters = Boolean(productId || movementType || fromDate || toDate);

  const columns: NonNullable<TableProps<StockMovementResponse>['columns']> = [
    {
      title: 'Thời gian',
      dataIndex: 'createdAt',
      key: 'createdAt',
      sorter: true,
      width: 160,
      render: (value: string) => (
        <span className="tabular-nums text-slate-700">{formatDateTime(value)}</span>
      ),
    },
    {
      title: 'Sản phẩm',
      dataIndex: 'productName',
      key: 'productName',
      minWidth: 220,
      render: (name: string, record) => (
        <div>
          <div className="font-mono-code text-xs font-semibold text-brand-navy">{record.sku}</div>
          <div className="font-medium text-slate-900">{name}</div>
        </div>
      ),
    },
    {
      title: 'Loại biến động',
      dataIndex: 'movementType',
      key: 'movementType',
      sorter: true,
      width: 155,
      render: (type: MovementType) => <MovementTypeTag movementType={type} />,
    },
    {
      title: 'Tồn trước',
      dataIndex: 'stockBefore',
      key: 'stockBefore',
      sorter: true,
      align: 'right',
      width: 105,
      render: (value: number) => (
        <span className="tabular-nums text-slate-600">{formatNumber(value)}</span>
      ),
    },
    {
      title: 'Biến động',
      dataIndex: 'quantityChange',
      key: 'quantityChange',
      sorter: true,
      align: 'right',
      width: 115,
      render: (change: number) => {
        const isPositive = change > 0;
        const formatted = isPositive ? `+${formatNumber(change)}` : formatNumber(change);
        return (
          <span
            className={`tabular-nums font-bold ${
              isPositive ? 'text-emerald-600' : 'text-red-600'
            }`}
          >
            {formatted}
          </span>
        );
      },
    },
    {
      title: 'Tồn sau',
      dataIndex: 'stockAfter',
      key: 'stockAfter',
      sorter: true,
      align: 'right',
      width: 105,
      render: (value: number) => (
        <span className="tabular-nums font-semibold text-slate-900">{formatNumber(value)}</span>
      ),
    },
    {
      title: 'Đơn giá',
      dataIndex: 'unitPrice',
      key: 'unitPrice',
      sorter: true,
      align: 'right',
      width: 135,
      render: (value: number) => (
        <span className="tabular-nums text-slate-700">{formatVnd(value)}</span>
      ),
    },
    {
      title: 'Chứng từ tham chiếu',
      dataIndex: 'referenceCode',
      key: 'referenceCode',
      sorter: true,
      width: 185,
      render: (code: string | null, record) => {
        const refLabel = REFERENCE_TYPE_LABELS[record.referenceType];
        const canOpenReceipt =
          record.referenceType === 'STOCK_RECEIPT' && record.referenceId !== null;
        const canOpenIssue = record.referenceType === 'STOCK_ISSUE' && record.referenceId !== null;

        return (
          <div>
            {code ? (
              canOpenReceipt || canOpenIssue ? (
                <button
                  type="button"
                  onClick={() => {
                    if (canOpenReceipt) {
                      setInspectReceiptId(record.referenceId);
                    } else if (canOpenIssue) {
                      setInspectIssueId(record.referenceId);
                    }
                  }}
                  className="font-mono-code cursor-pointer border-0 bg-transparent p-0 font-semibold text-brand-navy hover:underline"
                >
                  {code}
                </button>
              ) : (
                <span className="font-mono-code font-medium text-slate-800">{code}</span>
              )
            ) : (
              <span className="text-slate-400">—</span>
            )}
            <div className="text-[11px] text-slate-500">{refLabel}</div>
          </div>
        );
      },
    },
    {
      title: 'Người thực hiện',
      dataIndex: 'createdBy',
      key: 'createdBy',
      width: 150,
      render: (createdBy: string | null) =>
        createdBy ? (
          <span className="text-slate-700">{createdBy}</span>
        ) : (
          <span className="text-slate-400">—</span>
        ),
    },
    {
      title: 'Ghi chú',
      dataIndex: 'note',
      key: 'note',
      width: 190,
      ellipsis: true,
      render: (note: string | null) =>
        note ? <span className="text-slate-600">{note}</span> : <span className="text-slate-400">—</span>,
    },
  ];

  return (
    <div>
      <PageHeader
        title="Sổ cái Biến động Tồn kho"
        subtitle="Nhật ký biến động bất biến (append-only ledger) theo dõi mọi giao dịch nhập, xuất và hoàn phiếu."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-09
          </Tag>
        }
        extra={
          <Space wrap>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void movementsQuery.refetch()}
              loading={movementsQuery.isFetching}
            >
              Làm mới
            </Button>
            {isAdmin ? (
              <Button
                type="primary"
                icon={<EditOutlined />}
                onClick={() => setAdjustModalOpen(true)}
              >
                Điều chỉnh kiểm kê
              </Button>
            ) : null}
          </Space>
        }
      />

      <Card className="mb-4 border-slate-200 shadow-xs">
        <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
          <Select<number>
            allowClear
            showSearch
            placeholder="Lọc theo sản phẩm (SKU, barcode, tên)..."
            value={productId}
            loading={productsQuery.isFetching}
            onSearch={setProductSearchInput}
            filterOption={false}
            onOpenChange={(open) => {
              if (!open) {
                setProductSearchInput('');
                setProductKeyword('');
              }
            }}
            labelRender={(item) => {
              const prod = productById.get(Number(item.value));
              return prod ? `${prod.sku} — ${prod.name}` : item.label;
            }}
            onChange={(val) => {
              if (val !== undefined) {
                const picked = productById.get(val);
                if (picked) {
                  setSelectedProductCache((prev) => ({ ...prev, [picked.id]: picked }));
                }
              }
              setProductSearchInput('');
              setProductKeyword('');
              setProductId(val);
              setPage(0);
            }}
            options={productOptions}
            optionRender={(option) => {
              const prod = productById.get(Number(option.value));
              if (!prod) {
                return option.label;
              }
              return (
                <div className="py-0.5">
                  <div>
                    <span className="font-mono-code mr-1.5 text-xs font-semibold text-brand-navy">
                      {prod.sku}
                    </span>
                    <span className="text-slate-900">{prod.name}</span>
                  </div>
                  {prod.barcode ? (
                    <div className="font-mono-code text-[11px] text-slate-400">
                      Barcode: {prod.barcode}
                    </div>
                  ) : null}
                </div>
              );
            }}
          />

          <Select<MovementType>
            allowClear
            placeholder="Loại biến động"
            value={movementType}
            onChange={(val) => {
              setMovementType(val);
              setPage(0);
            }}
            options={MOVEMENT_TYPE_OPTIONS}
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

      {movementsQuery.isError ? (
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải sổ cái biến động tồn kho"
          description={extractErrorMessage(movementsQuery.error)}
        />
      ) : null}

      <Card className="border-slate-200 shadow-xs" styles={{ body: { padding: 0 } }}>
        <Table<StockMovementResponse>
          rowKey="id"
          columns={columns}
          dataSource={movementsQuery.data?.items ?? []}
          loading={movementsQuery.isLoading}
          onChange={handleTableChange}
          scroll={{ x: 1320 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: movementsQuery.data?.totalElements ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50', '100'],
            showTotal: (total, range) =>
              total > 0 ? `${range[0]}–${range[1]} / ${total} bút toán` : '0 bút toán',
          }}
        />
      </Card>

      <ReceiptDetailDrawer
        receiptId={inspectReceiptId}
        open={inspectReceiptId !== null}
        onClose={() => setInspectReceiptId(null)}
      />

      <IssueDetailDrawer
        issueId={inspectIssueId}
        open={inspectIssueId !== null}
        onClose={() => setInspectIssueId(null)}
      />

      {isAdmin ? (
        <StockAdjustmentModal
          open={adjustModalOpen}
          onCancel={() => setAdjustModalOpen(false)}
        />
      ) : null}
    </div>
  );
}
