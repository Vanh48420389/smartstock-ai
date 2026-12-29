import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert, App, Button, Col, Form, Input, InputNumber, Modal, Row } from 'antd';
import {
  productApi,
  type ProductCreatePayload,
  type ProductResponse,
} from '@/features/products/productApi';
import { extractErrorMessage } from '@/shared/utils/format';

export interface QuickCreateProductInitialValues {
  sku?: string;
  barcode?: string;
  name?: string;
  category?: string;
  unit?: string;
  importPrice?: number;
  sellPrice?: number;
  minStockThreshold?: number;
  description?: string;
}

export interface QuickCreateProductModalProps {
  open: boolean;
  initialValues?: QuickCreateProductInitialValues;
  onCancel: () => void;
  onCreated: (product: ProductResponse) => void;
}

interface QuickCreateFormValues {
  sku: string;
  barcode?: string;
  name: string;
  category?: string;
  unit: string;
  importPrice: number | null;
  sellPrice: number | null;
  minStockThreshold: number | null;
}

function toNullableTrimmed(value?: string): string | null {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : null;
}

function QuickCreateProductFormContent({
  initialValues,
  onCancel,
  onCreated,
}: Omit<QuickCreateProductModalProps, 'open'>) {
  const [form] = Form.useForm<QuickCreateFormValues>();
  const [submitError, setSubmitError] = useState<string | null>(null);
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  const watchedImportPrice = Form.useWatch('importPrice', form);
  const watchedSellPrice = Form.useWatch('sellPrice', form);
  const showMarginWarning =
    typeof watchedImportPrice === 'number' &&
    typeof watchedSellPrice === 'number' &&
    watchedSellPrice > 0 &&
    watchedSellPrice < watchedImportPrice;

  const createMutation = useMutation({
    mutationFn: (payload: ProductCreatePayload) => productApi.createProduct(payload),
    onSuccess: (created) => {
      setSubmitError(null);
      message.success(`Đã tạo nhanh sản phẩm ${created.sku} — ${created.name}`);
      void queryClient.invalidateQueries({ queryKey: ['products'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      onCreated(created);
    },
    onError: (error) => {
      setSubmitError(
        extractErrorMessage(error, 'Không thể tạo nhanh sản phẩm. Vui lòng kiểm tra lại.')
      );
    },
  });

  const handleFinish = (values: QuickCreateFormValues) => {
    setSubmitError(null);
    createMutation.mutate({
      sku: values.sku.trim().toUpperCase(),
      barcode: toNullableTrimmed(values.barcode),
      name: values.name.trim(),
      category: toNullableTrimmed(values.category),
      unit: values.unit.trim(),
      importPrice: values.importPrice ?? 0,
      sellPrice: values.sellPrice ?? 0,
      minStockThreshold: values.minStockThreshold ?? 10,
      description: toNullableTrimmed(initialValues?.description),
    });
  };

  return (
    <>
      {submitError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message="Tạo sản phẩm thất bại"
          description={submitError}
        />
      ) : null}

      {showMarginWarning ? (
        <Alert
          type="warning"
          showIcon
          className="mb-4"
          message="Giá bán hiện thấp hơn giá nhập (vẫn có thể lưu nếu cần)."
        />
      ) : null}

      <Form<QuickCreateFormValues>
        form={form}
        layout="vertical"
        validateTrigger={['onBlur', 'onSubmit']}
        initialValues={{
          sku: initialValues?.sku ?? '',
          barcode: initialValues?.barcode ?? '',
          name: initialValues?.name ?? '',
          category: initialValues?.category ?? '',
          unit: initialValues?.unit ?? 'cái',
          importPrice: initialValues?.importPrice ?? 0,
          sellPrice: initialValues?.sellPrice ?? 0,
          minStockThreshold: initialValues?.minStockThreshold ?? 10,
        }}
        onFinish={handleFinish}
      >
        <Row gutter={12}>
          <Col xs={24} sm={12}>
            <Form.Item
              name="sku"
              label="Mã SKU"
              rules={[
                { required: true, whitespace: true, message: 'Mã SKU không được để trống' },
                { max: 64, message: 'Mã SKU tối đa 64 ký tự' },
              ]}
            >
              <Input placeholder="VD: AQUA-500ML" className="font-mono-code uppercase" />
            </Form.Item>
          </Col>
          <Col xs={24} sm={12}>
            <Form.Item
              name="barcode"
              label="Mã vạch (Barcode)"
              rules={[{ max: 64, message: 'Mã vạch tối đa 64 ký tự' }]}
            >
              <Input placeholder="VD: 8934588012228" className="font-mono-code" />
            </Form.Item>
          </Col>
        </Row>

        <Form.Item
          name="name"
          label="Tên sản phẩm"
          rules={[
            { required: true, whitespace: true, message: 'Tên sản phẩm không được để trống' },
            { max: 255, message: 'Tên sản phẩm tối đa 255 ký tự' },
          ]}
        >
          <Input placeholder="VD: Nước suối Aquafina 500ml" />
        </Form.Item>

        <Row gutter={12}>
          <Col xs={24} sm={12}>
            <Form.Item
              name="unit"
              label="Đơn vị tính"
              rules={[
                { required: true, whitespace: true, message: 'Đơn vị tính không được để trống' },
                { max: 30, message: 'Đơn vị tính tối đa 30 ký tự' },
              ]}
            >
              <Input placeholder="chai, lon, thùng, hộp..." />
            </Form.Item>
          </Col>
          <Col xs={24} sm={12}>
            <Form.Item
              name="category"
              label="Danh mục"
              rules={[{ max: 100, message: 'Danh mục tối đa 100 ký tự' }]}
            >
              <Input placeholder="VD: Đồ uống, Thực phẩm..." />
            </Form.Item>
          </Col>
        </Row>

        <Row gutter={12}>
          <Col xs={24} sm={8}>
            <Form.Item
              name="importPrice"
              label="Giá nhập (VND)"
              rules={[
                { required: true, message: 'Vui lòng nhập giá nhập' },
                { type: 'number', min: 0, message: 'Giá nhập >= 0' },
              ]}
            >
              <InputNumber<number>
                min={0}
                max={9999999999999.99}
                suffix="₫"
                className="w-full tabular-nums"
              />
            </Form.Item>
          </Col>
          <Col xs={24} sm={8}>
            <Form.Item
              name="sellPrice"
              label="Giá bán (VND)"
              rules={[
                { required: true, message: 'Vui lòng nhập giá bán' },
                { type: 'number', min: 0, message: 'Giá bán >= 0' },
              ]}
            >
              <InputNumber<number>
                min={0}
                max={9999999999999.99}
                suffix="₫"
                className="w-full tabular-nums"
              />
            </Form.Item>
          </Col>
          <Col xs={24} sm={8}>
            <Form.Item
              name="minStockThreshold"
              label="Ngưỡng tối thiểu"
              rules={[
                { required: true, message: 'Vui lòng nhập ngưỡng tồn tối thiểu' },
                { type: 'number', min: 0, message: 'Ngưỡng >= 0' },
              ]}
            >
              <InputNumber<number> min={0} precision={0} className="w-full tabular-nums" />
            </Form.Item>
          </Col>
        </Row>

        <div className="mt-5 flex justify-end gap-2">
          <Button onClick={onCancel} disabled={createMutation.isPending}>
            Hủy
          </Button>
          <Button type="primary" htmlType="submit" loading={createMutation.isPending}>
            Tạo nhanh sản phẩm
          </Button>
        </div>
      </Form>
    </>
  );
}

export function QuickCreateProductModal({
  open,
  initialValues,
  onCancel,
  onCreated,
}: QuickCreateProductModalProps) {
  return (
    <Modal
      title="Tạo nhanh sản phẩm mới"
      open={open}
      onCancel={onCancel}
      footer={null}
      width={640}
      maskClosable={false}
    >
      {open ? (
        <QuickCreateProductFormContent
          initialValues={initialValues}
          onCancel={onCancel}
          onCreated={onCreated}
        />
      ) : null}
    </Modal>
  );
}
