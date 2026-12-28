import { useState } from 'react';
import { CheckCircleOutlined, CloseCircleOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Checkbox,
  Descriptions,
  Divider,
  Drawer,
  Modal,
  Space,
  Spin,
  Table,
  Tag,
  Tooltip,
} from 'antd';
import type { TableProps } from 'antd';
import { useAuthStore } from '@/app/authStore';
import {
  canCancelReceipt,
  invalidateReceiptRelatedQueries,
  receiptApi,
  type ReceiptItemResponse,
  type ReceiptResponse,
} from '@/features/receipts/receiptApi';
import { CancelDocumentModal } from '@/shared/components/CancelDocumentModal';
import { DocumentStatusTag, ReceiptSourceTag } from '@/shared/components/DocumentStatusTag';
import { extractErrorMessage, formatDate, formatDateTime, formatNumber, formatVnd } from '@/shared/utils/format';

export interface ConfirmReceiptModalProps {
  receipt: ReceiptResponse | null;
  open: boolean;
  onCancel: () => void;
  onConfirmed?: (receipt: ReceiptResponse) => void;
}

function ConfirmReceiptModalBody({
  receipt,
  onCancel,
  onConfirmed,
}: {
  receipt: ReceiptResponse;
  onCancel: () => void;
  onConfirmed?: (receipt: ReceiptResponse) => void;
}) {
  const [updateImportPrice, setUpdateImportPrice] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const isAdmin = useAuthStore((state) => state.isAdmin);

  const confirmMutation = useMutation({
    mutationFn: () =>
      receiptApi.confirmReceipt(receipt.id, {
        updateProductImportPrice: isAdmin ? updateImportPrice : false,
      }),
    onSuccess: (confirmed) => {
      setSubmitError(null);
      message.success(`Đã xác nhận phiếu nhập ${confirmed.receiptCode} và cập nhật tồn kho`);
      invalidateReceiptRelatedQueries(queryClient, confirmed.id);
      onConfirmed?.(confirmed);
      onCancel();
    },
    onError: (error) => {
      setSubmitError(extractErrorMessage(error, 'Không thể xác nhận phiếu nhập kho'));
    },
  });

  return (
    <div className="space-y-4">
      {submitError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          message="Xác nhận thất bại"
          description={submitError}
        />
      ) : null}

      <div className="rounded-lg border border-slate-200 bg-slate-50 p-3.5 text-sm text-slate-700">
        <div>
          Phiếu nhập:{' '}
          <span className="font-mono-code font-semibold text-slate-900">{receipt.receiptCode}</span>
        </div>
        <div className="mt-1">
          Nhà cung cấp: <span className="font-medium text-slate-900">{receipt.supplierName}</span>
        </div>
        <div className="mt-1 flex items-center justify-between">
          <span>Số mặt hàng: {receipt.items.length}</span>
          <span className="tabular-nums font-semibold text-brand-navy">
            {formatVnd(receipt.totalAmount)}
          </span>
        </div>
      </div>

      <Tooltip title={!isAdmin ? 'Chỉ ADMIN mới được cập nhật giá nhập' : undefined}>
        <span className="inline-block">
          <Checkbox
            checked={isAdmin ? updateImportPrice : false}
            disabled={!isAdmin}
            onChange={(e) => setUpdateImportPrice(e.target.checked)}
          >
            <span className={`text-sm ${isAdmin ? 'text-slate-700' : 'text-slate-400'}`}>
              Cập nhật giá nhập mới trên phiếu vào danh mục sản phẩm
            </span>
          </Checkbox>
        </span>
      </Tooltip>

      <div className="flex justify-end gap-2 pt-2">
        <Button onClick={onCancel} disabled={confirmMutation.isPending}>
          Hủy
        </Button>
        <Button
          type="primary"
          icon={<CheckCircleOutlined />}
          loading={confirmMutation.isPending}
          onClick={() => confirmMutation.mutate()}
        >
          Xác nhận nhập kho
        </Button>
      </div>
    </div>
  );
}

export function ConfirmReceiptModal({
  receipt,
  open,
  onCancel,
  onConfirmed,
}: ConfirmReceiptModalProps) {
  return (
    <Modal
      title="Xác nhận phiếu nhập kho"
      open={open}
      onCancel={onCancel}
      footer={null}
      width={500}
      maskClosable={false}
    >
      {open && receipt ? (
        <ConfirmReceiptModalBody receipt={receipt} onCancel={onCancel} onConfirmed={onConfirmed} />
      ) : null}
    </Modal>
  );
}

