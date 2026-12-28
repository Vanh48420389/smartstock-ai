import { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeftOutlined,
  DeleteOutlined,
  PlusOutlined,
  SaveOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Col,
  DatePicker,
  Divider,
  Form,
  Input,
  InputNumber,
  Row,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
} from 'antd';
import type { TableProps } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore } from '@/app/authStore';
import { productApi, type ProductResponse } from '@/features/products/productApi';
import {
  QuickCreateProductModal,
  type QuickCreateProductInitialValues,
} from '@/features/products/QuickCreateProductModal';
import {
  invalidateReceiptRelatedQueries,
  receiptApi,
  type ReceiptCreateLocationState,
  type ReceiptCreatePayload,
  type ReceiptPrefillItem,
} from '@/features/receipts/receiptApi';
import { supplierApi, type SupplierResponse } from '@/features/suppliers/supplierApi';
import { SupplierFormModal } from '@/features/suppliers/SupplierFormModal';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatNumber, formatVnd } from '@/shared/utils/format';
import {
  computeDocumentTotal,
  computeLineTotal,
} from '@/shared/utils/inventoryMath';

interface ReceiptLineDraft {
  rowKey: string;
  productId: number | null;
  quantity: number | null;
  unitPrice: number | null;
  note: string;
}

interface ReceiptHeaderFormValues {
  supplierId?: number;
  invoiceNumber?: string;
  receiptDate?: Dayjs;
  confirmImmediately: boolean;
  updateProductImportPrice: boolean;
  note?: string;
}

interface ProductPickerEntry {
  id: number;
  sku: string;
  name: string;
  unit: string;
  currentStock: number;
  importPrice: number;
  barcode?: string | null;
}

function createEmptyLine(index: number): ReceiptLineDraft {
  return {
    rowKey: `line-${Date.now()}-${index}-${Math.random().toString(36).slice(2, 7)}`,
    productId: null,
    quantity: 1,
    unitPrice: 0,
    note: '',
  };
}

function createInitialLinesFromPrefill(prefillItems?: ReceiptPrefillItem[]): ReceiptLineDraft[] {
  if (!prefillItems || prefillItems.length === 0) {
    return [createEmptyLine(0)];
  }
  return prefillItems.map((item, idx) => ({
    rowKey: `prefill-${item.productId}-${idx}`,
    productId: item.productId,
    quantity: Number.isInteger(item.quantity) && item.quantity > 0 ? item.quantity : 1,
    unitPrice:
      typeof item.unitPrice === 'number' && Number.isFinite(item.unitPrice) && item.unitPrice >= 0
        ? item.unitPrice
        : 0,
    note: item.note ?? '',
  }));
}

function createInitialProductsMapFromPrefill(
  prefillItems?: ReceiptPrefillItem[]
): Record<number, ProductPickerEntry> {
  if (!prefillItems || prefillItems.length === 0) {
    return {};
  }
  const map: Record<number, ProductPickerEntry> = {};
  for (const item of prefillItems) {
    map[item.productId] = {
      id: item.productId,
      sku: item.sku,
      name: item.productName,
      unit: item.unit,
      currentStock: item.currentStock ?? 0,
      importPrice:
        typeof item.unitPrice === 'number' && Number.isFinite(item.unitPrice) && item.unitPrice >= 0
          ? item.unitPrice
          : 0,
    };
  }
  return map;
}

