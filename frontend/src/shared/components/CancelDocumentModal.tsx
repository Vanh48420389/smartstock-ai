import { Alert, Button, Form, Input, Modal } from 'antd';
import { formatShortfallItem, parseInsufficientStockError } from '@/features/issues/issueErrors';
import { extractErrorMessage } from '@/shared/utils/format';

interface CancelFormValues {
  cancelReason?: string;
}

export interface CancelDocumentModalProps {
  open: boolean;
  title: string;
  documentCode: string;
  warningText?: string;
  requireReason: boolean;
  loading: boolean;
  error: unknown;
  onCancel: () => void;
  onConfirm: (cancelReason: string | null) => void;
}

function CancelDocumentFormContent({
  documentCode,
  warningText,
  requireReason,
  loading,
  error,
  onCancel,
  onConfirm,
}: Omit<CancelDocumentModalProps, 'open' | 'title'>) {
  const [form] = Form.useForm<CancelFormValues>();
  const shortfallBreakdown = parseInsufficientStockError(error);

  const handleFinish = (values: CancelFormValues) => {
    const trimmed = values.cancelReason?.trim();
    onConfirm(trimmed && trimmed.length > 0 ? trimmed : null);
  };

  return (
    <>
      {warningText ? (
        <Alert type="warning" showIcon className="mb-4" message={warningText} />
      ) : null}

      {shortfallBreakdown ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message={shortfallBreakdown.summaryMessage}
          description={
            shortfallBreakdown.shortfalls.length > 0 ? (
              <ul className="m-0 list-disc pl-4 text-xs">
                {shortfallBreakdown.shortfalls.map((item, idx) => (
                  <li key={`${item.sku}-${idx}`}>{formatShortfallItem(item)}</li>
                ))}
              </ul>
            ) : undefined
          }
        />
      ) : error ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message="Không thể hủy chứng từ"
          description={extractErrorMessage(error)}
        />
      ) : null}

      <Form<CancelFormValues>
        form={form}
        layout="vertical"
        initialValues={{ cancelReason: '' }}
        onFinish={handleFinish}
      >
        <div className="mb-3 text-sm text-slate-600">
          Chứng từ: <span className="font-mono-code font-semibold text-slate-900">{documentCode}</span>
        </div>

        <Form.Item
          name="cancelReason"
          label={requireReason ? 'Lý do hủy phiếu' : 'Lý do hủy phiếu (tùy chọn)'}
          rules={
            requireReason
              ? [
                  { required: true, whitespace: true, message: 'Vui lòng nhập lý do hủy phiếu đã xác nhận' },
                  { max: 1000, message: 'Lý do hủy tối đa 1000 ký tự' },
                ]
              : [{ max: 1000, message: 'Lý do hủy tối đa 1000 ký tự' }]
          }
        >
          <Input.TextArea
            rows={3}
            placeholder="Nhập lý do hủy chứng từ (tối đa 1000 ký tự)..."
            maxLength={1000}
            showCount
          />
        </Form.Item>

        <div className="mt-5 flex justify-end gap-2">
          <Button onClick={onCancel} disabled={loading}>
            Đóng
          </Button>
          <Button type="primary" danger htmlType="submit" loading={loading}>
            Xác nhận hủy phiếu
          </Button>
        </div>
      </Form>
    </>
  );
}

export function CancelDocumentModal({
  open,
  title,
  documentCode,
  warningText,
  requireReason,
  loading,
  error,
  onCancel,
  onConfirm,
}: CancelDocumentModalProps) {
  return (
    <Modal
      title={title}
      open={open}
      onCancel={onCancel}
      footer={null}
      maskClosable={!loading}
      closable={!loading}
    >
      {open ? (
        <CancelDocumentFormContent
          documentCode={documentCode}
          warningText={warningText}
          requireReason={requireReason}
          loading={loading}
          error={error}
          onCancel={onCancel}
          onConfirm={onConfirm}
        />
      ) : null}
    </Modal>
  );
}
