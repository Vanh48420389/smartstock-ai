import { useMemo, useState } from 'react';
import {
  AlertOutlined,
  AppstoreOutlined,
  ArrowRightOutlined,
  BarChartOutlined,
  DollarOutlined,
  ExportOutlined,
  ImportOutlined,
  InboxOutlined,
  PlusOutlined,
  ReloadOutlined,
  ScanOutlined,
  StopOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { useQuery } from '@tanstack/react-query';
import { Alert, Button, Card, Empty, Segmented, Skeleton, Tag } from 'antd';
import { useNavigate } from 'react-router-dom';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip as RechartsTooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useAuthStore } from '@/app/authStore';
import { dashboardApi, type UrgentProductItem } from '@/features/dashboard/dashboardApi';
import {
  buildMovementChartData,
  buildUrgentReceiptPrefill,
  CHART_DAYS_OPTIONS,
  classifyUrgentProduct,
  formatKpiCost,
  formatKpiCount,
  hasMovementActivity,
  shouldShowInventoryCostValue,
  type ChartDaysOption,
  type ChartMovementDatum,
} from '@/features/dashboard/dashboardHelpers';
import { Warehouse3DCard } from '@/features/dashboard/Warehouse3DCard';
import type { ReceiptCreateLocationState } from '@/features/receipts/receiptApi';
import { AnimatedNumber } from '@/shared/components/AnimatedNumber';
import { PageHeader } from '@/shared/components/PageHeader';
import { Tilt3DCard } from '@/shared/components/Tilt3DCard';
import { extractErrorMessage, formatDate, formatNumber, formatVnd } from '@/shared/utils/format';

interface TooltipPayloadItem {
  payload?: ChartMovementDatum;
}

interface MovementTooltipProps {
  active?: boolean;
  payload?: ReadonlyArray<TooltipPayloadItem>;
  showInboundCost: boolean;
}

function MovementTooltip({ active, payload, showInboundCost }: MovementTooltipProps) {
  if (!active || !payload || payload.length === 0) {
    return null;
  }
  const datum = payload[0]?.payload;
  if (!datum) {
    return null;
  }

  return (
    <div className="min-w-[210px] rounded-lg border border-solid border-slate-200 bg-white px-3.5 py-2.5 text-xs shadow-md">
      <div className="mb-2 border-0 border-b border-solid border-slate-100 pb-1.5 font-semibold text-slate-900">
        Ngày {formatDate(datum.date)}
      </div>
      <div className="space-y-1.5">
        <div className="flex items-center justify-between gap-4">
          <span className="flex items-center gap-1.5 text-slate-600">
            <span className="inline-block h-2.5 w-2.5 rounded-sm bg-[#0D9488]" />
            Nhập kho
          </span>
          <span className="tabular-nums font-semibold text-teal-700">
            {formatNumber(datum.totalInQty)} đv
          </span>
        </div>
        <div className="flex items-center justify-between gap-4">
          <span className="flex items-center gap-1.5 text-slate-600">
            <span className="inline-block h-2.5 w-2.5 rounded-sm bg-[#1E3A5F]" />
            Xuất kho
          </span>
          <span className="tabular-nums font-semibold text-brand-navy">
            {formatNumber(datum.totalOutQty)} đv
          </span>
        </div>
        <div className="mt-1.5 space-y-1 border-0 border-t border-solid border-slate-100 pt-1.5">
          {showInboundCost && datum.totalInValue !== null ? (
            <div className="flex items-center justify-between gap-4 text-slate-500">
              <span>Giá trị nhập</span>
              <span className="tabular-nums font-medium text-slate-800">
                {formatVnd(datum.totalInValue)}
              </span>
            </div>
          ) : null}
          <div className="flex items-center justify-between gap-4 text-slate-500">
            <span>Giá trị xuất</span>
            <span className="tabular-nums font-medium text-slate-800">
              {formatVnd(datum.totalOutValue)}
            </span>
          </div>
        </div>
      </div>
    </div>
  );
}

interface KpiCardProps {
  title: string;
  value: React.ReactNode;
  subtitle?: string;
  icon: React.ReactNode;
  iconClassName: string;
  valueClassName?: string;
  accentBorderClassName?: string;
  spotlightColor?: string;
  onClick?: () => void;
}