export interface ReceiptDetailDrawerProps {
  receiptId: number | null;
  open: boolean;
  onClose: () => void;
}

export function ReceiptDetailDrawer({ receiptId, open, onClose }: ReceiptDetailDrawerProps) {
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);
  const [cancelError, setCancelError] = useState<unknown>(null);

  const isAdmin = useAuthStore((state) => state.isAdmin);
  const user = useAuthStore((state) => state.user);
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  const detailQuery = useQuery({
    queryKey: ['stock-receipt', receiptId],
    queryFn: () => receiptApi.getReceipt(receiptId!),
    enabled: open && receiptId !== null,
  });

  const cancelMutation = useMutation({
    mutationFn: ({ id, cancelReason }: { id: number; cancelReason: string | null }) =>
      receiptApi.cancelReceipt(id, { cancelReason }),
    onSuccess: (cancelled) => {
      setCancelError(null);
      setCancelOpen(false);
      message.success(`Đã hủy phiếu nhập ${cancelled.receiptCode}`);
      invalidateReceiptRelatedQueries(queryClient, cancelled.id);
    },
    onError: (error) => {
      setCancelError(error);
    },
  });

  const receipt = detailQuery.data;
  const allowCancel = receipt ? canCancelReceipt(receipt, isAdmin, user?.id) : false;

  const itemColumns: NonNullable<TableProps<ReceiptItemResponse>['columns']> = [
    {
      title: 'Sản phẩm',
      dataIndex: 'productName',
      key: 'productName',
      render: (name: string, item) => (
        <div>
          <div className="font-mono-code text-xs font-semibold text-brand-navy">{item.sku}</div>
          <div className="font-medium text-slate-900">{name}</div>
          {item.rawExtractedName ? (
            <div className="mt-0.5 text-[11px] text-slate-500">
              Tên trên HĐ: {item.rawExtractedName}
            </div>
          ) : null}
          {item.note ? <div className="mt-0.5 text-xs text-slate-500">{item.note}</div> : null}
        </div>
      ),
    },
    {
      title: 'ĐVT',
      dataIndex: 'unit',
      key: 'unit',
      width: 75,
    },
    {
      title: 'SL',
      dataIndex: 'quantity',
      key: 'quantity',
      align: 'right',
      width: 85,
      render: (qty: number) => (
        <span className="tabular-nums font-semibold text-slate-900">{formatNumber(qty)}</span>
      ),
    },
    {
      title: 'Đơn giá',
      dataIndex: 'unitPrice',
      key: 'unitPrice',
      align: 'right',
      width: 130,
      render: (price: number) => (
        <span className="tabular-nums text-slate-700">{formatVnd(price)}</span>
      ),
    },
    {
      title: 'Thành tiền',
      dataIndex: 'lineTotal',
      key: 'lineTotal',
      align: 'right',
      width: 145,
      render: (total: number) => (
        <span className="tabular-nums font-semibold text-slate-900">{formatVnd(total)}</span>
      ),
    },
  ];

  return (
    <>
      <Drawer
        title={
          receipt ? (
            <div className="flex flex-wrap items-center gap-2">
              <span>Chi tiết phiếu nhập</span>
              <span className="font-mono-code text-brand-navy">{receipt.receiptCode}</span>
              <DocumentStatusTag status={receipt.status} />
            </div>
          ) : (
            'Chi tiết phiếu nhập kho'
          )
        }
        open={open}
        onClose={onClose}
        width={760}
        extra={
          receipt ? (
            <Space>
              {receipt.status === 'DRAFT' ? (
                <Button
                  type="primary"
                  icon={<CheckCircleOutlined />}
                  onClick={() => setConfirmOpen(true)}
                >
                  Xác nhận nhập
                </Button>
              ) : null}
              {allowCancel ? (
                <Button
                  danger
                  icon={<CloseCircleOutlined />}
                  onClick={() => {
                    setCancelError(null);
                    setCancelOpen(true);
                  }}
                >
                  Hủy phiếu
                </Button>
              ) : null}
            </Space>
          ) : null
        }
      >
        {detailQuery.isLoading ? (
          <div className="flex items-center justify-center py-16">
            <Spin size="large" />
          </div>
        ) : detailQuery.isError ? (
          <Alert
            type="error"
            showIcon
            message="Không thể tải chi tiết phiếu nhập"
            description={extractErrorMessage(detailQuery.error)}
          />
        ) : receipt ? (
          <div className="space-y-5">
            <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }}>
              <Descriptions.Item label="Mã phiếu">
                <span className="font-mono-code font-semibold">{receipt.receiptCode}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Nguồn tạo">
                <Space size={6}>
                  <ReceiptSourceTag source={receipt.source} />
                  {receipt.aiScanLogId ? (
                    <Tag className="!m-0 font-mono-code text-xs">Scan #{receipt.aiScanLogId}</Tag>
                  ) : null}
                </Space>
              </Descriptions.Item>
              <Descriptions.Item label="Nhà cung cấp" span={2}>
                <span className="font-mono-code mr-1.5 font-medium text-brand-navy">
                  {receipt.supplierCode}
                </span>
                <span>{receipt.supplierName}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Số hóa đơn">
                {receipt.invoiceNumber ? (
                  <span className="font-mono-code">{receipt.invoiceNumber}</span>
                ) : (
                  <span className="text-slate-400">—</span>
                )}
              </Descriptions.Item>
              <Descriptions.Item label="Ngày nhập">
                <span className="tabular-nums">{formatDate(receipt.receiptDate)}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Người tạo">
                {receipt.createdBy ?? '—'}
              </Descriptions.Item>
              <Descriptions.Item label="Thời gian tạo">
                <span className="tabular-nums">{formatDateTime(receipt.createdAt)}</span>
              </Descriptions.Item>
              {receipt.confirmedAt ? (
                <>
                  <Descriptions.Item label="Người xác nhận">
                    {receipt.confirmedBy ?? '—'}
                  </Descriptions.Item>
                  <Descriptions.Item label="Xác nhận lúc">
                    <span className="tabular-nums">{formatDateTime(receipt.confirmedAt)}</span>
                  </Descriptions.Item>
                </>
              ) : null}
              {receipt.cancelledAt ? (
                <>
                  <Descriptions.Item label="Người hủy">
                    {receipt.cancelledBy ?? '—'}
                  </Descriptions.Item>
                  <Descriptions.Item label="Thời gian hủy">
                    <span className="tabular-nums">{formatDateTime(receipt.cancelledAt)}</span>
                  </Descriptions.Item>
                  <Descriptions.Item label="Lý do hủy" span={2}>
                    {receipt.cancelReason ?? <span className="text-slate-400">Không ghi chú</span>}
                  </Descriptions.Item>
                </>
              ) : null}
              <Descriptions.Item label="Ghi chú" span={2}>
                {receipt.note ?? <span className="text-slate-400">—</span>}
              </Descriptions.Item>
            </Descriptions>

            <Divider className="!my-2" />

            <div>
              <div className="mb-2 flex items-center justify-between">
                <span className="text-sm font-semibold text-slate-800">
                  Danh sách mặt hàng ({receipt.items.length})
                </span>
                <span className="text-sm text-slate-600">
                  Tổng tiền:{' '}
                  <strong className="tabular-nums text-base text-brand-navy">
                    {formatVnd(receipt.totalAmount)}
                  </strong>
                </span>
              </div>

              <Table<ReceiptItemResponse>
                rowKey="id"
                columns={itemColumns}
                dataSource={receipt.items}
                pagination={false}
                size="small"
                scroll={{ x: 560 }}
              />
            </div>
          </div>
        ) : null}
      </Drawer>

      <ConfirmReceiptModal
        receipt={receipt ?? null}
        open={confirmOpen}
        onCancel={() => setConfirmOpen(false)}
      />

      <CancelDocumentModal
        open={cancelOpen}
        title="Hủy phiếu nhập kho"
        documentCode={receipt?.receiptCode ?? ''}
        warningText={
          receipt?.status === 'CONFIRMED'
            ? 'Phiếu nhập đã xác nhận. Khi hủy, hệ thống sẽ tạo bút toán đảo trừ tồn kho tương ứng (từ chối nếu tồn hiện tại không đủ).'
            : 'Phiếu nháp sẽ chuyển sang trạng thái Đã hủy và không thể xác nhận lại.'
        }
        requireReason={receipt?.status === 'CONFIRMED'}
        loading={cancelMutation.isPending}
        error={cancelError}
        onCancel={() => {
          setCancelError(null);
          setCancelOpen(false);
        }}
        onConfirm={(cancelReason) => {
          if (receipt) {
            cancelMutation.mutate({ id: receipt.id, cancelReason });
          }
        }}
      />
    </>
  );
}