export function ReceiptCreatePage() {
  const [form] = Form.useForm<ReceiptHeaderFormValues>();
  const navigate = useNavigate();
  const location = useLocation();
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const isAdmin = useAuthStore((state) => state.isAdmin);

  const locationState = (location.state as ReceiptCreateLocationState | null) ?? null;
  const prefillItems = useMemo(
    () =>
      locationState?.prefillItems && locationState.prefillItems.length > 0
        ? locationState.prefillItems
        : undefined,
    [locationState?.prefillItems]
  );

  const editedPriceKeysRef = useRef<Set<string>>(new Set());

  const [lines, setLines] = useState<ReceiptLineDraft[]>(() =>
    createInitialLinesFromPrefill(prefillItems)
  );
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [lineValidationError, setLineValidationError] = useState<string | null>(null);
  const [showPrefillBanner, setShowPrefillBanner] = useState<boolean>(Boolean(prefillItems));

  const [supplierSearchInput, setSupplierSearchInput] = useState('');
  const [supplierKeyword, setSupplierKeyword] = useState('');
  const [productSearchInput, setProductSearchInput] = useState('');
  const [productKeyword, setProductKeyword] = useState('');

  const [selectedSuppliersMap, setSelectedSuppliersMap] = useState<Record<number, SupplierResponse>>({});
  const [selectedProductsMap, setSelectedProductsMap] = useState<Record<number, ProductPickerEntry>>(
    () => createInitialProductsMapFromPrefill(prefillItems)
  );

  useEffect(() => {
    if (!prefillItems || prefillItems.length === 0) {
      return;
    }
    let cancelled = false;
    const uniqueProductIds = Array.from(new Set(prefillItems.map((item) => item.productId)));
    const needsPriceByProductId = new Set(
      prefillItems
        .filter((item) => item.unitPrice === null || item.unitPrice === undefined)
        .map((item) => item.productId)
    );

    void Promise.allSettled(uniqueProductIds.map((id) => productApi.getProduct(id))).then(
      (results) => {
        if (cancelled) {
          return;
        }
        const fetchedProducts = new Map<number, ProductResponse>();
        for (const result of results) {
          if (result.status === 'fulfilled') {
            fetchedProducts.set(result.value.id, result.value);
          }
        }
        if (fetchedProducts.size === 0) {
          return;
        }
        setSelectedProductsMap((prev) => {
          const next = { ...prev };
          for (const prod of fetchedProducts.values()) {
            next[prod.id] = {
              id: prod.id,
              sku: prod.sku,
              name: prod.name,
              unit: prod.unit,
              currentStock: prod.currentStock,
              importPrice: prod.importPrice,
              barcode: prod.barcode,
            };
          }
          return next;
        });
        if (needsPriceByProductId.size > 0) {
          setLines((prev) =>
            prev.map((line) => {
              if (
                line.productId === null ||
                !needsPriceByProductId.has(line.productId) ||
                editedPriceKeysRef.current.has(line.rowKey)
              ) {
                return line;
              }
              const prod = fetchedProducts.get(line.productId);
              return prod ? { ...line, unitPrice: prod.importPrice } : line;
            })
          );
        }
      }
    );

    return () => {
      cancelled = true;
    };
  }, [prefillItems]);

  const [supplierModalOpen, setSupplierModalOpen] = useState(false);
  const [quickProductModalOpen, setQuickProductModalOpen] = useState(false);
  const [quickProductTargetRowKey, setQuickProductTargetRowKey] = useState<string | null>(null);
  const [quickProductInitialValues, setQuickProductInitialValues] = useState<
    QuickCreateProductInitialValues | undefined
  >(undefined);

  const confirmImmediately = Form.useWatch('confirmImmediately', form) ?? true;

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
    const map = new Map<number, SupplierResponse>();
    for (const sup of Object.values(selectedSuppliersMap)) {
      map.set(sup.id, sup);
    }
    for (const sup of suppliersQuery.data?.items ?? []) {
      map.set(sup.id, sup);
    }
    return map;
  }, [suppliersQuery.data?.items, selectedSuppliersMap]);

  const supplierOptions = useMemo(() => {
    const sourceItems = supplierKeyword
      ? (suppliersQuery.data?.items ?? [])
      : Array.from(supplierById.values());
    return sourceItems.map((sup) => ({
      value: sup.id,
      label: `${sup.code} — ${sup.name}`,
    }));
  }, [supplierKeyword, suppliersQuery.data?.items, supplierById]);

  const productById = useMemo(() => {
    const map = new Map<number, ProductPickerEntry>();
    for (const prod of Object.values(selectedProductsMap)) {
      map.set(prod.id, prod);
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
  }, [productsQuery.data?.items, selectedProductsMap]);

  const productOptions = useMemo(() => {
    const sourceItems = productKeyword
      ? (productsQuery.data?.items ?? [])
      : Array.from(productById.values());
    return sourceItems.map((prod) => ({
      value: prod.id,
      label: `${prod.sku} — ${prod.name}`,
    }));
  }, [productKeyword, productsQuery.data?.items, productById]);

  const createMutation = useMutation({
    mutationFn: (payload: ReceiptCreatePayload) => receiptApi.createReceipt(payload),
    onSuccess: (created) => {
      setSubmitError(null);
      message.success(
        created.status === 'CONFIRMED'
          ? `Đã tạo và xác nhận phiếu nhập ${created.receiptCode}`
          : `Đã lưu nháp phiếu nhập ${created.receiptCode}`
      );
      invalidateReceiptRelatedQueries(queryClient, created.id);
      navigate('/receipts');
    },
    onError: (error) => {
      setSubmitError(extractErrorMessage(error, 'Không thể tạo phiếu nhập kho. Vui lòng kiểm tra lại.'));
    },
  });

  const handleSelectProduct = (rowKey: string, productId: number) => {
    const picked = productById.get(productId);
    if (picked) {
      setSelectedProductsMap((prev) => ({ ...prev, [picked.id]: picked }));
    }
    setLineValidationError(null);
    setProductSearchInput('');
    setProductKeyword('');
    setLines((prev) =>
      prev.map((line) => {
        if (line.rowKey !== rowKey) {
          return line;
        }
        return {
          ...line,
          productId,
          unitPrice: picked ? picked.importPrice : line.unitPrice,
        };
      })
    );
  };

  const handleOpenQuickCreate = (targetRowKey: string | null) => {
    setQuickProductTargetRowKey(targetRowKey);
    const trimmedSearch = productSearchInput.trim();
    setQuickProductInitialValues(trimmedSearch ? { name: trimmedSearch } : undefined);
    setQuickProductModalOpen(true);
  };

  const handleQuickProductCreated = (created: ProductResponse) => {
    setSelectedProductsMap((prev) => ({ ...prev, [created.id]: created }));
    setQuickProductModalOpen(false);
    setLineValidationError(null);

    setLines((prev) => {
      if (quickProductTargetRowKey) {
        return prev.map((line) =>
          line.rowKey === quickProductTargetRowKey
            ? { ...line, productId: created.id, unitPrice: created.importPrice }
            : line
        );
      }
      const firstEmpty = prev.find((line) => line.productId === null);
      if (firstEmpty) {
        return prev.map((line) =>
          line.rowKey === firstEmpty.rowKey
            ? { ...line, productId: created.id, unitPrice: created.importPrice }
            : line
        );
      }
      return [
        ...prev,
        {
          rowKey: `line-${Date.now()}-${prev.length}`,
          productId: created.id,
          quantity: 1,
          unitPrice: created.importPrice,
          note: '',
        },
      ];
    });
    setQuickProductTargetRowKey(null);
  };

  const handleRemoveLine = (rowKey: string) => {
    setLines((prev) => {
      if (prev.length <= 1) {
        return prev;
      }
      return prev.filter((line) => line.rowKey !== rowKey);
    });
  };

  const handleFinish = (values: ReceiptHeaderFormValues) => {
    setSubmitError(null);
    setLineValidationError(null);

    if (!values.supplierId) {
      setLineValidationError('Vui lòng chọn nhà cung cấp.');
      return;
    }

    if (lines.length === 0) {
      setLineValidationError('Phiếu nhập phải có ít nhất 1 mặt hàng.');
      return;
    }

    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      if (!line.productId) {
        setLineValidationError(`Dòng ${i + 1}: Vui lòng chọn sản phẩm.`);
        return;
      }
      if (line.quantity === null || !Number.isInteger(line.quantity) || line.quantity <= 0) {
        setLineValidationError(`Dòng ${i + 1}: Số lượng nhập phải là số nguyên lớn hơn 0.`);
        return;
      }
      if (line.unitPrice === null || line.unitPrice < 0) {
        setLineValidationError(`Dòng ${i + 1}: Đơn giá nhập không được âm.`);
        return;
      }
    }

    const trimmedInvoice = values.invoiceNumber?.trim();
    const trimmedNote = values.note?.trim();

    createMutation.mutate({
      supplierId: values.supplierId,
      invoiceNumber: trimmedInvoice && trimmedInvoice.length > 0 ? trimmedInvoice : null,
      receiptDate: values.receiptDate ? values.receiptDate.format('YYYY-MM-DD') : null,
      confirmImmediately: values.confirmImmediately,
      updateProductImportPrice:
        isAdmin && values.confirmImmediately ? values.updateProductImportPrice : false,
      note: trimmedNote && trimmedNote.length > 0 ? trimmedNote : null,
      items: lines.map((line) => ({
        productId: line.productId!,
        quantity: line.quantity!,
        unitPrice: line.unitPrice!,
        note: line.note.trim() || null,
      })),
    });
  };

  const grandTotal = useMemo(() => computeDocumentTotal(lines), [lines]);
  const totalQuantity = useMemo(
    () =>
      lines.reduce(
        (sum, line) => sum + (line.quantity !== null && Number.isFinite(line.quantity) ? line.quantity : 0),
        0
      ),
    [lines]
  );

  const lineColumns: NonNullable<TableProps<ReceiptLineDraft>['columns']> = [
    {
      title: '#',
      key: 'index',
      width: 48,
      align: 'center',
      render: (_value, _record, index) => <span className="text-slate-500">{index + 1}</span>,
    },
    {
      title: 'Sản phẩm',
      key: 'productId',
      minWidth: 290,
      render: (_value, line) => {
        const selectedProd = line.productId ? productById.get(line.productId) : undefined;
        return (
          <div className="space-y-1">
            <Select<number>
              showSearch
              value={line.productId ?? undefined}
              placeholder="Tìm theo SKU, barcode hoặc tên sản phẩm..."
              className="w-full"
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
              onChange={(val) => handleSelectProduct(line.rowKey, val)}
              options={productOptions}
              optionRender={(option) => {
                const prod = productById.get(Number(option.value));
                if (!prod) {
                  return option.label;
                }
                return (
                  <div className="flex items-center justify-between gap-3 py-0.5">
                    <div className="min-w-0">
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
                    <span className="tabular-nums shrink-0 text-xs text-slate-500">
                      Tồn: {formatNumber(prod.currentStock)} {prod.unit}
                    </span>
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
                      onClick={() => handleOpenQuickCreate(line.rowKey)}
                      className="!px-0"
                    >
                      Tạo nhanh sản phẩm mới
                    </Button>
                  </div>
                </>
              )}
            />
            {selectedProd ? (
              <div className="text-xs text-slate-500">
                ĐVT: <strong className="text-slate-700">{selectedProd.unit}</strong> • Tồn hiện tại:{' '}
                <span className="tabular-nums font-medium text-slate-700">
                  {formatNumber(selectedProd.currentStock)}
                </span>{' '}
                • Giá nhập danh mục:{' '}
                <span className="tabular-nums">{formatVnd(selectedProd.importPrice)}</span>
              </div>
            ) : null}
          </div>
        );
      },
    },
    {
      title: 'Số lượng',
      key: 'quantity',
      width: 120,
      align: 'right',
      render: (_value, line) => (
        <InputNumber<number>
          min={1}
          precision={0}
          value={line.quantity}
          onChange={(val) => {
            setLineValidationError(null);
            setLines((prev) =>
              prev.map((item) =>
                item.rowKey === line.rowKey ? { ...item, quantity: val } : item
              )
            );
          }}
          className="w-full tabular-nums"
        />
      ),
    },
    {
      title: 'Đơn giá nhập',
      key: 'unitPrice',
      width: 170,
      align: 'right',
      render: (_value, line) => (
        <InputNumber<number>
          min={0}
          max={9999999999999.99}
          addonAfter="₫"
          value={line.unitPrice}
          onChange={(val) => {
            editedPriceKeysRef.current.add(line.rowKey);
            setLineValidationError(null);
            setLines((prev) =>
              prev.map((item) =>
                item.rowKey === line.rowKey ? { ...item, unitPrice: val } : item
              )
            );
          }}
          className="w-full tabular-nums"
        />
      ),
    },
    {
      title: 'Thành tiền',
      key: 'lineTotal',
      width: 150,
      align: 'right',
      render: (_value, line) => (
        <span className="tabular-nums font-semibold text-slate-900">
          {formatVnd(computeLineTotal(line.quantity, line.unitPrice))}
        </span>
      ),
    },
    {
      title: 'Ghi chú dòng',
      key: 'note',
      width: 170,
      render: (_value, line) => (
        <Input
          value={line.note}
          maxLength={255}
          placeholder="Quy cách, lô hàng..."
          onChange={(e) => {
            const val = e.target.value;
            setLines((prev) =>
              prev.map((item) => (item.rowKey === line.rowKey ? { ...item, note: val } : item))
            );
          }}
        />
      ),
    },
    {
      title: '',
      key: 'remove',
      width: 52,
      align: 'center',
      render: (_value, line) => (
        <Button
          type="text"
          danger
          size="small"
          icon={<DeleteOutlined />}
          disabled={lines.length <= 1}
          onClick={() => handleRemoveLine(line.rowKey)}
          aria-label="Xóa dòng hàng"
        />
      ),
    },
  ];

  return (
    <div>
      <PageHeader
        title="Tạo phiếu nhập kho"
        subtitle="Ghi nhận hàng nhập từ nhà cung cấp ở trạng thái Nháp hoặc Xác nhận cộng tồn kho ngay."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-05
          </Tag>
        }
        extra={
          <Button icon={<ArrowLeftOutlined />} onClick={() => navigate('/receipts')}>
            Quay lại danh sách
          </Button>
        }
      />

      {showPrefillBanner && prefillItems ? (
        <Alert
          type="info"
          showIcon
          closable
          onClose={() => setShowPrefillBanner(false)}
          className="mb-4"
          message={`Đã điền sẵn ${prefillItems.length} mặt hàng từ ${locationState?.sourceLabel || 'Cảnh báo tồn kho AI'}`}
          description="Vui lòng chọn nhà cung cấp và kiểm tra lại số lượng, đơn giá nhập trước khi xác nhận phiếu."
        />
      ) : null}

      {submitError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message="Lưu phiếu nhập kho thất bại"
          description={submitError}
        />
      ) : null}

      {lineValidationError ? (
        <Alert
          role="alert"
          type="warning"
          showIcon
          className="mb-4"
          message={lineValidationError}
        />
      ) : null}

      <Form<ReceiptHeaderFormValues>
        form={form}
        layout="vertical"
        initialValues={{
          receiptDate: dayjs(),
          confirmImmediately: true,
          updateProductImportPrice: false,
          note: locationState?.note ?? '',
        }}
        onFinish={handleFinish}
      >
        <Card title="Thông tin chứng từ nhập" className="mb-4 border-slate-200 shadow-xs">
          <Row gutter={16}>
            <Col xs={24} md={12} lg={9}>
              <Form.Item
                name="supplierId"
                label={
                  <div className="flex w-full items-center justify-between gap-2">
                    <span>Nhà cung cấp</span>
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
                      Thêm NCC mới
                    </Button>
                  </div>
                }
                rules={[{ required: true, message: 'Vui lòng chọn nhà cung cấp' }]}
              >
                <Select<number>
                  showSearch
                  placeholder="Tìm theo mã, tên, SĐT hoặc MST NCC..."
                  loading={suppliersQuery.isFetching}
                  onSearch={setSupplierSearchInput}
                  filterOption={false}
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
                  onChange={(val) => {
                    const matched = val !== undefined ? supplierById.get(val) : undefined;
                    if (matched) {
                      setSelectedSuppliersMap((prev) => ({ ...prev, [matched.id]: matched }));
                    }
                    setSupplierSearchInput('');
                    setSupplierKeyword('');
                  }}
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

            <Col xs={24} sm={12} md={6} lg={5}>
              <Form.Item
                name="invoiceNumber"
                label="Số hóa đơn NCC"
                rules={[{ max: 100, message: 'Số hóa đơn tối đa 100 ký tự' }]}
              >
                <Input placeholder="VD: HD-001248" className="font-mono-code" />
              </Form.Item>
            </Col>

            <Col xs={24} sm={12} md={6} lg={4}>
              <Form.Item name="receiptDate" label="Ngày nhập kho">
                <DatePicker format="DD/MM/YYYY" className="w-full" />
              </Form.Item>
            </Col>

            <Col xs={24} lg={6}>
              <div className="rounded-lg border border-slate-200 bg-slate-50 px-3.5 py-2.5">
                <div className="mb-2 flex items-center justify-between gap-2">
                  <span className="text-sm font-medium text-slate-800">
                    Xác nhận nhập kho ngay
                  </span>
                  <Form.Item name="confirmImmediately" valuePropName="checked" noStyle>
                    <Switch
                      onChange={(checked) => {
                        if (!checked) {
                          form.setFieldValue('updateProductImportPrice', false);
                        }
                      }}
                    />
                  </Form.Item>
                </div>

                <Tooltip title={!isAdmin ? 'Chỉ ADMIN mới được cập nhật giá nhập' : undefined}>
                  <div className="flex items-center justify-between gap-2">
                    <span
                      className={`text-xs ${
                        isAdmin && confirmImmediately ? 'text-slate-700' : 'text-slate-400'
                      }`}
                    >
                      Cập nhật giá nhập mới vào SP
                    </span>
                    <Form.Item name="updateProductImportPrice" valuePropName="checked" noStyle>
                      <Switch size="small" disabled={!isAdmin || !confirmImmediately} />
                    </Form.Item>
                  </div>
                </Tooltip>
              </div>
            </Col>
          </Row>

          <Form.Item name="note" label="Ghi chú phiếu nhập" className="!mb-0">
            <Input.TextArea rows={2} placeholder="Thông tin đợt giao hàng, ghi chú kiểm nhận..." />
          </Form.Item>
        </Card>

        <Card
          title="Danh sách mặt hàng nhập"
          extra={
            <Space>
              <Button icon={<PlusOutlined />} onClick={() => handleOpenQuickCreate(null)}>
                Tạo nhanh SP
              </Button>
              <Button
                type="dashed"
                icon={<PlusOutlined />}
                onClick={() => setLines((prev) => [...prev, createEmptyLine(prev.length)])}
              >
                Thêm dòng
              </Button>
            </Space>
          }
          className="border-slate-200 shadow-xs"
        >
          <Table<ReceiptLineDraft>
            rowKey="rowKey"
            columns={lineColumns}
            dataSource={lines}
            pagination={false}
            size="small"
            scroll={{ x: 980 }}
          />

          <div className="mt-5 flex flex-col items-start justify-between gap-4 border-t border-slate-200 pt-4 sm:flex-row sm:items-center">
            <div className="text-xs text-slate-500">
              Tổng cộng <strong>{lines.length}</strong> dòng hàng • Tổng số lượng:{' '}
              <strong className="tabular-nums text-slate-800">{formatNumber(totalQuantity)}</strong>
              <span className="block sm:inline sm:before:mx-2 sm:before:content-['•']">
                Máy chủ tự động tính lại thành tiền &amp; tổng tiền theo DECIMAL(15,2).
              </span>
            </div>

            <div className="flex flex-wrap items-center gap-4 self-end sm:self-auto">
              <div className="text-right">
                <div className="text-xs text-slate-500">Tổng tiền dự kiến</div>
                <div className="tabular-nums text-xl font-bold text-brand-navy">
                  {formatVnd(grandTotal)}
                </div>
              </div>

              <Button
                type="primary"
                size="large"
                htmlType="submit"
                icon={<SaveOutlined />}
                loading={createMutation.isPending}
              >
                {confirmImmediately ? 'Tạo & Xác nhận nhập kho' : 'Lưu phiếu nhập nháp'}
              </Button>
            </div>
          </div>
        </Card>
      </Form>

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
            [createdSupplier.id]: createdSupplier,
          }));
          form.setFieldValue('supplierId', createdSupplier.id);
        }}
      />
    </div>
  );
}
