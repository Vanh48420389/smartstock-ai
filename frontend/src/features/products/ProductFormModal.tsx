import { useState } from 'react';
import { LockOutlined } from '@ant-design/icons';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert, App, Button, Col, Form, Input, InputNumber, Modal, Row, Tag } from 'antd';
import { useAuthStore } from '@/app/authStore';
import {
  productApi,
  type ProductCreatePayload,
  type ProductResponse,
  type ProductUpdatePayload,
} from '@/features/products/productApi';
import { extractErrorMessage, formatNumber } from '@/shared/utils/format';

export interface ProductFormModalProps {
  open: boolean;
  product: ProductResponse | null;
  onCancel: () => void;
  onSaved?: (product: ProductResponse) => void;
}

interface ProductFormValues {
  sku: string;
  barcode?: string;
  name: string;
  category?: string;
  unit: string;
  importPrice: number | null;
  sellPrice: number | null;
  minStockThreshold: number | null;
  description?: string;
}

function toNullableTrimmed(value?: string): string | null {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : null;
}

function ProductFormContent({
  product,
  onCancel,
  onSaved,
}: Omit<ProductFormModalProps, 'open'>) {
  const [form] = Form.useForm<ProductFormValues>();
  const [submitError, setSubmitError] = useState<string | null>(null);
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const isAdmin = useAuthStore((state) => state.isAdmin);
  const isEditing = Boolean(product);
  const lockRestrictedFields = isEditing && !isAdmin;

  const watchedImportPrice = Form.useWatch('importPrice', form);
  const watchedSellPrice = Form.useWatch('sellPrice', form);
  const showMarginWarning =
    typeof watchedImportPrice === 'number' &&
    typeof watchedSellPrice === 'number' &&
    watchedSellPrice < watchedImportPrice;

  const mutation = useMutation({
    mutationFn: (values: ProductFormValues) => {
      if (!product) {
        const createPayload: ProductCreatePayload = {
          sku: values.sku.trim().toUpperCase(),
          barcode: toNullableTrimmed(values.barcode),
          name: values.name.trim(),
          category: toNullableTrimmed(values.category),
          unit: values.unit.trim(),
          importPrice: values.importPrice ?? 0,
          sellPrice: values.sellPrice ?? 0,
          minStockThreshold: values.minStockThreshold ?? 10,
          description: toNullableTrimmed(values.description),
        };
        return productApi.createProduct(createPayload);
      }

      if (!isAdmin) {
        // STAFF cannot modify SKU, importPrice, sellPrice, or minStockThreshold — omit restricted fields.
        const staffPayload: ProductUpdatePayload = {
          barcode: toNullableTrimmed(values.barcode),
          name: values.name.trim(),
          category: toNullableTrimmed(values.category),
          unit: values.unit.trim(),
          description: toNullableTrimmed(values.description),
          version: product.version,
        };
        return productApi.updateProduct(product.id, staffPayload);
      }

      const adminPayload: ProductUpdatePayload = {
        sku: values.sku.trim().toUpperCase(),
        barcode: toNullableTrimmed(values.barcode),
        name: values.name.trim(),
        category: toNullableTrimmed(values.category),
        unit: values.unit.trim(),
        importPrice: values.importPrice ?? 0,
        sellPrice: values.sellPrice ?? 0,
        minStockThreshold: values.minStockThreshold ?? 10,
        description: toNullableTrimmed(values.description),
        version: product.version,
      };
      return productApi.updateProduct(product.id, adminPayload);
    },
    onSuccess: (saved) => {
      setSubmitError(null);
      message.success(
        isEditing
          ? `Đã cập nhật sản phẩm ${saved.sku}`
          : `Đã tạo sản phẩm ${saved.sku}`
      );
      void queryClient.invalidateQueries({ queryKey: ['products'] });
      void queryClient.invalidateQueries({ queryKey: ['product', saved.id] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      onSaved?.(saved);
      onCancel();
    },
    onError: (error) => {
      setSubmitError(
        extractErrorMessage(error, 'Không thể lưu thông tin sản phẩm. Vui lòng kiểm tra lại.')
      );
    },
  });

  const handleFinish = (values: ProductFormValues) => {
    setSubmitError(null);
    mutation.mutate(values);
  };

  return (
    <>
      {isEditing && product ? (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-sm">
          <span className="text-slate-600">
            Tồn kho hiện tại:{' '}
            <strong className="tabular-nums text-slate-900">
              {formatNumber(product.currentStock)} {product.unit}
            </strong>
          </span>
          <Tag color="default" className="!m-0 text-xs">
            Chỉ thay đổi qua Phiếu nhập / Phiếu xuất
          </Tag>
        </div>
      ) : null}

      {lockRestrictedFields ? (
        <Alert
          type="info"
          showIcon
          icon={<LockOutlined />}
          className="mb-4"
          message="Quyền nhân viên kho (STAFF)"
          description="Mã SKU, giá nhập, giá bán và ngưỡng tồn tối thiểu được khóa khi chỉnh sửa. Chỉ Quản trị viên (ADMIN) mới có quyền thay đổi các trường này."
        />
      ) : null}

      {showMarginWarning ? (
        <Alert
          type="warning"
          showIcon
          className="mb-4"
          message="Cảnh báo giá bán thấp hơn giá nhập"
          description="Giá bán đang nhỏ hơn giá nhập. Hệ thống vẫn cho phép lưu nếu áp dụng chương trình xả hàng."
        />
      ) : null}

      {submitError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message={isEditing ? 'Cập nhật sản phẩm thất bại' : 'Tạo sản phẩm thất bại'}
          description={submitError}
        />
      ) : null}

      <Form<ProductFormValues>
        form={form}
        layout="vertical"
        validateTrigger={['onBlur', 'onSubmit']}
        initialValues={{
          sku: product?.sku ?? '',
          barcode: product?.barcode ?? '',
          name: product?.name ?? '',
          category: product?.category ?? '',
          unit: product?.unit ?? 'cái',
          importPrice: product?.importPrice ?? 0,
          sellPrice: product?.sellPrice ?? 0,
          minStockThreshold: product?.minStockThreshold ?? 10,
          description: product?.description ?? '',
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
              <Input
                placeholder="VD: AQUA-500ML"
                disabled={lockRestrictedFields}
                className="font-mono-code uppercase"
              />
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
              <Input placeholder="chai, lon, thùng, hộp, gói..." />
            </Form.Item>
          </Col>
          <Col xs={24} sm={12}>
            <Form.Item
              name="category"
              label="Danh mục"
              rules={[{ max: 100, message: 'Danh mục tối đa 100 ký tự' }]}
            >
              <Input placeholder="VD: Đồ uống, Gia vị, Bánh kẹo..." />
            </Form.Item>
          </Col>
        </Row>

        <Row gutter={12}>
          <Col xs={24} sm={8}>
            <Form.Item
              name="importPrice"
              label="Giá nhập (VND)"
              rules={[
                { required: !lockRestrictedFields, message: 'Vui lòng nhập giá nhập' },
                { type: 'number', min: 0, message: 'Giá nhập >= 0' },
              ]}
            >
              <InputNumber<number>
                min={0}
                max={9999999999999.99}
                suffix="₫"
                disabled={lockRestrictedFields}
                className="w-full tabular-nums"
              />
            </Form.Item>
          </Col>
          <Col xs={24} sm={8}>
            <Form.Item
              name="sellPrice"
              label="Giá bán (VND)"
              rules={[
                { required: !lockRestrictedFields, message: 'Vui lòng nhập giá bán' },
                { type: 'number', min: 0, message: 'Giá bán >= 0' },
              ]}
            >
              <InputNumber<number>
                min={0}
                max={9999999999999.99}
                suffix="₫"
                disabled={lockRestrictedFields}
                className="w-full tabular-nums"
              />
            </Form.Item>
          </Col>
          <Col xs={24} sm={8}>
            <Form.Item
              name="minStockThreshold"
              label="Ngưỡng tồn tối thiểu"
              rules={[
                { required: !lockRestrictedFields, message: 'Vui lòng nhập ngưỡng tồn tối thiểu' },
                { type: 'number', min: 0, message: 'Ngưỡng >= 0' },
              ]}
            >
              <InputNumber<number>
                min={0}
                precision={0}
                disabled={lockRestrictedFields}
                className="w-full tabular-nums"
              />
            </Form.Item>
          </Col>
        </Row>

        <Form.Item name="description" label="Mô tả chi tiết">
          <Input.TextArea rows={2} placeholder="Quy cách đóng gói, ghi chú lưu kho..." />
        </Form.Item>

        <div className="mt-5 flex justify-end gap-2">
          <Button onClick={onCancel} disabled={mutation.isPending}>
            Hủy
          </Button>
          <Button type="primary" htmlType="submit" loading={mutation.isPending}>
            {isEditing ? 'Lưu thay đổi' : 'Tạo sản phẩm'}
          </Button>
        </div>
      </Form>
    </>
  );
}

export function ProductFormModal({ open, product, onCancel, onSaved }: ProductFormModalProps) {
  return (
    <Modal
      title={product ? `Chỉnh sửa sản phẩm • ${product.sku}` : 'Thêm sản phẩm mới'}
      open={open}
      onCancel={onCancel}
      footer={null}
      width={680}
      maskClosable={false}
    >
      {open ? <ProductFormContent product={product} onCancel={onCancel} onSaved={onSaved} /> : null}
    </Modal>
  );
}
