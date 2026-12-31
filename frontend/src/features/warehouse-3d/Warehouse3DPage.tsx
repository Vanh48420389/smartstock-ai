import { Component, Suspense, lazy, useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import {
  AlertOutlined,
  AppstoreOutlined,
  ArrowRightOutlined,
  CloseOutlined,
  CompassOutlined,
  ExportOutlined,
  FireOutlined,
  HistoryOutlined,
  ImportOutlined,
  MoonOutlined,
  PauseCircleOutlined,
  PlayCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  ScanOutlined,
  SearchOutlined,
  SunOutlined,
  VideoCameraOutlined,
} from '@ant-design/icons';
import { useQuery } from '@tanstack/react-query';
import { Alert, Button, Empty, Progress, Segmented, Select, Slider, Spin, Tag, Tooltip } from 'antd';
import { useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import { dashboardApi } from '@/features/dashboard/dashboardApi';
import type { ReceiptCreateLocationState } from '@/features/receipts/receiptApi';
import {
  OVERVIEW_CAMERA,
  TWIN_STATUS_COLORS,
  TWIN_STATUS_LABELS,
  WAREHOUSE_STATIONS,
  computeHeatColor,
  computeReplaySnapshot,
  detectWebGLSupport,
  getRackCameraTarget,
  searchWarehouseProducts,
  type TwinProductSnapshot,
  type TwinThemeMode,
  type TwinZoneSnapshot,
  type WarehouseStationId,
} from '@/features/warehouse-3d/warehouseDigitalTwinHelpers';
import type { TwinCameraRequest } from '@/features/warehouse-3d/WarehouseDigitalTwinScene';
import { extractErrorMessage, formatDate } from '@/shared/utils/format';

const WarehouseDigitalTwinScene = lazy(
  () => import('@/features/warehouse-3d/WarehouseDigitalTwinScene')
);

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

function getStationIcon(stationId: Exclude<WarehouseStationId, 'overview'>) {
  switch (stationId) {
    case 'racks':
      return <AppstoreOutlined />;
    case 'inbound':
      return <ImportOutlined />;
    case 'outbound':
      return <ExportOutlined />;
    case 'ai-vision':
      return <ScanOutlined />;
    case 'ai-alerts':
      return <AlertOutlined />;
    case 'ledger':
      return <HistoryOutlined />;
  }
}

function Fallback2DDigitalTwin({
  zones,
  activeStation,
  selectedCategory,
  heatmapMode,
  isDark,
  last7dReceiptsCount,
  last7dIssuesCount,
  totalAlertCount,
  onSelectStation,
  onSelectCategory,
}: {
  zones: TwinZoneSnapshot[];
  activeStation: WarehouseStationId;
  selectedCategory: string | null;
  heatmapMode: boolean;
  isDark: boolean;
  last7dReceiptsCount: number;
  last7dIssuesCount: number;
  totalAlertCount: number;
  onSelectStation: (station: Exclude<WarehouseStationId, 'overview'>) => void;
  onSelectCategory: (category: string) => void;
}) {
  return (
    <div
      className={`h-full overflow-y-auto px-4 pb-36 pt-20 sm:px-6 ${
        isDark ? 'bg-slate-950 text-slate-100' : 'bg-slate-100 text-slate-900'
      }`}
    >
      <div className="mx-auto max-w-5xl space-y-5">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {WAREHOUSE_STATIONS.map((st) => {
            const isActive = activeStation === st.id;
            let metricText = st.shortLabel;
            if (st.id === 'inbound') metricText = `${last7dReceiptsCount} phiếu nhập (7d)`;
            if (st.id === 'outbound') metricText = `${last7dIssuesCount} phiếu xuất (7d)`;
            if (st.id === 'ai-alerts') metricText = `${totalAlertCount} mặt hàng cảnh báo`;
            if (st.id === 'racks') metricText = `${zones.length} khu vực kệ`;
            if (st.id === 'ai-vision') metricText = 'Gemini Vision OCR';
            if (st.id === 'ledger') metricText = 'Append-only Ledger';
            return (
              <button
                key={st.id}
                type="button"
                onClick={() => onSelectStation(st.id)}
                className={`cursor-pointer rounded-xl border border-solid p-4 text-left transition-all ${
                  isActive
                    ? 'border-teal-500 bg-teal-500/10 shadow-sm'
                    : isDark
                      ? 'border-slate-800 bg-slate-900 hover:border-slate-600'
                      : 'border-slate-200 bg-white hover:border-teal-400'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="inline-flex items-center gap-2 font-semibold">
                    <span style={{ color: st.accentColor }}>{getStationIcon(st.id)}</span>
                    {st.shortLabel}
                  </span>
                  <Tag className="!m-0 text-[11px]">{metricText}</Tag>
                </div>
                <p className={`mb-0 mt-2 text-xs ${isDark ? 'text-slate-400' : 'text-slate-500'}`}>
                  {st.description}
                </p>
              </button>
            );
          })}
        </div>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {zones.map((zone) => {
            const isSelected = selectedCategory === zone.category;
            const color = heatmapMode
              ? computeHeatColor(zone.heatScore)
              : TWIN_STATUS_COLORS[zone.status];
            return (
              <button
                key={zone.category}
                type="button"
                onClick={() => onSelectCategory(zone.category)}
                className={`cursor-pointer rounded-xl border border-solid p-4 text-left transition-all ${
                  isSelected
                    ? 'border-teal-500 shadow-sm'
                    : isDark
                      ? 'border-slate-800 bg-slate-900 hover:border-slate-600'
                      : 'border-slate-200 bg-white hover:border-teal-400'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="inline-flex items-center gap-2 font-semibold">
                    <span
                      className="inline-block h-2.5 w-2.5 rounded-full"
                      style={{ backgroundColor: color }}
                    />
                    {zone.category}
                  </span>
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
                    {TWIN_STATUS_LABELS[zone.status]}
                  </Tag>
                </div>
                <div className="mt-2 flex items-center justify-between text-xs tabular-nums opacity-80">
                  <span>{zone.skuCount} SKU</span>
                  <span>
                    {heatmapMode
                      ? `Bán 7d: ${zone.sold7d}`
                      : `Tồn: ${zone.totalUnits.toLocaleString('vi-VN')}`}
                  </span>
                </div>
                <Progress
                  percent={
                    heatmapMode
                      ? Math.round(zone.heatScore * 100)
                      : Math.round(zone.fillRatio * 100)
                  }
                  size="small"
                  showInfo={false}
                  strokeColor={color}
                  trailColor={isDark ? '#1E293B' : '#E2E8F0'}
                  className="!mb-0 !mt-2"
                />
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}

export function Warehouse3DPage() {
  const navigate = useNavigate();
  const isAdmin = useAuthStore((state) => state.isAdmin);

  const [webglAvailable] = useState<boolean>(() => detectWebGLSupport());
  const [reducedMotion, setReducedMotion] = useState<boolean>(false);
  const [themeMode, setThemeMode] = useState<TwinThemeMode>('daylight');
  const [heatmapMode, setHeatmapMode] = useState<boolean>(false);
  const [activeStation, setActiveStation] = useState<WarehouseStationId>('overview');
  const [selectedCategory, setSelectedCategory] = useState<string | null>(null);
  const [highlightedProductId, setHighlightedProductId] = useState<number | null>(null);
  const [inspectorOpen, setInspectorOpen] = useState<boolean>(true);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [isAutoTouring, setIsAutoTouring] = useState<boolean>(false);
  const [isReplaying, setIsReplaying] = useState<boolean>(false);
  const [dateIndex, setDateIndex] = useState<number>(29);
  const [cameraRequest, setCameraRequest] = useState<TwinCameraRequest>({
    pos: OVERVIEW_CAMERA.pos,
    lookAt: OVERVIEW_CAMERA.lookAt,
    seq: 0,
  });

  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) {
      return;
    }
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    setReducedMotion(mq.matches);
    const handler = (event: MediaQueryListEvent) => setReducedMotion(event.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, []);

  const replayQuery = useQuery({
    queryKey: ['dashboard', 'warehouse-replay', 30],
    queryFn: () => dashboardApi.getWarehouseReplay(30),
    staleTime: 30_000,
  });

  const summaryQuery = useQuery({
    queryKey: ['dashboard', 'summary', { days: 14 }],
    queryFn: () => dashboardApi.getSummary(14),
    staleTime: 30_000,
  });

  const totalTimelineDays = replayQuery.data?.timelineDates.length ?? 0;

  useEffect(() => {
    if (totalTimelineDays > 0) {
      setDateIndex(totalTimelineDays - 1);
    }
  }, [totalTimelineDays]);

  const snapshot = useMemo(() => {
    if (!replayQuery.data) {
      return null;
    }
    return computeReplaySnapshot(replayQuery.data, dateIndex);
  }, [replayQuery.data, dateIndex]);

  useEffect(() => {
    if (!snapshot || snapshot.zones.length === 0) {
      return;
    }
    if (!selectedCategory || !snapshot.zones.some((z) => z.category === selectedCategory)) {
      const priorityZone =
        snapshot.zones.find((z) => z.status === 'CRITICAL') ??
        snapshot.zones.find((z) => z.status === 'WARNING') ??
        snapshot.zones[0];
      setSelectedCategory(priorityZone.category);
    }
  }, [snapshot, selectedCategory]);

  const moveCamera = useCallback((pos: [number, number, number], lookAt: [number, number, number]) => {
    setCameraRequest((prev) => ({ pos, lookAt, seq: prev.seq + 1 }));
  }, []);

  const handleSelectStation = useCallback(
    (stationId: Exclude<WarehouseStationId, 'overview'>, cancelTour = true) => {
      if (cancelTour) {
        setIsAutoTouring(false);
      }
      const station = WAREHOUSE_STATIONS.find((s) => s.id === stationId);
      if (!station) {
        return;
      }
      setActiveStation(stationId);
      setInspectorOpen(true);
      if (stationId !== 'racks') {
        setHighlightedProductId(null);
      }
      moveCamera(station.cameraPos, station.lookAt);
    },
    [moveCamera]
  );

  const handleSelectCategory = useCallback(
    (category: string) => {
      setIsAutoTouring(false);
      setActiveStation('racks');
      setSelectedCategory(category);
      setInspectorOpen(true);
      if (!snapshot) {
        return;
      }
      const zone = snapshot.zones.find((z) => z.category === category);
      if (zone) {
        const cam = getRackCameraTarget(zone.rackIndex, snapshot.zones.length);
        moveCamera(cam.pos, cam.lookAt);
      }
    },
    [snapshot, moveCamera]
  );

  const handleResetOverview = useCallback(() => {
    setIsAutoTouring(false);
    setActiveStation('overview');
    setHighlightedProductId(null);
    moveCamera(OVERVIEW_CAMERA.pos, OVERVIEW_CAMERA.lookAt);
  }, [moveCamera]);

  // 30-Day Replay timer
  useEffect(() => {
    if (!isReplaying || totalTimelineDays <= 1) {
      return;
    }
    const timer = window.setInterval(() => {
      setDateIndex((prev) => {
        if (prev >= totalTimelineDays - 1) {
          setIsReplaying(false);
          return totalTimelineDays - 1;
        }
        return prev + 1;
      });
    }, 450);
    return () => window.clearInterval(timer);
  }, [isReplaying, totalTimelineDays]);

  const handleToggleReplay = () => {
    if (totalTimelineDays <= 1) {
      return;
    }
    if (!isReplaying && dateIndex >= totalTimelineDays - 1) {
      setDateIndex(0);
    }
    setIsReplaying((prev) => !prev);
  };

  // Auto-tour mode for defense presentation
  useEffect(() => {
    if (!isAutoTouring) {
      return;
    }
    const stationOrder = WAREHOUSE_STATIONS.map((s) => s.id);
    const currentIdx = stationOrder.indexOf(activeStation === 'overview' ? 'racks' : activeStation);
    const startIdx = currentIdx >= 0 ? currentIdx : 0;
    let pointer = startIdx;

    const timer = window.setInterval(() => {
      pointer = (pointer + 1) % stationOrder.length;
      handleSelectStation(stationOrder[pointer], false);
    }, 4500);

    return () => window.clearInterval(timer);
  }, [isAutoTouring, activeStation, handleSelectStation]);

  const handleToggleAutoTour = () => {
    if (!isAutoTouring) {
      setIsAutoTouring(true);
      handleSelectStation('racks', false);
    } else {
      setIsAutoTouring(false);
    }
  };

  const handleUserInteract = useCallback(() => {
    setIsAutoTouring(false);
  }, []);

  // Keyboard shortcuts for fast station navigation
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      if (
        target &&
        (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.isContentEditable)
      ) {
        return;
      }
      if (event.key === 'Escape') {
        handleResetOverview();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [handleResetOverview]);

  const searchOptions = useMemo(() => {
    if (!snapshot) {
      return [];
    }
    return searchWarehouseProducts(snapshot.products, searchQuery, 10).map((item) => ({
      value: item.id,
      label: `${item.sku} — ${item.name} (${item.stockAtDate} ${item.unit})`,
    }));
  }, [snapshot, searchQuery]);

  const handleSearchSelect = (productId: number | undefined) => {
    if (!productId || !snapshot) {
      setHighlightedProductId(null);
      return;
    }
    const found = snapshot.products.find((p) => p.id === productId);
    if (!found) {
      return;
    }
    setIsAutoTouring(false);
    setHighlightedProductId(found.id);
    setActiveStation('racks');
    setSelectedCategory(found.category);
    setInspectorOpen(true);

    const zone = snapshot.zones.find((z) => z.category === found.category);
    if (zone) {
      const cam = getRackCameraTarget(zone.rackIndex, snapshot.zones.length);
      moveCamera(cam.pos, cam.lookAt);
    }
  };

  const highlightedProduct: TwinProductSnapshot | null = useMemo(() => {
    if (!snapshot || highlightedProductId === null) {
      return null;
    }
    return snapshot.products.find((p) => p.id === highlightedProductId) ?? null;
  }, [snapshot, highlightedProductId]);

  const activeZone = useMemo(() => {
    if (!snapshot || snapshot.zones.length === 0) {
      return null;
    }
    return snapshot.zones.find((z) => z.category === selectedCategory) ?? snapshot.zones[0];
  }, [snapshot, selectedCategory]);

  const activeStationConfig = useMemo(
    () =>
      activeStation === 'overview'
        ? null
        : WAREHOUSE_STATIONS.find((s) => s.id === activeStation) ?? null,
    [activeStation]
  );

  const handleQuickReceipt = (item: TwinProductSnapshot) => {
    const suggestedQty = Math.max(item.minStockThreshold * 2 - item.stockAtDate, 10);
    const state: ReceiptCreateLocationState = {
      prefillItems: [
        {
          productId: item.id,
          sku: item.sku,
          productName: item.name,
          unit: item.unit,
          quantity: suggestedQty,
        },
      ],
      sourceLabel: 'Kho 3D (Digital Twin)',
      note: `Bổ sung tồn kho từ bản đồ 3D cho ${item.sku} — ${item.name}`,
    };
    navigate('/receipts/new', { state });
  };

  const isDark = themeMode === 'dark';
  const glassSurface = isDark
    ? 'border-slate-700/80 bg-slate-900/80 text-slate-100'
    : 'border-white/80 bg-white/85 text-slate-900';

  const totalAlertCount = (snapshot?.lowStockCount ?? 0) + (snapshot?.outOfStockCount ?? 0);
  const last7dReceiptsCount = summaryQuery.data?.last7dReceiptsCount ?? 0;
  const last7dIssuesCount = summaryQuery.data?.last7dIssuesCount ?? 0;

  return (
    <div
      className={`relative -m-4 h-[calc(100vh-60px)] min-h-[560px] overflow-hidden sm:-m-6 ${
        isDark ? 'bg-slate-950' : 'bg-[#EDF2F7]'
      }`}
    >
      {/* Full-Screen 3D Canvas Stage (with Automatic 2D Fallback) */}
      {replayQuery.isLoading ? (
        <div className="flex h-full flex-col items-center justify-center gap-3">
          <Spin size="large" />
          <div className={`text-sm font-medium ${isDark ? 'text-slate-300' : 'text-slate-600'}`}>
            Đang tải dữ liệu tồn kho 30 ngày cho Kho 3D...
          </div>
        </div>
      ) : replayQuery.isError ? (
        <div className="flex h-full items-center justify-center p-6">
          <Alert
            type="error"
            showIcon
            message="Không thể tải dữ liệu mô phỏng Kho 3D"
            description={extractErrorMessage(replayQuery.error)}
            action={
              <Button size="small" danger onClick={() => void replayQuery.refetch()}>
                Thử lại
              </Button>
            }
          />
        </div>
      ) : !snapshot || snapshot.zones.length === 0 ? (
        <div className="flex h-full items-center justify-center p-6">
          <Empty description="Chưa có sản phẩm nào trong kho để hiển thị Digital Twin 3D." />
        </div>
      ) : webglAvailable ? (
        <WebGLErrorBoundary
          fallback={
            <Fallback2DDigitalTwin
              zones={snapshot.zones}
              activeStation={activeStation}
              selectedCategory={selectedCategory}
              heatmapMode={heatmapMode}
              isDark={isDark}
              last7dReceiptsCount={last7dReceiptsCount}
              last7dIssuesCount={last7dIssuesCount}
              totalAlertCount={totalAlertCount}
              onSelectStation={(st) => handleSelectStation(st)}
              onSelectCategory={handleSelectCategory}
            />
          }
        >
          <Suspense
            fallback={
              <div className="flex h-full flex-col items-center justify-center gap-3">
                <Spin size="large" />
                <div className={`text-sm ${isDark ? 'text-slate-300' : 'text-slate-600'}`}>
                  Đang khởi tạo không gian 3D WebGL...
                </div>
              </div>
            }
          >
            <WarehouseDigitalTwinScene
              zones={snapshot.zones}
              activeStation={activeStation}
              selectedCategory={selectedCategory}
              highlightedProduct={highlightedProduct}
              heatmapMode={heatmapMode}
              themeMode={themeMode}
              reducedMotion={reducedMotion}
              last7dReceiptsCount={last7dReceiptsCount}
              last7dIssuesCount={last7dIssuesCount}
              totalAlertCount={totalAlertCount}
              outOfStockCount={snapshot.outOfStockCount}
              cameraRequest={cameraRequest}
              onSelectStation={(st) => handleSelectStation(st)}
              onSelectCategory={handleSelectCategory}
              onUserInteract={handleUserInteract}
            />
          </Suspense>
        </WebGLErrorBoundary>
      ) : (
        <Fallback2DDigitalTwin
          zones={snapshot.zones}
          activeStation={activeStation}
          selectedCategory={selectedCategory}
          heatmapMode={heatmapMode}
          isDark={isDark}
          last7dReceiptsCount={last7dReceiptsCount}
          last7dIssuesCount={last7dIssuesCount}
          totalAlertCount={totalAlertCount}
          onSelectStation={(st) => handleSelectStation(st)}
          onSelectCategory={handleSelectCategory}
        />
      )}

      {/* Top Floating Glass HUD */}
      <div className="pointer-events-none absolute left-3 right-3 top-3 z-20 flex flex-wrap items-center justify-between gap-2 sm:left-4 sm:right-4 sm:top-4">
        <div
          className={`pointer-events-auto flex flex-wrap items-center gap-2 rounded-2xl border border-solid px-3 py-2 shadow-lg backdrop-blur-md ${glassSurface}`}
        >
          <div className="flex items-center gap-2 pr-1">
            <CompassOutlined className="text-base text-teal-600" />
            <span className="text-sm font-bold tracking-tight">Kho 3D</span>
          </div>

          <Select<number>
            showSearch
            allowClear
            filterOption={false}
            placeholder="Tìm vị trí SKU / tên hàng..."
            prefix={<SearchOutlined className="text-slate-400" />}
            value={highlightedProductId ?? undefined}
            onSearch={setSearchQuery}
            onChange={(val) => handleSearchSelect(val)}
            options={searchOptions}
            className="w-[210px] sm:w-[260px]"
            aria-label="Tìm vị trí sản phẩm trong kho 3D"
          />
        </div>

        <div
          className={`pointer-events-auto flex flex-wrap items-center gap-1.5 rounded-2xl border border-solid px-2.5 py-1.5 shadow-lg backdrop-blur-md ${glassSurface}`}
        >
          <Segmented<'stock' | 'heat'>
            size="small"
            value={heatmapMode ? 'heat' : 'stock'}
            options={[
              { label: 'Tồn kho', value: 'stock' },
              {
                label: (
                  <span className="inline-flex items-center gap-1">
                    <FireOutlined /> Nhiệt bán
                  </span>
                ),
                value: 'heat',
              },
            ]}
            onChange={(val) => setHeatmapMode(val === 'heat')}
          />

          <Tooltip title={isDark ? 'Chuyển nền Sáng (máy chiếu)' : 'Chuyển nền Tối (Neon)'}>
            <Button
              size="small"
              icon={isDark ? <SunOutlined /> : <MoonOutlined />}
              onClick={() => setThemeMode((prev) => (prev === 'daylight' ? 'dark' : 'daylight'))}
              aria-label="Đổi chế độ ánh sáng 3D"
            />
          </Tooltip>

          <Tooltip title="Tự động đi qua 6 khu vực để thuyết trình">
            <Button
              size="small"
              type={isAutoTouring ? 'primary' : 'default'}
              icon={<VideoCameraOutlined />}
              onClick={handleToggleAutoTour}
            >
              <span className="hidden md:inline">{isAutoTouring ? 'Dừng tour' : 'Thuyết trình'}</span>
            </Button>
          </Tooltip>

          <Tooltip title="Đưa camera về toàn cảnh (Esc)">
            <Button size="small" icon={<ReloadOutlined />} onClick={handleResetOverview}>
              <span className="hidden lg:inline">Toàn cảnh</span>
            </Button>
          </Tooltip>

          <Button size="small" onClick={() => navigate('/dashboard')}>
            Giao diện 2D
          </Button>
        </div>
      </div>

      {/* Right Floating Glass Inspector Panel */}
      {inspectorOpen && snapshot && (activeStation !== 'overview' || activeZone) ? (
        <aside
          className={`absolute right-3 top-20 z-20 hidden max-h-[calc(100%-195px)] w-[320px] flex-col overflow-hidden rounded-2xl border border-solid shadow-xl backdrop-blur-md lg:flex sm:right-4 ${glassSurface}`}
        >
          <div
            className={`flex items-start justify-between gap-2 border-b border-solid px-4 py-3 ${
              isDark ? 'border-slate-800' : 'border-slate-200/80'
            }`}
          >
            <div className="min-w-0">
              <div className={`text-[11px] font-medium uppercase tracking-wider ${isDark ? 'text-slate-400' : 'text-slate-500'}`}>
                {activeStation === 'racks' || activeStation === 'overview'
                  ? 'Chi tiết khu vực kệ'
                  : 'Trạm nghiệp vụ'}
              </div>
              <div className="truncate text-base font-bold">
                {activeStation === 'racks' || activeStation === 'overview'
                  ? activeZone?.category ?? 'Khu vực kệ'
                  : activeStationConfig?.label}
              </div>
            </div>
            <Button
              type="text"
              size="small"
              icon={<CloseOutlined />}
              onClick={() => setInspectorOpen(false)}
              aria-label="Thu gọn bảng thông tin"
            />
          </div>

          <div className="flex-1 space-y-3 overflow-y-auto p-4">
            {activeStation === 'racks' || activeStation === 'overview' ? (
              activeZone ? (
                <>
                  <div className="flex flex-wrap gap-1.5">
                    {snapshot.zones.map((z) => {
                      const active = z.category === activeZone.category;
                      const dotColor = heatmapMode
                        ? computeHeatColor(z.heatScore)
                        : TWIN_STATUS_COLORS[z.status];
                      return (
                        <button
                          key={z.category}
                          type="button"
                          onClick={() => handleSelectCategory(z.category)}
                          className={`inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-solid px-2.5 py-0.5 text-[11px] font-medium transition-colors ${
                            active
                              ? 'border-brand-navy bg-brand-navy text-white'
                              : isDark
                                ? 'border-slate-700 bg-slate-800 text-slate-200 hover:border-teal-400'
                                : 'border-slate-200 bg-slate-50 text-slate-700 hover:border-teal-400'
                          }`}
                        >
                          <span
                            className="h-1.5 w-1.5 rounded-full"
                            style={{ backgroundColor: dotColor }}
                          />
                          {z.category}
                        </button>
                      );
                    })}
                  </div>

                  <div
                    className={`grid grid-cols-3 gap-2 rounded-xl border border-solid p-2.5 text-center ${
                      isDark ? 'border-slate-800 bg-slate-950/60' : 'border-slate-100 bg-slate-50'
                    }`}
                  >
                    <div>
                      <div className="text-[10px] opacity-65">SKU</div>
                      <div className="text-sm font-bold tabular-nums">{activeZone.skuCount}</div>
                    </div>
                    <div>
                      <div className="text-[10px] opacity-65">Tồn ({formatDate(snapshot.date).slice(0, 5)})</div>
                      <div className="text-sm font-bold tabular-nums text-teal-600">
                        {activeZone.totalUnits.toLocaleString('vi-VN')}
                      </div>
                    </div>
                    <div>
                      <div className="text-[10px] opacity-65">Bán 7 ngày</div>
                      <div className="text-sm font-bold tabular-nums text-amber-600">
                        {activeZone.sold7d.toLocaleString('vi-VN')}
                      </div>
                    </div>
                  </div>

                  <div className="space-y-1.5">
                    {activeZone.products.map((item) => {
                      const isHit = highlightedProductId === item.id;
                      const isOut = item.stockAtDate === 0;
                      const isLow = !isOut && item.stockAtDate <= item.minStockThreshold;
                      return (
                        <div
                          key={item.id}
                          className={`rounded-lg border border-solid p-2 text-xs transition-colors ${
                            isHit
                              ? 'border-cyan-500 bg-cyan-500/10'
                              : isDark
                                ? 'border-slate-800 bg-slate-950/40'
                                : 'border-slate-100 bg-white'
                          }`}
                        >
                          <div className="flex items-start justify-between gap-2">
                            <div className="min-w-0">
                              <div className="truncate font-semibold">{item.name}</div>
                              <div className="font-mono-code text-[10px] opacity-60">
                                {item.sku} · Min {item.minStockThreshold}
                              </div>
                            </div>
                            <Tag
                              color={isOut ? 'error' : isLow ? 'warning' : 'success'}
                              className="!m-0 shrink-0 tabular-nums font-semibold"
                            >
                              {item.stockAtDate} {item.unit}
                            </Tag>
                          </div>
                          {isHit || isOut || isLow ? (
                            <div className="mt-1.5 flex justify-end">
                              <Button
                                size="small"
                                type={isHit ? 'primary' : 'default'}
                                icon={<PlusOutlined />}
                                onClick={() => handleQuickReceipt(item)}
                              >
                                Nhập thêm
                              </Button>
                            </div>
                          ) : null}
                        </div>
                      );
                    })}
                  </div>

                  <Button
                    type="primary"
                    block
                    icon={<AppstoreOutlined />}
                    onClick={() =>
                      navigate(`/products?category=${encodeURIComponent(activeZone.category)}`)
                    }
                  >
                    Xem danh mục "{activeZone.category}"
                  </Button>
                </>
              ) : null
            ) : activeStationConfig ? (
              <div className="space-y-3">
                <p className={`m-0 text-xs leading-relaxed ${isDark ? 'text-slate-300' : 'text-slate-600'}`}>
                  {activeStationConfig.description}
                </p>

                {activeStationConfig.id === 'inbound' ? (
                  <div className={`rounded-xl border border-solid p-3 text-center ${isDark ? 'border-slate-800 bg-slate-950/50' : 'border-slate-100 bg-slate-50'}`}>
                    <div className="text-xs opacity-70">Phiếu nhập đã duyệt (7 ngày)</div>
                    <div className="mt-1 text-2xl font-bold tabular-nums text-sky-600">
                      {last7dReceiptsCount}
                    </div>
                  </div>
                ) : null}

                {activeStationConfig.id === 'outbound' ? (
                  <div className={`rounded-xl border border-solid p-3 text-center ${isDark ? 'border-slate-800 bg-slate-950/50' : 'border-slate-100 bg-slate-50'}`}>
                    <div className="text-xs opacity-70">Phiếu xuất đã duyệt (7 ngày)</div>
                    <div className="mt-1 text-2xl font-bold tabular-nums text-blue-600">
                      {last7dIssuesCount}
                    </div>
                  </div>
                ) : null}

                {activeStationConfig.id === 'ai-alerts' ? (
                  <div className={`grid grid-cols-2 gap-2 rounded-xl border border-solid p-3 text-center ${isDark ? 'border-slate-800 bg-slate-950/50' : 'border-slate-100 bg-slate-50'}`}>
                    <div>
                      <div className="text-[11px] opacity-70">Sắp hết</div>
                      <div className="text-xl font-bold tabular-nums text-amber-500">
                        {snapshot.lowStockCount}
                      </div>
                    </div>
                    <div>
                      <div className="text-[11px] opacity-70">Hết hàng</div>
                      <div className="text-xl font-bold tabular-nums text-red-500">
                        {snapshot.outOfStockCount}
                      </div>
                    </div>
                  </div>
                ) : null}

                {activeStationConfig.id === 'ledger' && isAdmin ? (
                  <Alert
                    type="info"
                    showIcon
                    className="!text-xs"
                    message="Quyền ADMIN: Bạn có thể mở modal Điều chỉnh kiểm kê trực tiếp trong trang Sổ cái."
                  />
                ) : null}

                <div className="space-y-2 pt-1">
                  <Button
                    type="primary"
                    block
                    onClick={() => navigate(activeStationConfig.primaryRoute)}
                  >
                    {activeStationConfig.primaryActionLabel} <ArrowRightOutlined />
                  </Button>
                  {activeStationConfig.secondaryRoute && activeStationConfig.secondaryActionLabel ? (
                    <Button
                      block
                      onClick={() => navigate(activeStationConfig.secondaryRoute as string)}
                    >
                      {activeStationConfig.secondaryActionLabel}
                    </Button>
                  ) : null}
                </div>
              </div>
            ) : null}
          </div>
        </aside>
      ) : null}

      {/* Bottom Floating HUD: 30-Day Replay Timeline + Spatial Dock */}
      {snapshot ? (
        <div className="pointer-events-none absolute bottom-3 left-3 right-3 z-20 flex flex-col items-center gap-2 sm:bottom-4 sm:left-4 sm:right-4">
          {/* 30-Day Stock Replay Bar */}
          <div
            className={`pointer-events-auto flex w-full max-w-3xl flex-wrap items-center gap-3 rounded-2xl border border-solid px-3.5 py-2 shadow-lg backdrop-blur-md ${glassSurface}`}
          >
            <Button
              size="small"
              type={isReplaying ? 'primary' : 'default'}
              shape="circle"
              icon={isReplaying ? <PauseCircleOutlined /> : <PlayCircleOutlined />}
              onClick={handleToggleReplay}
              aria-label={isReplaying ? 'Tạm dừng tua lại' : 'Phát tua lại 30 ngày'}
            />
            <div className="min-w-[140px] flex-1">
              <Slider
                min={0}
                max={Math.max(0, snapshot.totalDays - 1)}
                value={snapshot.dayIndex}
                onChange={(val) => {
                  setIsReplaying(false);
                  setDateIndex(val);
                }}
                tooltip={{
                  formatter: (idx) => {
                    const iso = replayQuery.data?.timelineDates[idx ?? 0];
                    return iso ? formatDate(iso) : '';
                  },
                }}
                className="!my-1"
              />
            </div>
            <div className="flex flex-wrap items-center gap-1.5 text-[11px] tabular-nums">
              <Tag color="geekblue" className="!m-0 font-semibold">
                {formatDate(snapshot.date)}
              </Tag>
              <Tag color="success" className="!m-0">
                +{snapshot.dayInQty}
              </Tag>
              <Tag color="volcano" className="!m-0">
                -{snapshot.dayOutQty}
              </Tag>
              <span className="hidden font-semibold sm:inline">
                Tồn: {snapshot.totalUnits.toLocaleString('vi-VN')}
              </span>
            </div>
          </div>

          {/* Spatial Dock (6 Interactive Stations) */}
          <nav
            aria-label="Thanh điều hướng trạm Kho 3D"
            className={`pointer-events-auto flex max-w-full items-center gap-1 overflow-x-auto rounded-2xl border border-solid p-1.5 shadow-xl backdrop-blur-md ${glassSurface}`}
          >
            {WAREHOUSE_STATIONS.map((station) => {
              const active = activeStation === station.id;
              return (
                <button
                  key={station.id}
                  type="button"
                  onClick={() => handleSelectStation(station.id)}
                  className={`inline-flex shrink-0 cursor-pointer items-center gap-1.5 rounded-xl border-0 px-3 py-1.5 text-xs font-medium transition-all ${
                    active
                      ? 'bg-brand-navy text-white shadow-sm'
                      : isDark
                        ? 'bg-transparent text-slate-300 hover:bg-slate-800 hover:text-white'
                        : 'bg-transparent text-slate-700 hover:bg-slate-100 hover:text-slate-900'
                  }`}
                >
                  <span style={{ color: active ? '#2DD4BF' : station.accentColor }}>
                    {getStationIcon(station.id)}
                  </span>
                  <span>{station.shortLabel}</span>
                </button>
              );
            })}
          </nav>
        </div>
      ) : null}
    </div>
  );
}
