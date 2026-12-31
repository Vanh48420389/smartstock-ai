import { Component, Suspense, lazy, useEffect, useMemo, useState, type ReactNode } from 'react';
import {
  AppstoreOutlined,
  CompassOutlined,
  EyeOutlined,
  PauseCircleOutlined,
  PlayCircleOutlined,
  RightOutlined,
} from '@ant-design/icons';
import { useQuery } from '@tanstack/react-query';
import { Button, Card, Empty, Progress, Segmented, Skeleton, Tag, Tooltip, Typography } from 'antd';
import { useNavigate } from 'react-router-dom';
import { productApi } from '@/features/products/productApi';
import {
  ZONE_STATUS_COLORS,
  ZONE_STATUS_LABELS,
  buildWarehouseZones,
  type WarehouseZoneSummary,
} from '@/features/dashboard/warehouse3dHelpers';

const Warehouse3DScene = lazy(() => import('@/features/dashboard/Warehouse3DScene'));

interface WebGLErrorBoundaryProps {
  fallback: ReactNode;
  children: ReactNode;
}

interface WebGLErrorBoundaryState {
  hasError: boolean;
}

class WebGLErrorBoundary extends Component<WebGLErrorBoundaryProps, WebGLErrorBoundaryState> {
  state: WebGLErrorBoundaryState = { hasError: false };

  static getDerivedStateFromError(): WebGLErrorBoundaryState {
    return { hasError: true };
  }

  render() {
    if (this.state.hasError) {
      return this.props.fallback;
    }
    return this.props.children;
  }
}

function Zone2DFallbackGrid({
  zones,
  selectedCategory,
  onSelectCategory,
}: {
  zones: WarehouseZoneSummary[];
  selectedCategory: string | null;
  onSelectCategory: (category: string) => void;
}) {
  return (
    <div className="grid h-full grid-cols-1 gap-3 overflow-y-auto bg-slate-950 p-4 sm:grid-cols-2">
      {zones.map((zone) => {
        const isSelected = selectedCategory === zone.category;
        const statusColor = ZONE_STATUS_COLORS[zone.status];
        return (
          <button
            key={zone.category}
            type="button"
            onClick={() => onSelectCategory(zone.category)}
            className={`cursor-pointer rounded-xl border border-solid p-3.5 text-left transition-all ${
              isSelected
                ? 'border-teal-400 bg-slate-800/90'
                : 'border-slate-800 bg-slate-900/80 hover:border-slate-600'
            }`}
          >
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2 font-semibold text-white">
                <span
                  className="inline-block h-2.5 w-2.5 rounded-full"
                  style={{ backgroundColor: statusColor }}
                />
                <span className="truncate">{zone.category}</span>
              </div>
              <Tag
                color={
                  zone.status === 'CRITICAL'
                    ? 'error'
                    : zone.status === 'WARNING'
                      ? 'warning'
                      : 'success'
                }
                className="!m-0 text-[11px]"
              >
                {ZONE_STATUS_LABELS[zone.status]}
              </Tag>
            </div>
            <div className="mt-2.5 flex items-center justify-between text-xs text-slate-300 tabular-nums">
              <span>{zone.skuCount} SKU</span>
              <span>Tồn: {zone.totalUnits.toLocaleString('vi-VN')}</span>
            </div>
            <Progress
              percent={Math.round(zone.fillRatio * 100)}
              size="small"
              showInfo={false}
              strokeColor={zone.accentColor}
              trailColor="#1E293B"
              className="!mb-0 !mt-2"
            />
          </button>
        );
      })}
    </div>
  );
}