function KpiCard({
  title,
  value,
  subtitle,
  icon,
  iconClassName,
  valueClassName = 'text-slate-900',
  accentBorderClassName = 'border-slate-200',
  spotlightColor = 'rgba(20, 184, 166, 0.14)',
  onClick,
}: KpiCardProps) {
  return (
    <Tilt3DCard
      maxTilt={6}
      spotlightColor={spotlightColor}
      onClick={onClick}
      ariaLabel={onClick ? title : undefined}
      className={`border border-solid bg-white p-5 shadow-xs transition-colors hover:border-brand-teal hover:shadow-md ${accentBorderClassName}`}
    >
      <div className="flex h-full items-start justify-between gap-3">
        <div className="min-w-0 flex-1">
          <div className="truncate text-xs font-medium uppercase tracking-wide text-slate-500">
            {title}
          </div>
          <div className={`mt-2 tabular-nums text-2xl font-bold leading-tight ${valueClassName}`}>
            {value}
          </div>
          {subtitle ? <div className="mt-1.5 text-xs text-slate-500">{subtitle}</div> : null}
        </div>
        <div
          className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-lg ${iconClassName}`}
        >
          {icon}
        </div>
      </div>
    </Tilt3DCard>
  );
}

export function DashboardPage() {
  const [days, setDays] = useState<ChartDaysOption>(14);
  const navigate = useNavigate();
  const isAdmin = useAuthStore((state) => state.isAdmin);

  const dashboardQuery = useQuery({
    queryKey: ['dashboard', 'summary', { days }],
    queryFn: () => dashboardApi.getSummary(days),
    staleTime: 30_000,
  });

  const summary = dashboardQuery.data;
  const showCostCard = shouldShowInventoryCostValue(isAdmin, summary);

  const chartData = useMemo(
    () => buildMovementChartData(summary?.dailyMovements, showCostCard),
    [summary?.dailyMovements, showCostCard]
  );

  const hasChartActivity = useMemo(() => hasMovementActivity(chartData), [chartData]);
  const urgentProducts = summary?.topUrgentProducts ?? [];

  const handleQuickReceiptForUrgent = (item: UrgentProductItem) => {
    const state: ReceiptCreateLocationState = {
      prefillItems: [buildUrgentReceiptPrefill(item)],
      sourceLabel: 'Tổng quan kho',
      note: `Bổ sung tồn kho khẩn cấp cho ${item.sku} — ${item.name}`,
    };
    navigate('/receipts/new', { state });
  };

  return (
    <div className="space-y-4">
      <PageHeader
        title="Tổng quan kho"
        subtitle="Theo dõi KPI tồn kho theo phân quyền, biểu đồ nhập xuất và các mặt hàng cần bổ sung."
        extra={
          <div className="flex flex-wrap items-center gap-2">
            <Segmented<ChartDaysOption>
              value={days}
              options={[...CHART_DAYS_OPTIONS]}
              onChange={(val) => setDays(val)}
            />
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void dashboardQuery.refetch()}
              loading={dashboardQuery.isFetching}
            >
              Làm mới
            </Button>
            <Button icon={<ScanOutlined />} onClick={() => navigate('/ai/scan')}>
              Quét hóa đơn AI
            </Button>
            <Button icon={<ExportOutlined />} onClick={() => navigate('/issues/new')}>
              Lập phiếu xuất
            </Button>
            <Button
              type="primary"
              icon={<PlusOutlined />}
              onClick={() => navigate('/receipts/new')}
            >
              Lập phiếu nhập
            </Button>
          </div>
        }
      />

      {dashboardQuery.isError ? (
        <Alert
          type="error"
          showIcon
          message="Không thể tải dữ liệu tổng quan kho"
          description={extractErrorMessage(dashboardQuery.error)}
          action={
            <Button size="small" danger onClick={() => void dashboardQuery.refetch()}>
              Thử lại
            </Button>
          }
        />
      ) : null}

      {dashboardQuery.isLoading ? (
        <div className="space-y-4">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {Array.from({ length: isAdmin ? 6 : 5 }).map((_, idx) => (
              <Card key={idx} className="border-slate-200 shadow-xs">
                <Skeleton active paragraph={{ rows: 1 }} />
              </Card>
            ))}
          </div>
          <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
            <Card className="border-slate-200 shadow-xs xl:col-span-7">
              <Skeleton active paragraph={{ rows: 8 }} />
            </Card>
            <Card className="border-slate-200 shadow-xs xl:col-span-5">
              <Skeleton active paragraph={{ rows: 8 }} />
            </Card>
          </div>
        </div>
      ) : summary ? (
        <>
          <div
            className={
              showCostCard
                ? 'grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3'
                : 'grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5'
            }
          >
            <KpiCard
              title="Tổng sản phẩm đang bán"
              value={<AnimatedNumber value={summary.totalActiveProducts} format={formatKpiCount} />}
              subtitle="Danh mục SKU đang hoạt động"
              icon={<AppstoreOutlined />}
              iconClassName="bg-slate-100 text-brand-navy"
              onClick={() => navigate('/products')}
            />

            <KpiCard
              title="Sản phẩm sắp hết"
              value={<AnimatedNumber value={summary.lowStockCount} format={formatKpiCount} />}
              subtitle="Chạm để lọc sản phẩm sắp hết"
              icon={<WarningOutlined />}
              iconClassName={
                summary.lowStockCount > 0
                  ? 'bg-amber-50 text-amber-600'
                  : 'bg-emerald-50 text-emerald-600'
              }
              valueClassName={summary.lowStockCount > 0 ? 'text-amber-600' : 'text-emerald-600'}
              accentBorderClassName={
                summary.lowStockCount > 0 ? 'border-amber-200' : 'border-slate-200'
              }
              spotlightColor="rgba(245, 158, 11, 0.16)"
              onClick={() => navigate('/products?lowStockOnly=true')}
            />

            <KpiCard
              title="Hết hàng"
              value={<AnimatedNumber value={summary.outOfStockCount} format={formatKpiCount} />}
              subtitle={
                summary.outOfStockCount > 0
                  ? 'Chạm để mở Cảnh báo tồn kho AI'
                  : 'Không có SKU hết hàng'
              }
              icon={<StopOutlined />}
              iconClassName={
                summary.outOfStockCount > 0
                  ? 'bg-red-50 text-red-600'
                  : 'bg-emerald-50 text-emerald-600'
              }
              valueClassName={summary.outOfStockCount > 0 ? 'text-red-600' : 'text-emerald-600'}
              accentBorderClassName={
                summary.outOfStockCount > 0 ? 'border-red-200' : 'border-slate-200'
              }
              spotlightColor="rgba(239, 68, 68, 0.15)"
              onClick={() => navigate('/ai/alerts')}
            />

            <KpiCard
              title="Tổng số lượng tồn"
              value={<AnimatedNumber value={summary.totalInventoryUnits} format={formatKpiCount} />}
              subtitle="Tổng đơn vị hàng hóa trong kho"
              icon={<InboxOutlined />}
              iconClassName="bg-teal-50 text-teal-600"
              onClick={() => navigate('/products')}
            />

            <KpiCard
              title="Phiếu nhập / xuất (7 ngày)"
              value={`${formatKpiCount(summary.last7dReceiptsCount)} / ${formatKpiCount(summary.last7dIssuesCount)}`}
              subtitle={`Hôm nay: ${formatKpiCount(summary.todayReceiptsCount)} nhập • ${formatKpiCount(summary.todayIssuesCount)} xuất`}
              icon={<ImportOutlined />}
              iconClassName="bg-blue-50 text-brand-navy"
              spotlightColor="rgba(56, 189, 248, 0.15)"
              onClick={() => navigate('/movements')}
            />

            {showCostCard ? (
              <KpiCard
                title="Tổng giá trị tồn kho (Giá vốn)"
                value={
                  <AnimatedNumber
                    value={summary.totalInventoryCostValue ?? 0}
                    format={(val) => formatKpiCost(Math.round(val))}
                  />
                }
                subtitle="Chỉ hiển thị cho Quản trị viên"
                icon={<DollarOutlined />}
                iconClassName="bg-emerald-50 text-emerald-700"
                valueClassName="text-emerald-700"
                accentBorderClassName="border-emerald-200"
                spotlightColor="rgba(16, 185, 129, 0.16)"
              />
            ) : null}
          </div>

          <Warehouse3DCard />

          <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
            <Card
              className="border-slate-200 shadow-xs xl:col-span-7"
              title={
                <div className="flex items-center gap-2">
                  <BarChartOutlined className="text-brand-teal" />
                  <span>Biểu đồ nhập – xuất kho ({summary.chartDays} ngày gần nhất)</span>
                </div>
              }
              extra={
                <span className="text-xs text-slate-500">Đơn vị: số lượng hàng hóa</span>
              }
            >
              {hasChartActivity ? (
                <div className="h-[340px] w-full min-w-0">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart
                      data={chartData}
                      margin={{ top: 10, right: 12, left: -8, bottom: 4 }}
                      barGap={4}
                    >
                      <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" vertical={false} />
                      <XAxis
                        dataKey="shortDate"
                        tick={{ fill: '#64748B', fontSize: 12 }}
                        axisLine={{ stroke: '#E2E8F0' }}
                        tickLine={false}
                      />
                      <YAxis
                        allowDecimals={false}
                        tick={{ fill: '#64748B', fontSize: 12 }}
                        axisLine={false}
                        tickLine={false}
                      />
                      <RechartsTooltip
                        cursor={{ fill: '#F1F5F9' }}
                        content={<MovementTooltip showInboundCost={showCostCard} />}
                      />
                      <Legend
                        iconType="circle"
                        wrapperStyle={{ fontSize: 12, paddingTop: 8 }}
                      />
                      <Bar
                        dataKey="totalInQty"
                        name="Nhập kho"
                        fill="#0D9488"
                        radius={[4, 4, 0, 0]}
                        maxBarSize={28}
                      />
                      <Bar
                        dataKey="totalOutQty"
                        name="Xuất kho"
                        fill="#1E3A5F"
                        radius={[4, 4, 0, 0]}
                        maxBarSize={28}
                      />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              ) : (
                <div className="flex h-[340px] items-center justify-center">
                  <Empty
                    description={
                      <div className="text-slate-500">
                        Chưa có giao dịch nhập hoặc xuất kho trong {summary.chartDays} ngày qua.
                      </div>
                    }
                  />
                </div>
              )}
            </Card>

            <Card
              className="border-slate-200 shadow-xs xl:col-span-5"
              title={
                <div className="flex items-center gap-2">
                  <AlertOutlined className="text-amber-600" />
                  <span>Top 5 sản phẩm cần nhập gấp</span>
                </div>
              }
              extra={
                <Button
                  type="link"
                  size="small"
                  className="!px-0 font-medium"
                  onClick={() => navigate('/ai/alerts')}
                >
                  Xem phân tích AI <ArrowRightOutlined />
                </Button>
              }
              styles={{ body: { padding: urgentProducts.length > 0 ? '8px 20px 16px' : 20 } }}
            >
              {urgentProducts.length === 0 ? (
                <div className="flex h-[300px] items-center justify-center">
                  <Empty description="Tồn kho các mặt hàng đang ở mức an toàn." />
                </div>
              ) : (
                <div className="divide-y divide-solid divide-slate-100">
                  {urgentProducts.map((item) => {
                    const severity = classifyUrgentProduct(item);
                    return (
                      <div
                        key={item.productId}
                        className="flex flex-wrap items-center justify-between gap-3 py-3"
                      >
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-mono-code text-xs font-semibold text-brand-navy">
                              {item.sku}
                            </span>
                            <Tag color={severity.color} className="!m-0 text-[11px] font-medium">
                              {severity.label}
                            </Tag>
                          </div>
                          <div className="mt-0.5 truncate text-sm font-medium text-slate-900">
                            {item.name}
                          </div>
                          <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-slate-500">
                            <span>
                              Tồn/Ngưỡng:{' '}
                              <strong
                                className={`tabular-nums ${
                                  item.currentStock <= 0 ? 'text-red-600' : 'text-slate-800'
                                }`}
                              >
                                {formatNumber(item.currentStock)}
                              </strong>
                              <span className="tabular-nums text-slate-400">
                                {' '}
                                / {formatNumber(item.minStockThreshold)} {item.unit}
                              </span>
                            </span>
                            <span className="tabular-nums">
                              Bán 7n: <strong>{formatNumber(item.soldLast7d)}</strong> • 30n:{' '}
                              <strong>{formatNumber(item.soldLast30d)}</strong>
                            </span>
                          </div>
                        </div>
                        <Button
                          size="small"
                          type="primary"
                          ghost
                          onClick={() => handleQuickReceiptForUrgent(item)}
                        >
                          Nhập hàng
                        </Button>
                      </div>
                    );
                  })}
                </div>
              )}
            </Card>
          </div>
        </>
      ) : null}
    </div>
  );
}
