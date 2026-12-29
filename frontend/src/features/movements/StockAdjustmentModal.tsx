import { useEffect, useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, App, Button, Form, Input, InputNumber, Modal, Select, Tag } from 'antd';
import { movementApi, type StockMovementResponse } from '@/features/movements/movementApi';
import { productApi, type ProductResponse } from '@/features/products/productApi';
import { extractErrorMessage, formatNumber } from '@/shared/utils/format';

export interface StockAdjustmentModalProps {
  open: boolean;
  onCancel: () => void;
  onAdjusted?: (movement: StockMovementResponse) => void;
}

interface StockAdjustmentFormValues {
  productId?: number;
  actualStock: number | null;
  note: string;
}

function StockAdjustmentFormContent({
  onCancel,
  onAdjusted,
}: Omit<StockAdjustmentModalProps, 'open'>) {
  const [form] = Form.useForm<StockAdjustmentFormValues>();
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [searchInput, setSearchInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [selectedProduct, setSelectedProduct] = useState<ProductResponse | null>(null);

  const { message } = App.useApp();
  const queryClient = useQueryClient();

  const watchedActualStock = Form.useWatch('actualStock', form);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setKeyword(searchInput.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  const productsQuery = useQuery({
    queryKey: ['products', 'adjustment-picker', keyword],
    queryFn: () =>
      productApi.listProducts({
        keyword: keyword || undefined,
        includeInactive: false,
        size: 50,
        sort: 'name,asc',
      }),
    staleTime: 15_000,
  });

  const productById = useMemo(() => {
    const map = new Map<number, ProductResponse>();
    if (selectedProduct) {
      map.set(selectedProduct.id, selectedProduct);
    }
    for (const prod of productsQuery.data?.items ?? []) {
      map.set(prod.id, prod);
    }
    return map;
  }, [productsQuery.data?.items, selectedProduct]);

  const productOptions = useMemo(() => {
    const sourceItems = keyword
      ? (productsQuery.data?.items ?? [])
      : Array.from(productById.values());
    return sourceItems.map((prod) => ({
      value: prod.id,
      label: `${prod.sku} — ${prod.name}`,
    }));
  }, [keyword, productsQuery.data?.items, productById]);

  const liveDelta =
    selectedProduct !== null &&
    typeof watchedActualStock === 'number' &&
    Number.isFinite(watchedActualStock)
      ? watchedActualStock - selectedProduct.currentStock
      : null;

  const isNoChange = liveDelta === 0;

  const adjustMutation = useMutation({
    mutationFn: (values: StockAdjustmentFormValues) =>
      movementApi.adjustStock({
        productId: values.productId!,
        actualStock: values.actualStock!,
        note: values.note.trim(),
      }),
    onSuccess: (created) => {
      setSubmitError(null);
      message.success(
        `Đã điều chỉnh tồn kho ${created.sku}: ${formatNumber(created.stockBefore)} → ${formatNumber(created.stockAfter)}`
      );
      void queryClient.invalidateQueries({ queryKey: ['stock-movements'] });
      void queryClient.invalidateQueries({ queryKey: ['products'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      onAdjusted?.(created);
      onCancel();
    },
    onError: (error) => {
      setSubmitError(
        extractErrorMessage(error, 'Không thể điều chỉnh kiểm kê tồn kho. Vui lòng thử lại.')
      );
    },
  });

  const handleProductChange = (productId: number | undefined) => {
    setSubmitError(null);
    if (productId === undefined) {
      setSelectedProduct(null);
      form.setFieldValue('actualStock', null);
      return;
    }
    const picked = productById.get(productId) ?? null;
    setSelectedProduct(picked);
    if (picked) {
      form.setFieldValue('actualStock', picked.currentStock);
    }
    setSearchInput('');
    setKeyword('');
  };

  const handleFinish = (values: StockAdjustmentFormValues) => {
    if (!selectedProduct || values.productId === undefined || values.actualStock === null) {
      return;
    }
    if (values.actualStock === selectedProduct.currentStock) {
      return;
    }
    setSubmitError(null);
    adjustMutation.mutate(values);
  };

  return (
    <>
      <Alert
        type="info"
        showIcon
        className="mb-4"
        message="Bút toán kiểm kê bất biến (Append-only)"
        description="Hệ thống sẽ khóa dòng sản phẩm và tạo bút toán ADJUSTMENT_IN hoặc ADJUSTMENT_OUT tương ứng, không sửa đổi lịch sử cũ."
      />

      {submitError ? (
        <Alert
          type="error"
          showIcon
          closable
          onClose={() => setSubmitError(null)}
          className="mb-4"
          message="Điều chỉnh kiểm kê thất bại"
          description={submitError}
        />
      ) : null}

      <Form<StockAdjustmentFormValues>
        form={form}
        layout="vertical"
        requiredMark="optional"
        initialValues={{ actualStock: null, note: '' }}
        onFinish={handleFinish}
      >
        <Form.Item
          name="productId"
          label="Sản phẩm kiểm kê"
          rules={[{ required: true, message: 'Vui lòng chọn sản phẩm cần điều chỉnh' }]}
        >
          <Select<number>
            showSearch
            allowClear
            placeholder="Tìm theo SKU, barcode hoặc tên sản phẩm..."
            loading={productsQuery.isFetching}
            filterOption={false}
            onSearch={setSearchInput}
            onOpenChange={(open) => {
              if (!open) {
                setSearchInput('');
                setKeyword('');
              }
            }}
            labelRender={(item) => {
              const prod = productById.get(Number(item.value));
              return prod ? `${prod.sku} — ${prod.name}` : item.label;
            }}
            options={productOptions}
            onChange={handleProductChange}
            optionRender={(option) => {
              const prod = productById.get(Number(option.value));
              if (!prod) {
                return option.label;
              }
              return (
                <div className="flex items-center justify-between gap-3 py-0.5">
                  <div className="min-w-0">
                    <span className="font-mono-code mr-1.5 text-xs font-semibold text-brand-navy">
                      {prod.sku}
                    </span>
                    <span className="text-slate-900">{prod.name}</span>
                  </div>
                  <span className="tabular-nums shrink-0 text-xs text-slate-500">
                    Tồn: <strong className="text-slate-800">{formatNumber(prod.currentStock)}</strong>{' '}
                    {prod.unit}
                  </span>
                </div>
              );
            }}
          />
        </Form.Item>

        {selectedProduct ? (
          <div className="mb-4 flex flex-wrap items-center justify-between gap-2 rounded-lg border border-solid border-slate-200 bg-slate-50 px-3.5 py-2.5 text-sm">
            <span className="text-slate-600">
              Tồn hệ thống hiện tại:{' '}
              <strong className="tabular-nums text-slate-900">
                {formatNumber(selectedProduct.currentStock)}
              </strong>{' '}
              {selectedProduct.unit}
            </span>
            {liveDelta !== null ? (
              liveDelta > 0 ? (
                <Tag color="green" className="!m-0 tabular-nums font-semibold">
                  +{formatNumber(liveDelta)} {selectedProduct.unit} • Điều chỉnh tăng
                </Tag>
              ) : liveDelta < 0 ? (
                <Tag color="red" className="!m-0 tabular-nums font-semibold">
                  {formatNumber(liveDelta)} {selectedProduct.unit} • Điều chỉnh giảm
                </Tag>
              ) : (
                <Tag color="warning" className="!m-0 font-medium">
                  Không đổi
                </Tag>
              )
            ) : null}
          </div>
        ) : null}

        <Form.Item
          name="actualStock"
          label="Số lượng tồn thực tế sau kiểm kê"
          rules={[
            { required: true, message: 'Vui lòng nhập số lượng tồn thực tế' },
            { type: 'number', min: 0, message: 'Số lượng tồn không được âm' },
          ]}
        >
          <InputNumber<number>
            min={0}
            precision={0}
            placeholder="Nhập số lượng đếm thực tế..."
            className="w-full tabular-nums"
          />
        </Form.Item>

        <Form.Item
          name="note"
          label="Lý do điều chỉnh kiểm kê"
          rules={[
            { required: true, message: 'Vui lòng nhập lý do điều chỉnh' },
            { whitespace: true, message: 'Lý do điều chỉnh không được chỉ chứa khoảng trắng' },
            { max: 500, message: 'Lý do điều chỉnh tối đa 500 ký tự' },
          ]}
        >
          <Input.TextArea
            rows={3}
            maxLength={500}
            showCount
            placeholder="Ví dụ: Kiểm kê cuối tháng lệch 2 lon do hư hỏng vận chuyển..."
          />
        </Form.Item>

        <div className="mt-5 flex justify-end gap-2">
          <Button onClick={onCancel} disabled={adjustMutation.isPending}>
            Hủy
          </Button>
          <Button
            type="primary"
            htmlType="submit"
            loading={adjustMutation.isPending}
            disabled={!selectedProduct || liveDelta === null || isNoChange}
          >
            Xác nhận điều chỉnh
          </Button>
        </div>
      </Form>
    </>
  );
}

export function StockAdjustmentModal({ open, onCancel, onAdjusted }: StockAdjustmentModalProps) {
  return (
    <Modal
      title="Điều chỉnh kiểm kê tồn kho"
      open={open}
      onCancel={onCancel}
      footer={null}
      width={560}
      maskClosable={false}
    >
      {open ? <StockAdjustmentFormContent onCancel={onCancel} onAdjusted={onAdjusted} /> : null}
    </Modal>
  );
}
