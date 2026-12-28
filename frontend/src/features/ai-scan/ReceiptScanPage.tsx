import { useEffect, useMemo, useState } from 'react';
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  DeleteOutlined,
  FolderOpenOutlined,
  HistoryOutlined,
  PlusOutlined,
  ScanOutlined,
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
  DatePicker,
  Divider,
  Form,
  Input,
  InputNumber,
  Popconfirm,
  Result,
  Row,
  Select,
  Space,
  Switch,
  Table,
  Tabs,
  Tag,
  Tooltip,
} from 'antd';
import type { TableProps } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import {
  aiScanApi,
  invalidateAiScanRelatedQueries,
  type AiReceiptConfirmPayload,
  type AiScanLogSummaryResponse,
  type AiScanStatus,
  type ReceiptScanPreviewResponse,
} from '@/features/ai-scan/aiScanApi';
import {
  buildEditableRowsFromPreview,
  canConfirmAiScan,
  computeScanGrandTotal,
  computeScanLineTotal,
  countInvalidAiScanRows,
  formatConfidencePercent,
  formatLatency,
  getConfidenceBadgeColor,
  getMatchStatusMeta,
  getScanStatusMeta,
  getWarningTagMeta,
  isGrandTotalMismatch,
  rowHasCriticalWarning,
  rowHasWarning,
  type EditableScanRow,
} from '@/features/ai-scan/aiScanHelpers';
import { InvoiceImageViewer } from '@/features/ai-scan/InvoiceImageViewer';
import { ScanUploadDropzone } from '@/features/ai-scan/ScanUploadDropzone';
import { productApi, type ProductResponse } from '@/features/products/productApi';
import {
  QuickCreateProductModal,
  type QuickCreateProductInitialValues,
} from '@/features/products/QuickCreateProductModal';
import type { ReceiptResponse } from '@/features/receipts/receiptApi';
import { supplierApi } from '@/features/suppliers/supplierApi';
import { SupplierFormModal } from '@/features/suppliers/SupplierFormModal';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatDateTime, formatNumber, formatVnd } from '@/shared/utils/format';
import { resolveTableQueryParams } from '@/shared/utils/table';

interface SupplierOptionEntry {
  id: number;
  code: string;
  name: string;
  phone?: string | null;
  taxCode?: string | null;
}

interface ProductOptionEntry {
  id: number;
  sku: string;
  name: string;
  unit: string;
  currentStock?: number;
  importPrice?: number;
  barcode?: string | null;
}

interface DraftHeaderFormValues {
  supplierId?: number;
  invoiceNumber?: string;
  receiptDate?: Dayjs;
  saveAsDraft: boolean;
  updateProductImportPrice: boolean;
  note?: string;
}

interface ReceiptScanDraftWorkspaceProps {
  preview: ReceiptScanPreviewResponse;
  onScanAnother: () => void;
  onConfirmed: (receipt: ReceiptResponse) => void;
  onRejected: () => void;
}

const SCAN_STATUS_FILTER_OPTIONS: Array<{ value: AiScanStatus | 'ALL'; label: string }> = [
  { value: 'ALL', label: 'Tất cả trạng thái' },
  { value: 'EXTRACTED', label: 'Chờ kiểm duyệt' },
  { value: 'CONFIRMED', label: 'Đã xác nhận' },
  { value: 'REJECTED', label: 'Đã hủy nháp' },
  { value: 'FAILED', label: 'Thất bại' },
  { value: 'PROCESSING', label: 'Đang xử lý' },
];

function createManualRow(index: number): EditableScanRow {
  return {
    rowKey: `manual-${Date.now()}-${index}-${Math.random().toString(36).slice(2, 6)}`,
    rawSku: null,
    rawName: null,
    rawUnit: null,
    productId: null,
    quantity: 1,
    unitPrice: 0,
    extractedLineTotal: null,
    confidence: null,
    warnings: [],
    matchStatus: 'UNMATCHED',
    note: '',
    matchedProduct: null,
    candidates: [],
  };
}

function parseInitialReceiptDate(rawDate: string | null | undefined): Dayjs {
  if (rawDate) {
    const parsed = dayjs(rawDate);
    if (parsed.isValid()) {
      return parsed;
    }
  }
  return dayjs();
}

