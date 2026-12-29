import { useEffect, useState } from 'react';
import {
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
  invalidateIssueRelatedQueries,
  issueApi,
  type IssueResponse,
} from '@/features/issues/issueApi';
import { IssueDetailDrawer } from '@/features/issues/IssueDetailDrawer';
import { CancelDocumentModal } from '@/shared/components/CancelDocumentModal';
import {
  DocumentStatusTag,
  ISSUE_TYPE_META,
  IssueTypeTag,
  type DocumentStatus,
  type IssueType,
} from '@/shared/components/DocumentStatusTag';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatDate, formatDateTime, formatVnd } from '@/shared/utils/format';
import { resolveTableQueryParams } from '@/shared/utils/table';

const DEFAULT_SORT = 'createdAt,desc';

const ISSUE_TYPE_OPTIONS = (Object.keys(ISSUE_TYPE_META) as IssueType[]).map((key) => ({
  value: key,
  label: ISSUE_TYPE_META[key].label,
}));

export function IssueListPage() {
  const [searchInput, setSearchInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [issueType, setIssueType] = useState<IssueType | undefined>(undefined);
  const [status, setStatus] = useState<DocumentStatus | undefined>(undefined);
  const [dateRange, setDateRange] = useState<[Dayjs | null, Dayjs | null] | null>(null);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState(DEFAULT_SORT);

  const [detailIssueId, setDetailIssueId] = useState<number | null>(null);
  const [cancelTarget, setCancelTarget] = useState<IssueResponse | null>(null);
  const [cancelError, setCancelError] = useState<unknown>(null);

  const navigate = useNavigate();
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

  const fromDate = dateRange?.[0]?.format('YYYY-MM-DD');
  const toDate = dateRange?.[1]?.format('YYYY-MM-DD');

  const issuesQuery = useQuery({
    queryKey: ['stock-issues', { keyword, issueType, status, fromDate, toDate, page, size, sort }],
    queryFn: () =>
      issueApi.listIssues({
        keyword: keyword || undefined,
        issueType,
        status,
        fromDate,
        toDate,
        page,
        size,
        sort,
      }),
    placeholderData: keepPreviousData,
  });

  const cancelMutation = useMutation({
    mutationFn: ({ id, cancelReason }: { id: number; cancelReason: string | null }) =>
      issueApi.cancelIssue(id, { cancelReason }),
    onSuccess: (cancelled) => {
      setCancelError(null);
      setCancelTarget(null);
      message.success(`Đã hủy phiếu xuất ${cancelled.issueCode} và hoàn tồn kho`);
      invalidateIssueRelatedQueries(queryClient, cancelled.id);
    },
    onError: (error) => {
      setCancelError(error);
    },
  });

  const handleResetFilters = () => {
    setSearchInput('');
    setKeyword('');
    setIssueType(undefined);
    setStatus(undefined);
    setDateRange(null);
    setPage(0);
  };

  const handleTableChange: TableProps<IssueResponse>['onChange'] = (pagination, _filters, sorter) => {
    const next = resolveTableQueryParams(pagination, sorter, size, DEFAULT_SORT);
    setPage(next.page);
    setSize(next.size);
    setSort(next.sort);
  };

  const hasActiveFilters = Boolean(keyword || issueType || status || fromDate || toDate);

  const columns: NonNullable<TableProps<IssueResponse>['columns']> = [
    {
      title: 'Mã phiếu',
      dataIndex: 'issueCode',
      key: 'issueCode',
      sorter: true,
      width: 170,
      render: (code: string, record) => (
        <button
          type="button"
          onClick={() => setDetailIssueId(record.id)}
          className="font-mono-code cursor-pointer border-0 bg-transparent p-0 font-semibold text-brand-navy hover:underline"
        >
          {code}
        </button>
      ),
    },
    {
      title: 'Loại xuất',
      dataIndex: 'issueType',
      key: 'issueType',
      sorter: true,
      width: 145,
      render: (type: IssueType) => <IssueTypeTag issueType={type} />,
    },
    {
      title: 'Khách hàng / Đối tượng',
      dataIndex: 'customerName',
      key: 'customerName',
      minWidth: 190,
      render: (name: string | null, record) => (
        <div>
          <div className="font-medium text-slate-900">
            {name ?? <span className="font-normal text-slate-400">Khách lẻ</span>}
          </div>
          {record.customerPhone ? (
            <div className="tabular-nums text-xs text-slate-500">{record.customerPhone}</div>
          ) : null}
        </div>
      ),
    },
    {
      title: 'Ngày xuất',
      dataIndex: 'issueDate',
      key: 'issueDate',
      sorter: true,
      width: 120,
      render: (value: string) => (
        <span className="tabular-nums text-slate-700">{formatDate(value)}</span>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      sorter: true,
      width: 140,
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
      width: isAdmin ? 105 : 75,
      fixed: 'right',
      render: (_value, record) => (
        <Space size={4}>
          <Tooltip title="Xem chi tiết phiếu xuất">
            <Button
              type="text"
              size="small"
              icon={<EyeOutlined />}
              onClick={() => setDetailIssueId(record.id)}
              aria-label={`Chi tiết ${record.issueCode}`}
            />
          </Tooltip>
          {isAdmin && record.status === 'CONFIRMED' ? (
            <Tooltip title="Hủy phiếu & hoàn tồn">
              <Button
                type="text"
                size="small"
                danger
                icon={<CloseCircleOutlined />}
                onClick={() => {
                  setCancelError(null);
                  setCancelTarget(record);
                }}
                aria-label={`Hủy ${record.issueCode}`}
              />
            </Tooltip>
          ) : null}
        </Space>
      ),
    },
  ];

  return (
    <div>
      <PageHeader
        title="Phiếu Xuất kho / Bán hàng"
        subtitle="Lập phiếu xuất bán hàng với kiểm tra tồn khả dụng và cơ chế khóa chống âm kho 3 lớp."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-06
          </Tag>
        }
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void issuesQuery.refetch()}
              loading={issuesQuery.isFetching}
            >
              Làm mới
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/issues/new')}>
              Tạo phiếu xuất
            </Button>
          </Space>
        }
      />

      <Card className="mb-4 border-slate-200 shadow-xs">
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-4">
          <Input
            allowClear
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            onPressEnter={() => {
              setKeyword(searchInput.trim());
              setPage(0);
            }}
            prefix={<SearchOutlined className="text-slate-400" />}
            placeholder="Mã phiếu, tên khách hàng, SĐT..."
          />

          <Select<IssueType>
            allowClear
            placeholder="Loại xuất kho"
            value={issueType}
            onChange={(val) => {
              setIssueType(val);
              setPage(0);
            }}
            options={ISSUE_TYPE_OPTIONS}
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
              { value: 'CONFIRMED', label: 'Đã xác nhận' },
              { value: 'CANCELLED', label: 'Đã hủy' },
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

      {issuesQuery.isError ? (
        <Alert
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải danh sách phiếu xuất kho"
          description={extractErrorMessage(issuesQuery.error)}
        />
      ) : null}

      <Card className="border-slate-200 shadow-xs" styles={{ body: { padding: 0 } }}>
        <Table<IssueResponse>
          rowKey="id"
          columns={columns}
          dataSource={issuesQuery.data?.items ?? []}
          loading={issuesQuery.isLoading}
          onChange={handleTableChange}
          scroll={{ x: 1180 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: issuesQuery.data?.totalElements ?? 0,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50'],
            showTotal: (total, range) =>
              total > 0 ? `${range[0]}–${range[1]} / ${total} phiếu xuất` : '0 phiếu xuất',
          }}
        />
      </Card>

      <IssueDetailDrawer
        issueId={detailIssueId}
        open={detailIssueId !== null}
        onClose={() => setDetailIssueId(null)}
      />

      <CancelDocumentModal
        open={cancelTarget !== null}
        title="Hủy phiếu xuất kho & hoàn tồn"
        documentCode={cancelTarget?.issueCode ?? ''}
        warningText="Hủy phiếu xuất đã xác nhận sẽ tạo bút toán hoàn lại tồn kho tương ứng (CANCEL_ISSUE) trong sổ cái."
        requireReason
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
