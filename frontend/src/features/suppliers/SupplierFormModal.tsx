import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert, App, Button, Col, Form, Input, Modal, Row } from 'antd';
import {
  supplierApi,
  type SupplierRequestPayload,
  type SupplierResponse,
} from '@/features/suppliers/supplierApi';
import { extractErrorMessage } from '@/shared/utils/format';

interface SupplierFormValues {
  code: string;
  name: string;
  phone?: string;
  email?: string;
  address?: string;
  taxCode?: string;
  note?: string;
}

export interface SupplierFormModalProps {
  open: boolean;
  supplier: SupplierResponse | null;
  onCancel: () => void;
  onSaved?: (supplier: SupplierResponse) => void;
}

function toNullableTrimmed(value?: string): string | null {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : null;
}

function SupplierFormContent({
  supplier,
  onCancel,
  onSaved,
}: Omit<SupplierFormModalProps, 'open'>) {
  const [form] = Form.useForm<SupplierFormValues>();
  const [submitError, setSubmitError] = useState<string | null>(null);
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const isEditing = Boolean(supplier);

  const mutation = useMutation({
    mutationFn: (payload: SupplierRequestPayload) =>
      supplier
        ? supplierApi.updateSupplier(supplier.id, payload)
        : supplierApi.createSupplier(payload),
    onSuccess: (saved) => {
      setSubmitError(null);
      message.success(
        isEditing
          ? `Đã cập nhật nhà cung cấp ${saved.code}`
          : `Đã tạo nhà cung cấp ${saved.code}`
      );
      void queryClient.invalidateQueries({ queryKey: ['suppliers'] });
      onSaved?.(saved);
      onCancel();
    },
    onError: (error) => {
      setSubmitError(
        extractErrorMessage(error, 'Không thể lưu thông tin nhà cung cấp. Vui lòng kiểm tra lại.')
      );
    },
  });

  const handleFinish = (values: SupplierFormValues) => {
    setSubmitError(null);
    mutation.mutate({
      code: values.code.trim().toUpperCase(),
      name: values.name.trim(),
      phone: toNullableTrimmed(values.phone),
      email: toNullableTrimmed(values.email),
      address: toNullableTrimmed(values.address),
      taxCode: toNullableTrimmed(values.taxCode),
      note: toNullableTrimmed(values.note),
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
          message={isEditing ? 'Cập nhật nhà cung cấp thất bại' : 'Tạo nhà cung cấp thất bại'}
          description={submitError}
        />
      ) : null}

      <Form<SupplierFormValues>
        form={form}
        layout="vertical"
        validateTrigger={['onBlur', 'onSubmit']}
        initialValues={{
          code: supplier?.code ?? '',
          name: supplier?.name ?? '',
          phone: supplier?.phone ?? '',
          email: supplier?.email ?? '',
          address: supplier?.address ?? '',
          taxCode: supplier?.taxCode ?? '',
          note: supplier?.note ?? '',
        }}
        onFinish={handleFinish}
      >
        <Row gutter={12}>
          <Col xs={24} sm={10}>
            <Form.Item
              name="code"
              label="Mã nhà cung cấp"
              rules={[
                { required: true, whitespace: true, message: 'Mã nhà cung cấp không được để trống' },
                { max: 50, message: 'Mã nhà cung cấp tối đa 50 ký tự' },
              ]}
            >
              <Input placeholder="VD: NCC-PEPSI-HN" className="font-mono-code uppercase" />
            </Form.Item>
          </Col>
          <Col xs={24} sm={14}>
            <Form.Item
              name="taxCode"
              label="Mã số thuế"
              rules={[{ max: 30, message: 'Mã số thuế tối đa 30 ký tự' }]}
            >
              <Input placeholder="VD: 0300816663" className="font-mono-code" />
            </Form.Item>
          </Col>
        </Row>

        <Form.Item
          name="name"
          label="Tên nhà cung cấp"
          rules={[
            { required: true, whitespace: true, message: 'Tên nhà cung cấp không được để trống' },
            { max: 200, message: 'Tên nhà cung cấp tối đa 200 ký tự' },
          ]}
        >
          <Input placeholder="VD: Công ty TNHH Nước Giải Khát Suntory PepsiCo VN" />
        </Form.Item>

        <Row gutter={12}>
          <Col xs={24} sm={12}>
            <Form.Item
              name="phone"
              label="Số điện thoại"
              rules={[{ max: 30, message: 'Số điện thoại tối đa 30 ký tự' }]}
            >
              <Input placeholder="VD: 02838219437" />
            </Form.Item>
          </Col>
          <Col xs={24} sm={12}>
            <Form.Item
              name="email"
              label="Email"
              rules={[
                { type: 'email', message: 'Email không đúng định dạng' },
                { max: 150, message: 'Email tối đa 150 ký tự' },
              ]}
            >
              <Input placeholder="orders@supplier.vn" />
            </Form.Item>
          </Col>
        </Row>

        <Form.Item name="address" label="Địa chỉ">
          <Input placeholder="Số nhà, đường, quận/huyện, tỉnh/thành phố" />
        </Form.Item>

        <Form.Item name="note" label="Ghi chú">
          <Input.TextArea rows={2} placeholder="Lịch giao hàng, điều khoản thanh toán..." />
        </Form.Item>

        <div className="mt-5 flex justify-end gap-2">
          <Button onClick={onCancel} disabled={mutation.isPending}>
            Hủy
          </Button>
          <Button type="primary" htmlType="submit" loading={mutation.isPending}>
            {isEditing ? 'Lưu thay đổi' : 'Tạo nhà cung cấp'}
          </Button>
        </div>
      </Form>
    </>
  );
}

export function SupplierFormModal({ open, supplier, onCancel, onSaved }: SupplierFormModalProps) {
  return (
    <Modal
      title={supplier ? `Chỉnh sửa nhà cung cấp • ${supplier.code}` : 'Thêm nhà cung cấp mới'}
      open={open}
      onCancel={onCancel}
      footer={null}
      width={620}
      maskClosable={false}
    >
      {open ? <SupplierFormContent supplier={supplier} onCancel={onCancel} onSaved={onSaved} /> : null}
    </Modal>
  );
}