function ReceiptScanDraftWorkspace({
  preview,
  onScanAnother,
  onConfirmed,
  onRejected,
}: ReceiptScanDraftWorkspaceProps) {
  const [form] = Form.useForm<DraftHeaderFormValues>();
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const isAdmin = useAuthStore((state) => state.isAdmin);

  const [rows, setRows] = useState<EditableScanRow[]>(() => buildEditableRowsFromPreview(preview));
  const [selectedSupplierId, setSelectedSupplierId] = useState<number | undefined>(
    preview.supplierMatch.matchedSupplier?.id
  );
  const [submitError, setSubmitError] = useState<string | null>(null);

  const [supplierSearchInput, setSupplierSearchInput] = useState('');
  const [supplierKeyword, setSupplierKeyword] = useState('');
  const [productSearchInput, setProductSearchInput] = useState('');
  const [productKeyword, setProductKeyword] = useState('');

  const [selectedSuppliersMap, setSelectedSuppliersMap] = useState<
    Record<number, SupplierOptionEntry>
  >(() => {
    const seed: Record<number, SupplierOptionEntry> = {};
    if (preview.supplierMatch.matchedSupplier) {
      const m = preview.supplierMatch.matchedSupplier;
      seed[m.id] = { id: m.id, code: m.code, name: m.name };
    }
    for (const c of preview.supplierMatch.candidates ?? []) {
      if (!seed[c.id]) {
        seed[c.id] = { id: c.id, code: c.code, name: c.name };
      }
    }
    return seed;
  });

  const [selectedProductsMap, setSelectedProductsMap] = useState<
    Record<number, ProductOptionEntry>
  >(() => {
    const seed: Record<number, ProductOptionEntry> = {};
    for (const item of preview.items) {
      if (item.matchedProduct) {
        const p = item.matchedProduct;
        seed[p.id] = {
          id: p.id,
          sku: p.sku,
          name: p.name,
          unit: p.unit,
          currentStock: p.currentStock,
          importPrice: p.currentImportPrice,
        };
      }
      for (const c of item.candidates ?? []) {
        if (!seed[c.id]) {
          seed[c.id] = { id: c.id, sku: c.sku, name: c.name, unit: c.unit };
        }
      }
    }
    return seed;
  });

  const [supplierModalOpen, setSupplierModalOpen] = useState(false);
  const [quickProductModalOpen, setQuickProductModalOpen] = useState(false);
  const [quickProductTargetRowKey, setQuickProductTargetRowKey] = useState<string | null>(null);
  const [quickProductInitialValues, setQuickProductInitialValues] = useState<
    QuickCreateProductInitialValues | undefined
  >(undefined);

  const saveAsDraft = Form.useWatch('saveAsDraft', form) ?? false;

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setSupplierKeyword(supplierSearchInput.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [supplierSearchInput]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setProductKeyword(productSearchInput.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [productSearchInput]);

  const suppliersQuery = useQuery({
    queryKey: ['suppliers', 'picker', supplierKeyword],
    queryFn: () =>
      supplierApi.listSuppliers({
        keyword: supplierKeyword || undefined,
        includeInactive: false,
        size: 100,
        sort: 'name,asc',
      }),
    staleTime: 30_000,
  });

  const productsQuery = useQuery({
    queryKey: ['products', 'picker', productKeyword],
    queryFn: () =>
      productApi.listProducts({
        keyword: productKeyword || undefined,
        includeInactive: false,
        size: 100,
        sort: 'name,asc',
      }),
    staleTime: 30_000,
  });

  const supplierById = useMemo(() => {
    const map = new Map<number, SupplierOptionEntry>();
    for (const entry of Object.values(selectedSuppliersMap)) {
      map.set(entry.id, entry);
    }
    for (const sup of suppliersQuery.data?.items ?? []) {
      map.set(sup.id, {
        id: sup.id,
        code: sup.code,
        name: sup.name,
        phone: sup.phone,
        taxCode: sup.taxCode,
      });
    }
    return map;
  }, [selectedSuppliersMap, suppliersQuery.data?.items]);

  const supplierOptions = useMemo(() => {
    const sourceItems: SupplierOptionEntry[] = supplierKeyword
      ? (suppliersQuery.data?.items ?? []).map((sup) => ({
          id: sup.id,
          code: sup.code,
          name: sup.name,
          phone: sup.phone,
          taxCode: sup.taxCode,
        }))
      : Array.from(supplierById.values());
    return sourceItems.map((sup) => ({
      value: sup.id,
      label: `${sup.code} — ${sup.name}`,
    }));
  }, [supplierKeyword, suppliersQuery.data?.items, supplierById]);

  const productById = useMemo(() => {
    const map = new Map<number, ProductOptionEntry>();
    for (const entry of Object.values(selectedProductsMap)) {
      map.set(entry.id, entry);
    }
    for (const prod of productsQuery.data?.items ?? []) {
      map.set(prod.id, {
        id: prod.id,
        sku: prod.sku,
        name: prod.name,
        unit: prod.unit,
        currentStock: prod.currentStock,
        importPrice: prod.importPrice,
        barcode: prod.barcode,
      });
    }
    return map;
  }, [selectedProductsMap, productsQuery.data?.items]);

  const productOptions = useMemo(() => {
    const sourceItems: ProductOptionEntry[] = productKeyword
      ? (productsQuery.data?.items ?? []).map((prod) => ({
          id: prod.id,
          sku: prod.sku,
          name: prod.name,
          unit: prod.unit,
          currentStock: prod.currentStock,
          importPrice: prod.importPrice,
          barcode: prod.barcode,
        }))
      : Array.from(productById.values());
    return sourceItems.map((prod) => ({
      value: prod.id,
      label: `${prod.sku} — ${prod.name}`,
    }));
  }, [productKeyword, productsQuery.data?.items, productById]);

  const confirmMutation = useMutation({
    mutationFn: (payload: AiReceiptConfirmPayload) =>
      aiScanApi.confirmScan(preview.scanLogId, payload),
    onSuccess: (created) => {
      setSubmitError(null);
      invalidateAiScanRelatedQueries(queryClient, { confirmed: true });
      message.success(
        created.status === 'CONFIRMED'
          ? `Đã xác nhận phiếu nhập ${created.receiptCode} và cập nhật tồn kho`
          : `Đã lưu nháp phiếu nhập ${created.receiptCode}`
      );
      onConfirmed(created);
    },
    onError: (error) => {
      setSubmitError(
        extractErrorMessage(error, 'Không thể xác nhận bản nháp AI Scan. Vui lòng kiểm tra lại.')
      );
    },
  });

  const rejectMutation = useMutation({
    mutationFn: (reason?: string) => aiScanApi.rejectScan(preview.scanLogId, reason),
    onSuccess: () => {
      setSubmitError(null);
      invalidateAiScanRelatedQueries(queryClient, { confirmed: false });
      message.success(`Đã hủy bản nháp quét #${preview.scanLogId}`);
      onRejected();
    },
    onError: (error) => {
      setSubmitError(extractErrorMessage(error, 'Không thể hủy bản nháp quét AI.'));
    },
  });

  const computedGrandTotal = useMemo(() => computeScanGrandTotal(rows), [rows]);
  const extractedGrandTotal = preview.extractedMeta.extractedGrandTotal;
  const hasGrandTotalWarning = isGrandTotalMismatch(computedGrandTotal, extractedGrandTotal);

  const isConfirmReady = canConfirmAiScan(selectedSupplierId, rows);
  const invalidRowCount = countInvalidAiScanRows(rows);
  const warningRowCount = rows.filter((r) => rowHasWarning(r)).length;
  const supplierMatchMeta = getMatchStatusMeta(preview.supplierMatch.matchStatus);

  const handleSelectSupplier = (supplierId: number) => {
    const matched = supplierById.get(supplierId);
    if (matched) {
      setSelectedSuppliersMap((prev) => ({ ...prev, [matched.id]: matched }));
    }
    setSelectedSupplierId(supplierId);
    form.setFieldValue('supplierId', supplierId);
    setSupplierSearchInput('');
    setSupplierKeyword('');
  };

  const handleSelectProduct = (rowKey: string, productId: number) => {
    const picked = productById.get(productId);
    if (picked) {
      setSelectedProductsMap((prev) => ({ ...prev, [picked.id]: picked }));
    }
    setProductSearchInput('');
    setProductKeyword('');
    setRows((prev) =>
      prev.map((row) => {
        if (row.rowKey !== rowKey) {
          return row;
        }
        const nextPrice =
          row.unitPrice === null && picked?.importPrice !== undefined
            ? picked.importPrice
            : row.unitPrice;
        return {
          ...row,
          productId,
          unitPrice: nextPrice,
          matchStatus: 'EXACT_MATCH',
          warnings: row.warnings.filter((w) => w !== 'PRODUCT_UNMATCHED'),
        };
      })
    );
  };

  const handleOpenQuickCreateForRow = (row: EditableScanRow) => {
    setQuickProductTargetRowKey(row.rowKey);
    setQuickProductInitialValues({
      name: row.rawName ?? undefined,
      unit: row.rawUnit ?? 'cái',
      importPrice: row.unitPrice ?? 0,
      sku: row.rawSku ?? undefined,
    });
    setQuickProductModalOpen(true);
  };

  const handleQuickProductCreated = (created: ProductResponse) => {
    setSelectedProductsMap((prev) => ({
      ...prev,
      [created.id]: {
        id: created.id,
        sku: created.sku,
        name: created.name,
        unit: created.unit,
        currentStock: created.currentStock,
        importPrice: created.importPrice,
        barcode: created.barcode,
      },
    }));
    setQuickProductModalOpen(false);
    if (quickProductTargetRowKey) {
      setRows((prev) =>
        prev.map((row) =>
          row.rowKey === quickProductTargetRowKey
            ? {
                ...row,
                productId: created.id,
                matchStatus: 'EXACT_MATCH',
                warnings: row.warnings.filter((w) => w !== 'PRODUCT_UNMATCHED'),
              }
            : row
        )
      );
    }
    setQuickProductTargetRowKey(null);
  };

  const handleConfirmSubmit = (values: DraftHeaderFormValues) => {
    if (!isConfirmReady || !selectedSupplierId) {
      return;
    }
    setSubmitError(null);
    const trimmedInvoice = values.invoiceNumber?.trim();
    const trimmedNote = values.note?.trim();
    confirmMutation.mutate({
      supplierId: selectedSupplierId,
      invoiceNumber: trimmedInvoice || null,
      receiptDate: values.receiptDate ? values.receiptDate.format('YYYY-MM-DD') : null,
      saveAsDraft: values.saveAsDraft,
      updateProductImportPrice: !isAdmin || values.saveAsDraft ? false : values.updateProductImportPrice,
      note: trimmedNote || null,
      items: rows.map((row) => ({
        productId: row.productId!,
        quantity: row.quantity!,
        unitPrice: row.unitPrice ?? 0,
        rawExtractedName: row.rawName?.trim() ? row.rawName.trim().slice(0, 255) : null,
        note: row.note.trim() || null,
      })),
    });
  };

  const columns: NonNullable<TableProps<EditableScanRow>['columns']> = [
    {
      title: '#',
      key: 'index',
      width: 44,
      align: 'center',
      render: (_val, _row, index) => <span className="text-slate-500">{index + 1}</span>,
    },
    {
      title: 'Dữ liệu AI trích xuất & Đối khớp sản phẩm',
      key: 'product',
      minWidth: 320,
      render: (_val, row) => {
        const matchMeta = getMatchStatusMeta(row.matchStatus);
        const selectedProd = row.productId ? productById.get(row.productId) : undefined;
        const candidateChips = row.candidates.filter((c) => c.id !== row.productId).slice(0, 2);

        return (
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="text-xs font-semibold text-slate-900">
                {row.rawName || '(Dòng thêm thủ công)'}
              </span>
              {row.rawSku ? (
                <Tag className="!m-0 font-mono-code text-[11px]">{row.rawSku}</Tag>
              ) : null}
              {row.rawUnit ? (
                <Tag className="!m-0 text-[11px]">ĐVT AI: {row.rawUnit}</Tag>
              ) : null}
              {row.confidence !== null ? (
                <Tag color={getConfidenceBadgeColor(row.confidence)} className="!m-0 text-[11px]">
                  {formatConfidencePercent(row.confidence)}
                </Tag>
              ) : null}
              <Tag color={matchMeta.color} className="!m-0 text-[11px]">
                {matchMeta.label}
              </Tag>
            </div>

            {row.warnings.length > 0 ? (
              <div className="flex flex-wrap gap-1">
                {row.warnings.map((warning) => {
                  const meta = getWarningTagMeta(warning);
                  return (
                    <Tooltip key={warning} title={meta.description}>
                      <Tag
                        color={meta.color}
                        icon={<WarningOutlined />}
                        className="!m-0 text-[11px]"
                      >
                        {meta.label}
                      </Tag>
                    </Tooltip>
                  );
                })}
              </div>
            ) : null}

            <div className="flex items-start gap-1.5">
              <Select<number>
                showSearch
                value={row.productId ?? undefined}
                placeholder="Chọn / tìm SKU, barcode hoặc tên SP..."
                className="min-w-0 flex-1"
                status={!row.productId ? 'error' : undefined}
                loading={productsQuery.isFetching}
                filterOption={false}
                onSearch={setProductSearchInput}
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
                onChange={(val) => handleSelectProduct(row.rowKey, val)}
                options={productOptions}
                optionRender={(option) => {
                  const prod = productById.get(Number(option.value));
                  if (!prod) {
                    return option.label;
                  }
                  return (
                    <div className="flex items-center justify-between gap-2 py-0.5">
                      <div className="min-w-0">
                        <span className="font-mono-code mr-1.5 text-xs font-semibold text-brand-navy">
                          {prod.sku}
                        </span>
                        <span className="text-slate-900">{prod.name}</span>
                      </div>
                      {prod.currentStock !== undefined ? (
                        <span className="tabular-nums shrink-0 text-[11px] text-slate-500">
                          Tồn: {formatNumber(prod.currentStock)} {prod.unit}
                        </span>
                      ) : (
                        <span className="shrink-0 text-[11px] text-slate-400">{prod.unit}</span>
                      )}
                    </div>
                  );
                }}
                popupRender={(menu) => (
                  <>
                    {menu}
                    <Divider className="!my-1.5" />
                    <div className="px-2 pb-1">
                      <Button
                        type="link"
                        size="small"
                        icon={<PlusOutlined />}
                        onMouseDown={(e) => e.preventDefault()}
                        onClick={() => handleOpenQuickCreateForRow(row)}
                        className="!px-0"
                      >
                        Tạo nhanh SP từ dòng này
                      </Button>
                    </div>
                  </>
                )}
              />
              <Tooltip title="Tạo nhanh sản phẩm mới từ dữ liệu AI dòng này">
                <Button
                  size="middle"
                  icon={<PlusOutlined />}
                  onClick={() => handleOpenQuickCreateForRow(row)}
                >
                  Tạo nhanh SP
                </Button>
              </Tooltip>
            </div>

            {candidateChips.length > 0 ? (
              <div className="flex flex-wrap items-center gap-1 text-[11px] text-slate-500">
                <span>Gợi ý:</span>
                {candidateChips.map((cand) => (
                  <button
                    key={cand.id}
                    type="button"
                    onClick={() => handleSelectProduct(row.rowKey, cand.id)}
                    className="cursor-pointer rounded border border-slate-200 bg-white px-1.5 py-0.5 text-[11px] text-brand-navy transition-colors hover:border-brand-accent hover:bg-teal-50"
                  >
                    {cand.sku} ({Math.round(cand.score * 100)}%)
                  </button>
                ))}
              </div>
            ) : null}

            {selectedProd && selectedProd.currentStock !== undefined ? (
              <div className="text-[11px] text-slate-500">
                ĐVT kho: <strong className="text-slate-700">{selectedProd.unit}</strong> • Tồn hiện
                tại: <span className="tabular-nums">{formatNumber(selectedProd.currentStock)}</span>
                {selectedProd.importPrice !== undefined ? (
                  <>
                    {' '}
                    • Giá nhập danh mục:{' '}
                    <span className="tabular-nums">{formatVnd(selectedProd.importPrice)}</span>
                  </>
                ) : null}
              </div>
            ) : null}
          </div>
        );
      },
    },
    {
      title: 'SL',
      key: 'quantity',
      width: 96,
      align: 'right',
      render: (_val, row) => (
        <InputNumber<number>
          min={1}
          precision={0}
          value={row.quantity}
          status={row.quantity === null || row.quantity <= 0 ? 'error' : undefined}
          onChange={(val) => {
            setRows((prev) =>
              prev.map((item) => {
                if (item.rowKey !== row.rowKey) {
                  return item;
                }
                const nextLineTotal = computeScanLineTotal(val, item.unitPrice);
                const nextWarnings = item.warnings.filter((w) => w !== 'LINE_TOTAL_MISMATCH');
                if (isGrandTotalMismatch(nextLineTotal, item.extractedLineTotal)) {
                  nextWarnings.push('LINE_TOTAL_MISMATCH');
                }
                return { ...item, quantity: val, warnings: nextWarnings };
              })
            );
          }}
          className="w-full tabular-nums"
        />
      ),
    },
    {
      title: 'Đơn giá',
      key: 'unitPrice',
      width: 148,
      align: 'right',
      render: (_val, row) => (
        <InputNumber<number>
          min={0}
          max={9999999999999.99}
          addonAfter="₫"
          value={row.unitPrice}
          status={row.unitPrice === null || row.unitPrice < 0 ? 'error' : undefined}
          onChange={(val) => {
            setRows((prev) =>
              prev.map((item) => {
                if (item.rowKey !== row.rowKey) {
                  return item;
                }
                const nextLineTotal = computeScanLineTotal(item.quantity, val);
                const nextWarnings = item.warnings.filter((w) => w !== 'LINE_TOTAL_MISMATCH');
                if (isGrandTotalMismatch(nextLineTotal, item.extractedLineTotal)) {
                  nextWarnings.push('LINE_TOTAL_MISMATCH');
                }
                return { ...item, unitPrice: val, warnings: nextWarnings };
              })
            );
          }}
          className="w-full tabular-nums"
        />
      ),
    },
    {
      title: 'Thành tiền',
      key: 'computedLineTotal',
      width: 136,
      align: 'right',
      render: (_val, row) => {
        const computed = computeScanLineTotal(row.quantity, row.unitPrice);
        const lineMismatch = isGrandTotalMismatch(computed, row.extractedLineTotal);
        return (
          <div className="space-y-0.5 text-right">
            <div className="tabular-nums font-semibold text-slate-900">{formatVnd(computed)}</div>
            {row.extractedLineTotal !== null ? (
              <div
                className={`tabular-nums text-[11px] ${
                  lineMismatch ? 'font-medium text-red-600' : 'text-slate-400'
                }`}
              >
                AI: {formatVnd(row.extractedLineTotal)}
              </div>
            ) : null}
          </div>
        );
      },
    },
    {
      title: '',
      key: 'delete',
      width: 46,
      align: 'center',
      render: (_val, row) => (
        <Button
          type="text"
          danger
          size="small"
          icon={<DeleteOutlined />}
          disabled={rows.length <= 1}
          onClick={() =>
            setRows((prev) => (prev.length <= 1 ? prev : prev.filter((r) => r.rowKey !== row.rowKey)))
          }
          aria-label="Xóa dòng hàng"
        />
      ),
    },
  ];

  const statusMeta = getScanStatusMeta(preview.status);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 bg-white px-4 py-2.5">
        <div className="flex flex-wrap items-center gap-2">
          <Tag color="geekblue" className="!m-0 font-mono-code">
            LOG #{preview.scanLogId}
          </Tag>
          <Tag color={statusMeta.color} className="!m-0 font-medium">
            {statusMeta.label}
          </Tag>
          {warningRowCount > 0 ? (
            <Tag color="warning" icon={<WarningOutlined />} className="!m-0">
              {warningRowCount} dòng cần kiểm duyệt kỹ
            </Tag>
          ) : (
            <Tag color="success" icon={<CheckCircleOutlined />} className="!m-0">
              Tất cả dòng đã khớp
            </Tag>
          )}
        </div>
        <Button size="small" icon={<ScanOutlined />} onClick={onScanAnother}>
          Quét hóa đơn khác
        </Button>
      </div>

      {submitError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          closable
          onClose={() => setSubmitError(null)}
          message="Xử lý bản nháp thất bại"
          description={submitError}
        />
      ) : null}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12 lg:items-start">
        {/* Left pane: Sticky Image Viewer + AI Metadata */}
        <div className="lg:col-span-5 lg:sticky lg:top-[76px]">
          <Card
            title="Ảnh hóa đơn gốc & Kết quả AI"
            size="small"
            className="border-slate-200 shadow-xs"
          >
            <div className="space-y-3">
              <InvoiceImageViewer
                imageUrl={preview.imageUrl}
                alt={`Hóa đơn quét #${preview.scanLogId}`}
              />

              <div className="flex flex-wrap gap-1.5">
                {preview.providerName ? (
                  <Tag color="blue" className="!m-0 font-mono-code text-[11px]">
                    {preview.providerName}
                  </Tag>
                ) : null}
                {preview.modelName ? (
                  <Tag className="!m-0 font-mono-code text-[11px]">{preview.modelName}</Tag>
                ) : null}
                {preview.latencyMs !== null ? (
                  <Tag className="!m-0 tabular-nums text-[11px]">
                    Độ trễ: {formatLatency(preview.latencyMs)}
                  </Tag>
                ) : null}
                <Tag
                  color={getConfidenceBadgeColor(preview.overallConfidence)}
                  className="!m-0 tabular-nums text-[11px]"
                >
                  Độ tin cậy: {formatConfidencePercent(preview.overallConfidence)}
                </Tag>
              </div>

              <div className="grid grid-cols-2 gap-2 rounded-lg border border-slate-200 bg-slate-50 p-2.5 text-xs">
                <div>
                  <div className="text-slate-500">Tổng tiền AI đọc</div>
                  <div className="tabular-nums font-semibold text-slate-900">
                    {extractedGrandTotal !== null ? formatVnd(extractedGrandTotal) : '—'}
                  </div>
                </div>
                <div className="text-right">
                  <div className="text-slate-500">Tổng tiền tính lại</div>
                  <div
                    className={`tabular-nums font-semibold ${
                      hasGrandTotalWarning ? 'text-red-600' : 'text-brand-navy'
                    }`}
                  >
                    {formatVnd(computedGrandTotal)}
                  </div>
                </div>
              </div>

              {hasGrandTotalWarning ? (
                <Alert
                  type="warning"
                  showIcon
                  message="Chênh lệch tổng tiền hóa đơn (> 1%)"
                  description={`Tổng tiền các dòng hiện tính lại (${formatVnd(computedGrandTotal)}) chênh lệch so với tổng tiền AI đọc trên hóa đơn (${extractedGrandTotal !== null ? formatVnd(extractedGrandTotal) : '—'}). Vui lòng kiểm tra lại số lượng, đơn giá hoặc chiết khấu.`}
                />
              ) : null}
            </div>
          </Card>
        </div>

        {/* Right pane: Editable HITL Draft Form */}
        <div className="space-y-4 lg:col-span-7">
          <Form<DraftHeaderFormValues>
            form={form}
            layout="vertical"
            initialValues={{
              supplierId: preview.supplierMatch.matchedSupplier?.id,
              invoiceNumber: preview.extractedMeta.invoiceNumber ?? '',
              receiptDate: parseInitialReceiptDate(preview.extractedMeta.invoiceDate),
              saveAsDraft: false,
              updateProductImportPrice: false,
              note: `Nhập kho từ hóa đơn AI Scan #${preview.scanLogId}`,
            }}
            onFinish={handleConfirmSubmit}
          >
            <Card
              title="1. Thông tin nhà cung cấp & chứng từ"
              size="small"
              className="mb-4 border-slate-200 shadow-xs"
            >
              <div className="mb-3 rounded-lg border border-slate-200 bg-slate-50 p-2.5 text-xs">
                <div className="mb-1 flex flex-wrap items-center justify-between gap-2">
                  <span className="font-semibold text-slate-700">Thông tin NCC AI trích xuất</span>
                  <div className="flex items-center gap-1.5">
                    <Tag color={supplierMatchMeta.color} className="!m-0 text-[11px]">
                      {supplierMatchMeta.label}
                    </Tag>
                    {preview.supplierMatch.matchScore !== null &&
                    preview.supplierMatch.matchScore > 0 ? (
                      <Tag className="!m-0 tabular-nums text-[11px]">
                        {Math.round(preview.supplierMatch.matchScore * 100)}%
                      </Tag>
                    ) : null}
                  </div>
                </div>
                <div className="space-y-0.5 text-slate-600">
                  <div>
                    <strong>Tên:</strong> {preview.supplierMatch.rawName || '—'}
                  </div>
                  <div className="flex flex-wrap gap-x-4 gap-y-0.5">
                    <span>
                      <strong>MST:</strong> {preview.supplierMatch.rawTaxCode || '—'}
                    </span>
                    <span>
                      <strong>SĐT:</strong> {preview.supplierMatch.rawPhone || '—'}
                    </span>
                  </div>
                  {preview.supplierMatch.rawAddress ? (
                    <div>
                      <strong>Địa chỉ:</strong> {preview.supplierMatch.rawAddress}
                    </div>
                  ) : null}
                </div>

                {preview.supplierMatch.candidates.length > 0 ? (
                  <div className="mt-2 flex flex-wrap items-center gap-1.5 border-t border-slate-200 pt-2">
                    <span className="text-[11px] text-slate-500">Gợi ý NCC:</span>
                    {preview.supplierMatch.candidates.map((cand) => {
                      const active = selectedSupplierId === cand.id;
                      return (
                        <button
                          key={cand.id}
                          type="button"
                          onClick={() => handleSelectSupplier(cand.id)}
                          className={`cursor-pointer rounded border px-2 py-0.5 text-[11px] transition-colors ${
                            active
                              ? 'border-brand-navy bg-brand-navy text-white'
                              : 'border-slate-300 bg-white text-slate-700 hover:border-brand-accent'
                          }`}
                        >
                          {cand.code} — {cand.name} ({Math.round(cand.score * 100)}%)
                        </button>
                      );
                    })}
                  </div>
                ) : null}
              </div>

              <Row gutter={12}>
                <Col xs={24} md={14}>
                  <Form.Item
                    name="supplierId"
                    label={
                      <div className="flex w-full items-center justify-between gap-2">
                        <span>Nhà cung cấp trong hệ thống</span>
                        <Button
                          type="link"
                          size="small"
                          icon={<PlusOutlined />}
                          onClick={(e) => {
                            e.preventDefault();
                            e.stopPropagation();
                            setSupplierModalOpen(true);
                          }}
                          className="!h-auto !p-0 text-xs"
                        >
                          Tạo NCC mới
                        </Button>
                      </div>
                    }
                    rules={[{ required: true, message: 'Vui lòng chọn nhà cung cấp' }]}
                  >
                    <Select<number>
                      showSearch
                      placeholder="Tìm theo mã, tên, SĐT hoặc MST NCC..."
                      status={!selectedSupplierId ? 'error' : undefined}
                      loading={suppliersQuery.isFetching}
                      filterOption={false}
                      onSearch={setSupplierSearchInput}
                      onOpenChange={(open) => {
                        if (!open) {
                          setSupplierSearchInput('');
                          setSupplierKeyword('');
                        }
                      }}
                      labelRender={(item) => {
                        const sup = supplierById.get(Number(item.value));
                        return sup ? `${sup.code} — ${sup.name}` : item.label;
                      }}
                      onChange={handleSelectSupplier}
                      options={supplierOptions}
                      optionRender={(option) => {
                        const sup = supplierById.get(Number(option.value));
                        if (!sup) {
                          return option.label;
                        }
                        return (
                          <div className="py-0.5">
                            <div>
                              <span className="font-mono-code mr-1.5 text-xs font-semibold text-brand-navy">
                                {sup.code}
                              </span>
                              <span className="text-slate-900">{sup.name}</span>
                            </div>
                            {sup.phone || sup.taxCode ? (
                              <div className="text-[11px] text-slate-500">
                                {sup.phone ? `SĐT: ${sup.phone}` : ''}
                                {sup.phone && sup.taxCode ? ' • ' : ''}
                                {sup.taxCode ? `MST: ${sup.taxCode}` : ''}
                              </div>
                            ) : null}
                          </div>
                        );
                      }}
                    />
                  </Form.Item>
                </Col>
                <Col xs={24} sm={12} md={5}>
                  <Form.Item
                    name="invoiceNumber"
                    label="Số hóa đơn"
                    rules={[{ max: 100, message: 'Tối đa 100 ký tự' }]}
                  >
                    <Input className="font-mono-code" placeholder="HD-..." />
                  </Form.Item>
                </Col>
                <Col xs={24} sm={12} md={5}>
                  <Form.Item name="receiptDate" label="Ngày nhập kho">
                    <DatePicker format="DD/MM/YYYY" className="w-full" />
                  </Form.Item>
                </Col>
              </Row>

              <Row gutter={12} align="middle">
                <Col xs={24} md={13}>
                  <Form.Item name="note" label="Ghi chú phiếu nhập" className="!mb-0">
                    <Input maxLength={500} placeholder="Ghi chú đối chiếu hóa đơn..." />
                  </Form.Item>
                </Col>
                <Col xs={24} md={11}>
                  <div className="mt-3 space-y-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 md:mt-5">
                    <div className="flex items-center justify-between gap-2 text-xs">
                      <span className="font-medium text-slate-800">Lưu dưới dạng Nháp (DRAFT)</span>
                      <Form.Item name="saveAsDraft" valuePropName="checked" noStyle>
                        <Switch
                          size="small"
                          onChange={(checked) => {
                            if (checked) {
                              form.setFieldValue('updateProductImportPrice', false);
                            }
                          }}
                        />
                      </Form.Item>
                    </div>
                    <Tooltip title={!isAdmin ? 'Chỉ ADMIN mới được cập nhật giá nhập' : undefined}>
                      <div className="flex items-center justify-between gap-2 text-xs">
                        <span className={!isAdmin || saveAsDraft ? 'text-slate-400' : 'text-slate-700'}>
                          Cập nhật giá nhập mới vào SP
                        </span>
                        <Form.Item name="updateProductImportPrice" valuePropName="checked" noStyle>
                          <Switch size="small" disabled={!isAdmin || saveAsDraft} />
                        </Form.Item>
                      </div>
                    </Tooltip>
                  </div>
                </Col>
              </Row>
            </Card>

            <Card
              title={`2. Kiểm duyệt dòng hàng (${rows.length} dòng)`}
              size="small"
              extra={
                <Button
                  size="small"
                  type="dashed"
                  icon={<PlusOutlined />}
                  onClick={() => setRows((prev) => [...prev, createManualRow(prev.length)])}
                >
                  Thêm dòng hàng
                </Button>
              }
              className="border-slate-200 shadow-xs"
            >
              <Table<EditableScanRow>
                rowKey="rowKey"
                columns={columns}
                dataSource={rows}
                pagination={false}
                size="small"
                scroll={{ x: 760 }}
                rowClassName={(row) => {
                  if (rowHasCriticalWarning(row)) {
                    return 'bg-red-50/60';
                  }
                  if (rowHasWarning(row)) {
                    return 'bg-amber-50/60';
                  }
                  return '';
                }}
              />

              <div className="mt-4 flex flex-col gap-3 border-t border-slate-200 pt-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="text-xs text-slate-600">
                    {!isConfirmReady ? (
                      <span className="inline-flex items-center gap-1.5 font-medium text-amber-700">
                        <WarningOutlined />
                        {!selectedSupplierId
                          ? 'Vui lòng chọn nhà cung cấp trước khi xác nhận.'
                          : rows.length === 0
                            ? 'Vui lòng thêm ít nhất 1 dòng hàng trước khi xác nhận.'
                            : `Còn ${invalidRowCount} dòng chưa khớp sản phẩm hoặc có số lượng/đơn giá không hợp lệ.`}
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1.5 font-medium text-emerald-700">
                        <CheckCircleOutlined />
                        Bản nháp hợp lệ — sẵn sàng {saveAsDraft ? 'lưu nháp' : 'xác nhận nhập kho'}.
                      </span>
                    )}
                  </div>

                  <div className="text-right">
                    <div className="text-xs text-slate-500">Tổng thành tiền tính lại</div>
                    <div className="tabular-nums text-lg font-bold text-brand-navy">
                      {formatVnd(computedGrandTotal)}
                    </div>
                  </div>
                </div>

                <div className="flex flex-wrap items-center justify-end gap-2">
                  <Popconfirm
                    title="Hủy bỏ bản nháp quét AI này?"
                    description="Bản nháp sẽ chuyển sang trạng thái Đã hủy (REJECTED) và không cộng tồn kho."
                    okText="Xác nhận hủy"
                    cancelText="Quay lại"
                    okButtonProps={{ danger: true }}
                    onConfirm={() => rejectMutation.mutate('Người dùng hủy bản nháp sau khi kiểm duyệt')}
                  >
                    <Button
                      danger
                      icon={<CloseCircleOutlined />}
                      loading={rejectMutation.isPending}
                      disabled={confirmMutation.isPending}
                    >
                      Hủy bản nháp
                    </Button>
                  </Popconfirm>

                  <Button
                    type="primary"
                    size="large"
                    htmlType="submit"
                    icon={<CheckCircleOutlined />}
                    disabled={!isConfirmReady || rejectMutation.isPending}
                    loading={confirmMutation.isPending}
                  >
                    {saveAsDraft ? 'Lưu phiếu nhập nháp' : 'Xác nhận nhập kho'}
                  </Button>
                </div>
              </div>
            </Card>
          </Form>
        </div>
      </div>

      <QuickCreateProductModal
        open={quickProductModalOpen}
        initialValues={quickProductInitialValues}
        onCancel={() => {
          setQuickProductModalOpen(false);
          setQuickProductTargetRowKey(null);
        }}
        onCreated={handleQuickProductCreated}
      />

      <SupplierFormModal
        open={supplierModalOpen}
        supplier={null}
        onCancel={() => setSupplierModalOpen(false)}
        onSaved={(createdSupplier) => {
          setSelectedSuppliersMap((prev) => ({
            ...prev,
            [createdSupplier.id]: {
              id: createdSupplier.id,
              code: createdSupplier.code,
              name: createdSupplier.name,
              phone: createdSupplier.phone,
              taxCode: createdSupplier.taxCode,
            },
          }));
          setSelectedSupplierId(createdSupplier.id);
          form.setFieldValue('supplierId', createdSupplier.id);
        }}
      />
    </div>
  );
}