export function Warehouse3DCard() {
  const navigate = useNavigate();
  const [viewMode, setViewMode] = useState<'3D' | '2D'>('3D');
  const [autoRotate, setAutoRotate] = useState(true);
  const [selectedCategory, setSelectedCategory] = useState<string | null>(null);

  const productsQuery = useQuery({
    queryKey: ['products', 'warehouse-3d-map'],
    queryFn: () =>
      productApi.listProducts({
        page: 0,
        size: 100,
        includeInactive: false,
      }),
    staleTime: 60_000,
  });

  const zones = useMemo(
    () => buildWarehouseZones(productsQuery.data?.items ?? []),
    [productsQuery.data?.items]
  );

  useEffect(() => {
    if (zones.length === 0) {
      return;
    }
    if (!selectedCategory || !zones.some((z) => z.category === selectedCategory)) {
      const priorityZone =
        zones.find((z) => z.status === 'CRITICAL') ??
        zones.find((z) => z.status === 'WARNING') ??
        zones[0];
      setSelectedCategory(priorityZone.category);
    }
  }, [zones, selectedCategory]);

  const activeZone = useMemo(
    () => zones.find((z) => z.category === selectedCategory) ?? zones[0] ?? null,
    [zones, selectedCategory]
  );

  const handleOpenCategory = (category: string) => {
    navigate(`/products?category=${encodeURIComponent(category)}`);
  };

  return (
    <Card
      className="overflow-hidden border-slate-200 shadow-xs"
      styles={{ body: { padding: 0 } }}
      title={
        <div className="flex flex-wrap items-center gap-2 py-1">
          <CompassOutlined className="text-teal-600" />
          <span className="font-semibold text-slate-900">Bản đồ Kệ kho 3D (Dữ liệu thật)</span>
          <Tag color="cyan" className="!m-0 text-[11px]">
            Tương tác 360°
          </Tag>
        </div>
      }
      extra={
        <div className="flex flex-wrap items-center gap-2">
          {viewMode === '3D' ? (
            <Tooltip title={autoRotate ? 'Tạm dừng xoay tự động' : 'Bật xoay tự động'}>
              <Button
                size="small"
                icon={autoRotate ? <PauseCircleOutlined /> : <PlayCircleOutlined />}
                onClick={() => setAutoRotate((prev) => !prev)}
              >
                <span className="hidden sm:inline">{autoRotate ? 'Dừng xoay' : 'Tự xoay'}</span>
              </Button>
            </Tooltip>
          ) : null}
          <Segmented<'3D' | '2D'>
            size="small"
            value={viewMode}
            options={[
              { label: 'Kho 3D', value: '3D' },
              { label: 'Lưới 2D', value: '2D' },
            ]}
            onChange={(val) => setViewMode(val)}
          />
          <Button
            size="small"
            type="primary"
            icon={<CompassOutlined />}
            onClick={() => navigate('/warehouse-3d')}
          >
            <span className="hidden sm:inline">Mở toàn màn hình 3D</span>
          </Button>
        </div>
      }
    >
      {productsQuery.isLoading ? (
        <div className="p-6">
          <Skeleton active paragraph={{ rows: 7 }} />
        </div>
      ) : zones.length === 0 ? (
        <div className="p-8">
          <Empty description="Chưa có sản phẩm nào trong kho để hiển thị mô hình kệ 3D." />
        </div>
      ) : (
        <div className="grid grid-cols-1 xl:grid-cols-12">
          {/* 3D Interactive Canvas Stage */}
          <div className="relative h-[340px] bg-slate-950 sm:h-[390px] xl:col-span-8">
            {viewMode === '3D' ? (
              <WebGLErrorBoundary
                fallback={
                  <Zone2DFallbackGrid
                    zones={zones}
                    selectedCategory={activeZone?.category ?? null}
                    onSelectCategory={setSelectedCategory}
                  />
                }
              >
                <Suspense
                  fallback={
                    <div className="flex h-full items-center justify-center text-sm text-slate-300">
                      Đang khởi tạo không gian kho 3D...
                    </div>
                  }
                >
                  <Warehouse3DScene
                    zones={zones}
                    selectedCategory={activeZone?.category ?? null}
                    autoRotate={autoRotate}
                    onSelectCategory={setSelectedCategory}
                  />
                </Suspense>
              </WebGLErrorBoundary>
            ) : (
              <Zone2DFallbackGrid
                zones={zones}
                selectedCategory={activeZone?.category ?? null}
                onSelectCategory={setSelectedCategory}
              />
            )}

            {/* Legend Overlay */}
            <div className="pointer-events-none absolute bottom-3 left-3 flex flex-wrap items-center gap-3 rounded-lg border border-solid border-slate-700/80 bg-slate-900/85 px-3 py-1.5 text-[11px] text-slate-200 backdrop-blur-md">
              <span className="inline-flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-emerald-500" /> Ổn định
              </span>
              <span className="inline-flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-amber-500" /> Sắp hết
              </span>
              <span className="inline-flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-red-500" /> Hết hàng
              </span>
              {viewMode === '3D' ? (
                <span className="hidden text-slate-400 sm:inline">
                  • Kéo để xoay 360° • Cuộn để thu phóng • Chạm kệ để xem chi tiết
                </span>
              ) : null}
            </div>
          </div>

          {/* Right Inspector Panel */}
          <div className="flex flex-col justify-between border-t border-solid border-slate-200 bg-white p-4 xl:col-span-4 xl:border-l xl:border-t-0">
            {activeZone ? (
              <div className="space-y-3">
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">
                      Khu vực kệ đang chọn
                    </div>
                    <Typography.Title level={5} className="!mb-0 !mt-0.5 truncate text-slate-900">
                      {activeZone.category}
                    </Typography.Title>
                  </div>
                  <Tag
                    color={
                      activeZone.status === 'CRITICAL'
                        ? 'error'
                        : activeZone.status === 'WARNING'
                          ? 'warning'
                          : 'success'
                    }
                    className="!m-0 shrink-0 font-medium"
                  >
                    {ZONE_STATUS_LABELS[activeZone.status]}
                  </Tag>
                </div>

                {/* Zone Quick Switch Pills */}
                <div className="flex flex-wrap gap-1.5">
                  {zones.map((z) => {
                    const selected = z.category === activeZone.category;
                    return (
                      <button
                        key={z.category}
                        type="button"
                        onClick={() => setSelectedCategory(z.category)}
                        className={`inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-solid px-2.5 py-0.5 text-[11px] font-medium transition-colors ${
                          selected
                            ? 'border-brand-navy bg-brand-navy text-white'
                            : 'border-slate-200 bg-slate-50 text-slate-700 hover:border-teal-400'
                        }`}
                      >
                        <span
                          className="h-1.5 w-1.5 rounded-full"
                          style={{ backgroundColor: ZONE_STATUS_COLORS[z.status] }}
                        />
                        {z.category}
                      </button>
                    );
                  })}
                </div>

                {/* Zone Metrics */}
                <div className="grid grid-cols-3 gap-2 rounded-lg border border-solid border-slate-100 bg-slate-50 p-2.5 text-center">
                  <div>
                    <div className="text-[11px] text-slate-500">Tổng SKU</div>
                    <div className="text-sm font-bold tabular-nums text-slate-900">
                      {activeZone.skuCount}
                    </div>
                  </div>
                  <div>
                    <div className="text-[11px] text-slate-500">Tổng tồn</div>
                    <div className="text-sm font-bold tabular-nums text-teal-700">
                      {activeZone.totalUnits.toLocaleString('vi-VN')}
                    </div>
                  </div>
                  <div>
                    <div className="text-[11px] text-slate-500">Cảnh báo</div>
                    <div
                      className={`text-sm font-bold tabular-nums ${
                        activeZone.outOfStockCount > 0
                          ? 'text-red-600'
                          : activeZone.lowStockCount > 0
                            ? 'text-amber-600'
                            : 'text-emerald-600'
                      }`}
                    >
                      {activeZone.outOfStockCount + activeZone.lowStockCount}
                    </div>
                  </div>
                </div>

                {/* Product Breakdown List */}
                <div className="max-h-[168px] space-y-1.5 overflow-y-auto pr-1">
                  {activeZone.products.slice(0, 6).map((item) => {
                    const isOut = item.currentStock === 0;
                    const isLow = !isOut && item.currentStock <= item.minStockThreshold;
                    return (
                      <div
                        key={item.id}
                        className="flex items-center justify-between gap-2 rounded-lg border border-solid border-slate-100 px-2.5 py-1.5 text-xs"
                      >
                        <div className="min-w-0">
                          <div className="truncate font-medium text-slate-800">{item.name}</div>
                          <div className="font-mono-code text-[10px] text-slate-400">
                            {item.sku} · Min {item.minStockThreshold}
                          </div>
                        </div>
                        <Tag
                          color={isOut ? 'error' : isLow ? 'warning' : 'default'}
                          className="!m-0 shrink-0 tabular-nums font-semibold"
                        >
                          {item.currentStock} {item.unit}
                        </Tag>
                      </div>
                    );
                  })}
                </div>
              </div>
            ) : null}

            {activeZone ? (
              <div className="mt-4 border-t border-solid border-slate-100 pt-3">
                <Button
                  type="primary"
                  block
                  icon={<AppstoreOutlined />}
                  onClick={() => handleOpenCategory(activeZone.category)}
                >
                  Xem danh mục "{activeZone.category}" <RightOutlined className="text-[10px]" />
                </Button>
              </div>
            ) : (
              <Button icon={<EyeOutlined />} onClick={() => navigate('/products')}>
                Xem tất cả sản phẩm
              </Button>
            )}
          </div>
        </div>
      )}
    </Card>
  );
}
