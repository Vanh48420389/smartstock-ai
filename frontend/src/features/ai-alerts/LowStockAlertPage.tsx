import { useMemo, useState, type Key } from 'react';
import {
  CheckOutlined,
  EyeOutlined,
  ImportOutlined,
  RobotOutlined,
  ShoppingCartOutlined,
  StopOutlined,
  SyncOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Badge,
  Button,
  Card,
  Col,
  Empty,
  Row,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import type { TableProps } from 'antd';
import { useNavigate } from 'react-router-dom';
import {
  aiAlertApi,
  type AlertItemResponse,
  type AlertStatus,
} from '@/features/ai-alerts/aiAlertApi';
import {
  ALERT_STATUS_FILTER_OPTIONS,
  TARGET_COVER_DAY_OPTIONS,
  buildReceiptPrefillItems,
  formatDailyVelocity,
  formatEstimatedDaysLeft,
  formatVelocityTrend,
  getAlertStatusMeta,
  getReasonCodeMeta,
  getUrgencyMeta,
  getVelocityTrendColor,
} from '@/features/ai-alerts/aiAlertHelpers';
import type { ReceiptCreateLocationState } from '@/features/receipts/receiptApi';
import { PageHeader } from '@/shared/components/PageHeader';
import { isApiError } from '@/shared/types/api';
import { extractErrorMessage, formatDateTime, formatNumber } from '@/shared/utils/format';

export function LowStockAlertPage() {
  const navigate = useNavigate();
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  const [targetCoverDays, setTargetCoverDays] = useState<number>(14);
  const [statusFilter, setStatusFilter] = useState<AlertStatus | 'ALL'>('ALL');
  const [selectedRowKeys, setSelectedRowKeys] = useState<Key[]>([]);
  const [analyzeError, setAnalyzeError] = useState<{
    isRateLimited: boolean;
    message: string;
  } | null>(null);
  const [updatingAlertId, setUpdatingAlertId] = useState<number | null>(null);

  const alertsQuery = useQuery({
    queryKey: ['ai-stock-alerts', statusFilter],
    queryFn: () =>
      aiAlertApi.getLatestAlerts(statusFilter === 'ALL' ? undefined : statusFilter),
    staleTime: 60_000,
  });

  const analyzeMutation = useMutation({
    mutationFn: ({ forceRefresh }: { forceRefresh: boolean }) =>
      aiAlertApi.analyzeStockAlerts({ targetCoverDays, forceRefresh }),
    onSuccess: (result) => {
      setAnalyzeError(null);
      setSelectedRowKeys([]);
      queryClient.setQueryData(['ai-stock-alerts', 'ALL'], result);
      if (statusFilter === 'ALL') {
        void queryClient.invalidateQueries({
          queryKey: ['ai-stock-alerts'],
          refetchType: 'inactive',
        });
      } else {
        void queryClient.invalidateQueries({ queryKey: ['ai-stock-alerts'] });
      }
      if (result.fromCache) {
        message.info('Đang hiển thị kết quả phân tích gần nhất từ bộ nhớ đệm (6 giờ).');
      } else if (result.isFallback) {
        message.warning('Đã hoàn tất phân tích dự phòng định lượng (AI tạm thời không phản hồi).');
      } else {
        message.success(`Đã phân tích xong ${result.alerts.length} cảnh báo tồn kho bằng AI.`);
      }
    },
    onError: (error) => {
      const isRateLimited =
        isApiError(error) && (error.code === 'AI_RATE_LIMITED' || error.status === 429);
      const errMsg = extractErrorMessage(
        error,
        'Không thể chạy phân tích cảnh báo tồn kho bằng AI.'
      );
      setAnalyzeError({ isRateLimited, message: errMsg });
      if (isRateLimited) {
        message.warning(errMsg);
      } else {
        message.error(errMsg);
      }
    },
  });

  const updateStatusMutation = useMutation({
    mutationFn: ({ alertId, nextStatus }: { alertId: number; nextStatus: AlertStatus }) => {
      setUpdatingAlertId(alertId);
      return aiAlertApi.updateAlertStatus(alertId, nextStatus);
    },
    onSuccess: (updated) => {
      const meta = getAlertStatusMeta(updated.alertStatus);
      message.success(`Đã cập nhật trạng thái cảnh báo sang "${meta.label}".`);
      void queryClient.invalidateQueries({ queryKey: ['ai-stock-alerts'] });
    },
    onError: (error) => {
      message.error(extractErrorMessage(error, 'Không thể cập nhật trạng thái cảnh báo.'));
    },
    onSettled: () => {
      setUpdatingAlertId(null);
    },
  });

  const analysis = alertsQuery.data;
  const alerts = useMemo(() => analysis?.alerts ?? [], [analysis?.alerts]);

  const selectedAlerts = useMemo(() => {
    const keySet = new Set(selectedRowKeys.map(Number));
    return alerts.filter((item) => keySet.has(item.alertId));
  }, [alerts, selectedRowKeys]);

  const handleCreateReceiptFromAlerts = (items: AlertItemResponse[]) => {
    if (items.length === 0) {
      return;
    }
    const state: ReceiptCreateLocationState = {
      prefillItems: buildReceiptPrefillItems(items),
      sourceLabel: 'Cảnh báo tồn kho AI',
      note:
        items.length === 1
          ? `Đặt nhập bổ sung theo cảnh báo AI (${items[0].sku})`
          : `Đặt nhập bổ sung ${items.length} mặt hàng theo cảnh báo tồn kho AI`,
    };
    navigate('/receipts/new', { state });
  };

  const columns: NonNullable<TableProps<AlertItemResponse>['columns']> = [
    {
      title: 'Sản phẩm',
      key: 'product',
      width: 210,
      render: (_val, record) => (
        <div className="space-y-0.5">
          <div className="font-mono-code text-xs font-semibold text-brand-navy">{record.sku}</div>
          <div className="font-medium text-slate-900">{record.productName}</div>
          <div className="text-[11px] text-slate-500">ĐVT: {record.unit}</div>
        </div>
      ),
    },
    {
      title: 'Mức độ & Nguyên nhân',
      key: 'urgency',
      width: 155,
      render: (_val, record) => {
        const urgencyMeta = getUrgencyMeta(record.urgencyLevel);
        const reasonMeta = getReasonCodeMeta(record.reasonCode);
        return (
          <div className="flex flex-col items-start gap-1.5">
            <Tag color={urgencyMeta.color} className="!m-0 font-semibold">
              {urgencyMeta.label}
            </Tag>
            <Tag color={reasonMeta.color} className="!m-0 text-[11px]">
              {reasonMeta.label}
            </Tag>
          </div>
        );
      },
    },
    {
      title: 'Tồn & Tốc độ bán (7n / 30n)',
      key: 'metrics',
      width: 205,
      align: 'right',
      render: (_val, record) => {
        const { metrics } = record;
        const daysLabel = formatEstimatedDaysLeft(metrics.estimatedDaysLeft, record.currentStock);
        const isCriticalDays =
          record.currentStock <= 0 ||
          (metrics.estimatedDaysLeft !== null && metrics.estimatedDaysLeft <= 3);
        return (
          <div className="space-y-1 text-right text-xs">
            <div>
              <span className="text-slate-500">Tồn/Ngưỡng: </span>
              <strong
                className={`tabular-nums ${
                  record.currentStock <= 0 ? 'text-red-600' : 'text-slate-900'
                }`}
              >
                {formatNumber(record.currentStock)}
              </strong>
              <span className="tabular-nums text-slate-400">
                {' '}
                / {formatNumber(record.minStockThreshold)}
              </span>
            </div>
            <div className="flex items-center justify-end gap-1.5">
              <span className="tabular-nums text-slate-600">
                7n: <strong>{formatDailyVelocity(metrics.avgDaily7d)}</strong> vs 30n:{' '}
                <strong>{formatDailyVelocity(metrics.avgDaily30d)}</strong>
              </span>
            </div>
            <div className="flex items-center justify-end gap-1.5">
              {metrics.velocityChangePct !== null ? (
                <Tag
                  color={getVelocityTrendColor(metrics.velocityChangePct)}
                  className="!m-0 tabular-nums text-[11px]"
                >
                  {formatVelocityTrend(metrics.velocityChangePct)}
                </Tag>
              ) : null}
              <span
                className={`tabular-nums font-medium ${
                  isCriticalDays ? 'text-red-600' : 'text-slate-700'
                }`}
              >
                {daysLabel}
              </span>
            </div>
          </div>
        );
      },
    },
    {
      title: 'Phân tích & Khuyến nghị AI',
      key: 'explanation',
      minWidth: 270,
      render: (_val, record) => (
        <div className="space-y-1 text-xs leading-relaxed">
          <div className="text-slate-800">{record.aiExplanation}</div>
          <div className="font-medium text-brand-navy">→ {record.actionAdvice}</div>
        </div>
      ),
    },
    {
      title: 'Gợi ý nhập',
      dataIndex: 'suggestedReorderQty',
      key: 'suggestedReorderQty',
      width: 112,
      align: 'right',
      render: (qty: number, record) => (
        <div className="text-right">
          <div className="tabular-nums text-base font-bold text-brand-navy">
            {formatNumber(qty)}
          </div>
          <div className="text-[11px] text-slate-500">{record.unit}</div>
        </div>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'alertStatus',
      key: 'alertStatus',
      width: 126,
      render: (status: AlertStatus) => {
        const meta = getAlertStatusMeta(status);
        return (
          <Tag color={meta.color} className="!m-0">
            {meta.label}
          </Tag>
        );
      },
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 196,
      align: 'right',
      render: (_val, record) => {
        const isRowUpdating =
          updateStatusMutation.isPending && updatingAlertId === record.alertId;
        return (
          <div className="flex flex-col items-end gap-1.5">
            <Button
              type="primary"
              size="small"
              icon={<ImportOutlined />}
              onClick={() => handleCreateReceiptFromAlerts([record])}
            >
              Tạo phiếu nhập
            </Button>
            <Space size={4}>
              <Tooltip title="Đánh dấu Đã đặt hàng">
                <Button
                  size="small"
                  icon={<ShoppingCartOutlined />}
                  loading={isRowUpdating}
                  disabled={record.alertStatus === 'ORDERED'}
                  onClick={() =>
                    updateStatusMutation.mutate({
                      alertId: record.alertId,
                      nextStatus: 'ORDERED',
                    })
                  }
                  aria-label="Đã đặt hàng"
                />
              </Tooltip>
              <Tooltip title="Đánh dấu Đã xem">
                <Button
                  size="small"
                  icon={<EyeOutlined />}
                  loading={isRowUpdating}
                  disabled={record.alertStatus === 'ACKNOWLEDGED'}
                  onClick={() =>
                    updateStatusMutation.mutate({
                      alertId: record.alertId,
                      nextStatus: 'ACKNOWLEDGED',
                    })
                  }
                  aria-label="Đã xem"
                />
              </Tooltip>
              <Tooltip title="Bỏ qua cảnh báo">
                <Button
                  size="small"
                  danger
                  icon={<StopOutlined />}
                  loading={isRowUpdating}
                  disabled={record.alertStatus === 'DISMISSED'}
                  onClick={() =>
                    updateStatusMutation.mutate({
                      alertId: record.alertId,
                      nextStatus: 'DISMISSED',
                    })
                  }
                  aria-label="Bỏ qua"
                />
              </Tooltip>
            </Space>
          </div>
        );
      },
    },
  ];

  const hasBatch = Boolean(analysis?.analysisBatchId);

  return (
    <div className="space-y-4">
      <PageHeader
        title="Cảnh báo tồn kho AI"
        subtitle="Tính toán tốc độ bán 7/30 ngày chính xác bằng SQL, kết hợp LLM giải thích nguyên nhân và gợi ý số lượng nhập."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-08
          </Tag>
        }
        extra={
          <Space wrap>
            <Select<number>
              value={targetCoverDays}
              onChange={setTargetCoverDays}
              options={[...TARGET_COVER_DAY_OPTIONS]}
              className="w-44"
              aria-label="Số ngày tồn kho mục tiêu"
            />
            <Button
              type="primary"
              icon={<SyncOutlined spin={analyzeMutation.isPending} />}
              loading={analyzeMutation.isPending}
              onClick={() =>
                analyzeMutation.mutate({
                  forceRefresh: hasBatch && analysis?.targetCoverDays === targetCoverDays,
                })
              }
            >
              Phân tích mới bằng AI
            </Button>
          </Space>
        }
      />

      {analyzeError ? (
        <Alert
          role="alert"
          type={analyzeError.isRateLimited ? 'warning' : 'error'}
          showIcon
          closable
          onClose={() => setAnalyzeError(null)}
          message={
            analyzeError.isRateLimited
              ? 'Giới hạn tần suất phân tích AI (5 phút / lần)'
              : 'Phân tích cảnh báo AI thất bại'
          }
          description={analyzeError.message}
        />
      ) : null}

      {analysis?.isFallback ? (
        <Alert
          type="warning"
          showIcon
          icon={<WarningOutlined />}
          message="Đang hiển thị phân tích dự phòng định lượng do AI tạm thời không phản hồi"
          description="Toàn bộ chỉ số tốc độ bán 7/30 ngày, dự báo số ngày còn lại và gợi ý số lượng nhập vẫn được tính toán chính xác bằng SQL/Java."
        />
      ) : null}

      {hasBatch && analysis ? (
        <Card className="border-slate-200 shadow-xs">
          <div className="flex flex-col gap-3 lg:flex-row lg:items-start lg:justify-between">
            <div className="space-y-1.5">
              <div className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                <RobotOutlined className="text-brand-accent" />
                <span>Tóm tắt điều hành từ hệ thống</span>
              </div>
              <Typography.Paragraph className="!m-0 text-sm text-slate-700">
                {analysis.executiveSummary}
              </Typography.Paragraph>
            </div>
            <div className="flex shrink-0 flex-wrap gap-1.5">
              {analysis.analyzedAt ? (
                <Tag className="!m-0 tabular-nums">
                  Cập nhật: {formatDateTime(analysis.analyzedAt)}
                </Tag>
              ) : null}
              <Tag color="blue" className="!m-0">
                Mục tiêu: {analysis.targetCoverDays} ngày
              </Tag>
              <Tag color={analysis.fromCache ? 'default' : 'success'} className="!m-0">
                {analysis.fromCache ? 'Bộ nhớ đệm (6h)' : 'Phân tích mới'}
              </Tag>
              {analysis.providerName ? (
                <Tag color="cyan" className="!m-0 font-mono-code text-[11px]">
                  {analysis.providerName}
                  {analysis.modelName ? ` / ${analysis.modelName}` : ''}
                </Tag>
              ) : null}
            </div>
          </div>
        </Card>
      ) : null}

      {hasBatch && analysis ? (
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={8}>
            <Card size="small" className="border-red-200 bg-red-50/40 shadow-xs">
              <Statistic
                title={
                  <span className="inline-flex items-center gap-1.5 text-red-700">
                    <Badge status="error" />
                    Khẩn cấp (CRITICAL)
                  </span>
                }
                value={analysis.summaryCounts.critical}
                valueStyle={{ color: '#DC2626', fontVariantNumeric: 'tabular-nums' }}
              />
            </Card>
          </Col>
          <Col xs={24} sm={8}>
            <Card size="small" className="border-orange-200 bg-orange-50/40 shadow-xs">
              <Statistic
                title={
                  <span className="inline-flex items-center gap-1.5 text-orange-700">
                    <Badge color="orange" />
                    Ưu tiên cao (HIGH)
                  </span>
                }
                value={analysis.summaryCounts.high}
                valueStyle={{ color: '#EA580C', fontVariantNumeric: 'tabular-nums' }}
              />
            </Card>
          </Col>
          <Col xs={24} sm={8}>
            <Card size="small" className="border-amber-200 bg-amber-50/40 shadow-xs">
              <Statistic
                title={
                  <span className="inline-flex items-center gap-1.5 text-amber-700">
                    <Badge status="warning" />
                    Theo dõi (MEDIUM)
                  </span>
                }
                value={analysis.summaryCounts.medium}
                valueStyle={{ color: '#D97706', fontVariantNumeric: 'tabular-nums' }}
              />
            </Card>
          </Col>
        </Row>
      ) : null}

      <Card className="border-slate-200 shadow-xs">
        {alertsQuery.isError ? (
          <Alert
            role="alert"
            type="error"
            showIcon
            message="Không thể tải danh sách cảnh báo tồn kho AI"
            description={extractErrorMessage(
              alertsQuery.error,
              'Đã xảy ra lỗi khi kết nối máy chủ. Vui lòng thử lại.'
            )}
            action={
              <Button
                size="small"
                danger
                loading={alertsQuery.isFetching}
                onClick={() => void alertsQuery.refetch()}
              >
                Thử lại
              </Button>
            }
          />
        ) : !alertsQuery.isLoading && !hasBatch ? (
          <Empty
            className="py-10"
            description={
              <div className="space-y-2">
                <div className="text-base font-medium text-slate-800">
                  {analysis?.executiveSummary || 'Chưa có đợt phân tích cảnh báo tồn kho nào.'}
                </div>
                <div className="text-sm text-slate-500">
                  Chạy phân tích để xem dự báo hết hàng theo tốc độ bán 7 ngày vs 30 ngày gần nhất.
                </div>
              </div>
            }
          >
            <Button
              type="primary"
              size="large"
              icon={<RobotOutlined />}
              loading={analyzeMutation.isPending}
              onClick={() => analyzeMutation.mutate({ forceRefresh: false })}
            >
              Chạy phân tích AI lần đầu
            </Button>
          </Empty>
        ) : (
          <>
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <Space wrap>
                <Select<AlertStatus | 'ALL'>
                  value={statusFilter}
                  options={ALERT_STATUS_FILTER_OPTIONS}
                  onChange={(val) => {
                    setStatusFilter(val);
                    setSelectedRowKeys([]);
                  }}
                  className="w-48"
                  aria-label="Lọc theo trạng thái cảnh báo"
                />
                {selectedAlerts.length > 0 ? (
                  <Button
                    type="primary"
                    icon={<ImportOutlined />}
                    onClick={() => handleCreateReceiptFromAlerts(selectedAlerts)}
                  >
                    Tạo phiếu nhập ({selectedAlerts.length} SP đã chọn)
                  </Button>
                ) : null}
              </Space>

              <div className="text-xs text-slate-500">
                Chọn nhiều mặt hàng bằng ô tích để lập nhanh 1 phiếu nhập tổng hợp.
              </div>
            </div>

            <Table<AlertItemResponse>
              rowKey="alertId"
              columns={columns}
              dataSource={alerts}
              loading={alertsQuery.isLoading || alertsQuery.isFetching}
              scroll={{ x: 1220 }}
              pagination={{ pageSize: 20, showSizeChanger: true }}
              rowSelection={{
                selectedRowKeys,
                onChange: setSelectedRowKeys,
              }}
              locale={{
                emptyText: (
                  <Empty
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                    description="Không có cảnh báo phù hợp với bộ lọc hiện tại."
                  />
                ),
              }}
            />

            {selectedAlerts.length > 0 ? (
              <div className="mt-3 flex items-center gap-2 text-xs text-slate-600">
                <CheckOutlined className="text-brand-accent" />
                <span>
                  Đã chọn <strong>{selectedAlerts.length}</strong> sản phẩm • Tổng số lượng gợi ý:{' '}
                  <strong className="tabular-nums">
                    {formatNumber(
                      selectedAlerts.reduce((acc, item) => acc + Math.max(1, item.suggestedReorderQty), 0)
                    )}
                  </strong>
                </span>
              </div>
            ) : null}
          </>
        )}
      </Card>
    </div>
  );
}