export function ReceiptScanPage() {
  const navigate = useNavigate();
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const isAdmin = useAuthStore((state) => state.isAdmin);

  const [activeTab, setActiveTab] = useState<'scan' | 'logs'>('scan');
  const [activePreview, setActivePreview] = useState<ReceiptScanPreviewResponse | null>(null);
  const [previewNonce, setPreviewNonce] = useState(0);
  const [confirmedReceipt, setConfirmedReceipt] = useState<ReceiptResponse | null>(null);
  const [scanError, setScanError] = useState<unknown>(null);

  const [logStatusFilter, setLogStatusFilter] = useState<AiScanStatus | 'ALL'>('ALL');
  const [logPage, setLogPage] = useState(0);
  const [logSize, setLogSize] = useState(10);
  const [logSort, setLogSort] = useState('createdAt,desc');
  const [resumingLogId, setResumingLogId] = useState<number | null>(null);

  const scanMutation = useMutation({
    mutationFn: ({ file, note }: { file: File; note: string }) => aiScanApi.scanInvoice(file, note),
    onSuccess: (preview) => {
      setScanError(null);
      setConfirmedReceipt(null);
      setActivePreview(preview);
      setPreviewNonce((n) => n + 1);
      invalidateAiScanRelatedQueries(queryClient, { confirmed: false });
      message.success(
        `Trích xuất hóa đơn thành công (#${preview.scanLogId}). Vui lòng kiểm tra trước khi xác nhận.`
      );
    },
    onError: (error) => {
      setScanError(error);
      invalidateAiScanRelatedQueries(queryClient, { confirmed: false });
    },
  });

  const logsQuery = useQuery({
    queryKey: ['ai-scan-logs', logStatusFilter, logPage, logSize, logSort],
    queryFn: () =>
      aiScanApi.listScanLogs({
        status: logStatusFilter === 'ALL' ? undefined : logStatusFilter,
        page: logPage,
        size: logSize,
        sort: logSort,
      }),
    enabled: activeTab === 'logs',
  });

  const handleResumeDraft = async (scanLogId: number) => {
    setResumingLogId(scanLogId);
    try {
      const preview = await aiScanApi.getScanPreview(scanLogId);
      setConfirmedReceipt(null);
      setScanError(null);
      setActivePreview(preview);
      setPreviewNonce((n) => n + 1);
      setActiveTab('scan');
      message.info(`Đã mở lại bản nháp quét hóa đơn #${scanLogId}`);
    } catch (error) {
      message.error(extractErrorMessage(error, 'Không thể mở lại bản nháp quét AI.'));
    } finally {
      setResumingLogId(null);
    }
  };

  const logColumns: NonNullable<TableProps<AiScanLogSummaryResponse>['columns']> = [
    {
      title: 'ID',
      dataIndex: 'scanLogId',
      key: 'id',
      width: 72,
      sorter: true,
      render: (id: number) => <span className="font-mono-code text-xs text-slate-600">#{id}</span>,
    },
    {
      title: 'Tệp hóa đơn',
      dataIndex: 'originalFileName',
      key: 'originalFileName',
      minWidth: 200,
      render: (name: string, record) => (
        <div className="min-w-0">
          <div className="truncate font-medium text-slate-900">{name}</div>
          {record.errorMessage ? (
            <div className="truncate text-xs text-red-600" title={record.errorMessage}>
              {record.errorMessage}
            </div>
          ) : null}
        </div>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      width: 140,
      sorter: true,
      render: (status: AiScanStatus) => {
        const meta = getScanStatusMeta(status);
        return (
          <Tag color={meta.color} className="!m-0">
            {meta.label}
          </Tag>
        );
      },
    },
    {
      title: 'AI Provider / Model',
      key: 'provider',
      width: 190,
      render: (_val, record) => (
        <div className="space-y-0.5 text-xs">
          <div className="font-mono-code font-medium text-slate-800">
            {record.providerName || '—'}
          </div>
          <div className="font-mono-code text-[11px] text-slate-500">
            {record.modelName || '—'}
          </div>
        </div>
      ),
    },
    {
      title: 'Tin cậy',
      dataIndex: 'overallConfidence',
      key: 'overallConfidence',
      width: 100,
      align: 'right',
      sorter: true,
      render: (confidence: number | null) => (
        <Tag color={getConfidenceBadgeColor(confidence)} className="!m-0 tabular-nums">
          {formatConfidencePercent(confidence)}
        </Tag>
      ),
    },
    {
      title: 'Độ trễ',
      dataIndex: 'latencyMs',
      key: 'latencyMs',
      width: 96,
      align: 'right',
      sorter: true,
      render: (latency: number | null) => (
        <span className="tabular-nums text-xs text-slate-600">{formatLatency(latency)}</span>
      ),
    },
    {
      title: 'Người quét',
      dataIndex: 'createdBy',
      key: 'createdBy',
      width: 150,
      render: (name: string | null) => <span className="text-sm text-slate-700">{name || '—'}</span>,
    },
    {
      title: 'Thời gian',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 145,
      sorter: true,
      render: (createdAt: string) => (
        <span className="tabular-nums text-xs text-slate-600">{formatDateTime(createdAt)}</span>
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 160,
      align: 'right',
      render: (_val, record) => {
        if (record.status === 'EXTRACTED') {
          return (
            <Button
              type="primary"
              size="small"
              icon={<FolderOpenOutlined />}
              loading={resumingLogId === record.scanLogId}
              onClick={() => void handleResumeDraft(record.scanLogId)}
            >
              Mở lại bản nháp
            </Button>
          );
        }
        if (record.status === 'CONFIRMED' && record.linkedReceiptId) {
          return (
            <Button size="small" type="link" onClick={() => navigate('/receipts')}>
              Phiếu #{record.linkedReceiptId}
            </Button>
          );
        }
        return <span className="text-xs text-slate-400">—</span>;
      },
    },
  ];

  const scanTabContent = confirmedReceipt ? (
    <Card className="border-slate-200 shadow-xs">
      <Result
        status="success"
        title={
          confirmedReceipt.status === 'CONFIRMED'
            ? `Đã xác nhận phiếu nhập ${confirmedReceipt.receiptCode}`
            : `Đã lưu nháp phiếu nhập ${confirmedReceipt.receiptCode}`
        }
        subTitle={
          <div className="space-y-1 text-slate-600">
            <div>
              Tổng giá trị chứng từ:{' '}
              <strong className="tabular-nums text-brand-navy">
                {formatVnd(confirmedReceipt.totalAmount)}
              </strong>{' '}
              • Nguồn: <Tag color="cyan">AI Vision</Tag>
            </div>
            <div className="text-xs">
              {confirmedReceipt.status === 'CONFIRMED'
                ? 'Tồn kho và sổ cái biến động (stock_movements) đã được cập nhật.'
                : 'Phiếu đang ở trạng thái Nháp — tồn kho chỉ tăng khi bạn xác nhận phiếu.'}
            </div>
          </div>
        }
        extra={[
          <Button key="list" type="primary" onClick={() => navigate('/receipts')}>
            Xem danh sách phiếu nhập
          </Button>,
          <Button
            key="scan-more"
            icon={<ScanOutlined />}
            onClick={() => {
              setConfirmedReceipt(null);
              setActivePreview(null);
              setScanError(null);
            }}
          >
            Quét hóa đơn mới
          </Button>,
        ]}
      />
    </Card>
  ) : activePreview ? (
    <ReceiptScanDraftWorkspace
      key={`${activePreview.scanLogId}-${previewNonce}`}
      preview={activePreview}
      onScanAnother={() => {
        setActivePreview(null);
        setScanError(null);
      }}
      onConfirmed={(receipt) => {
        setActivePreview(null);
        setConfirmedReceipt(receipt);
      }}
      onRejected={() => {
        setActivePreview(null);
        setActiveTab('logs');
      }}
    />
  ) : (
    <ScanUploadDropzone
      isScanning={scanMutation.isPending}
      scanError={scanError}
      onClearError={() => setScanError(null)}
      onSubmitScan={(file, note) => scanMutation.mutate({ file, note })}
    />
  );

  const logsTabContent = (
    <Card className="border-slate-200 shadow-xs">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Space wrap>
          <Select<AiScanStatus | 'ALL'>
            value={logStatusFilter}
            options={SCAN_STATUS_FILTER_OPTIONS}
            onChange={(val) => {
              setLogStatusFilter(val);
              setLogPage(0);
            }}
            className="w-48"
          />
          <Tag color={isAdmin ? 'blue' : 'cyan'} className="!m-0">
            {isAdmin ? 'Toàn bộ lịch sử (ADMIN)' : 'Lịch sử quét của bạn (STAFF)'}
          </Tag>
        </Space>
        <Button onClick={() => void logsQuery.refetch()} loading={logsQuery.isFetching}>
          Làm mới
        </Button>
      </div>

      {logsQuery.isError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message="Không thể tải lịch sử quét hóa đơn AI"
          description={extractErrorMessage(
            logsQuery.error,
            'Đã xảy ra lỗi khi kết nối máy chủ. Vui lòng thử lại.'
          )}
          action={
            <Button
              size="small"
              danger
              loading={logsQuery.isFetching}
              onClick={() => void logsQuery.refetch()}
            >
              Thử lại
            </Button>
          }
        />
      ) : null}

      <Table<AiScanLogSummaryResponse>
        rowKey="scanLogId"
        columns={logColumns}
        dataSource={logsQuery.data?.items ?? []}
        loading={logsQuery.isLoading || logsQuery.isFetching}
        scroll={{ x: 1080 }}
        pagination={{
          current: logPage + 1,
          pageSize: logSize,
          total: logsQuery.data?.totalElements ?? 0,
          showSizeChanger: true,
          showTotal: (total) => `Tổng ${formatNumber(total)} lượt quét`,
        }}
        onChange={(pagination, _filters, sorter) => {
          const next = resolveTableQueryParams(pagination, sorter, logSize, 'createdAt,desc');
          setLogPage(next.page);
          setLogSize(next.size);
          setLogSort(next.sort);
        }}
      />
    </Card>
  );

  return (
    <div>
      <PageHeader
        title="Quét hóa đơn AI (Split-View)"
        subtitle="Tải ảnh hóa đơn để Gemini Vision trích xuất dữ liệu, kiểm duyệt song song và xác nhận nhập kho."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-07
          </Tag>
        }
      />

      <Tabs
        activeKey={activeTab}
        onChange={(key) => setActiveTab(key as 'scan' | 'logs')}
        items={[
          {
            key: 'scan',
            label: (
              <span className="inline-flex items-center gap-1.5">
                <ScanOutlined />
                Quét &amp; Đối chiếu hóa đơn
                {activePreview ? <Badge status="processing" /> : null}
              </span>
            ),
            children: scanTabContent,
          },
          {
            key: 'logs',
            label: (
              <span className="inline-flex items-center gap-1.5">
                <HistoryOutlined />
                Lịch sử quét AI
              </span>
            ),
            children: logsTabContent,
          },
        ]}
      />
    </div>
  );
}
