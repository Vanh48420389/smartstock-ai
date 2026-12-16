import { useState } from 'react';
import { CloseCircleOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Descriptions,
  Divider,
  Drawer,
  Spin,
  Table,
} from 'antd';
import type { TableProps } from 'antd';
import { useAuthStore } from '@/app/authStore';
import {
  invalidateIssueRelatedQueries,
  issueApi,
  type IssueItemResponse,
} from '@/features/issues/issueApi';
import { CancelDocumentModal } from '@/shared/components/CancelDocumentModal';
import { DocumentStatusTag, IssueTypeTag } from '@/shared/components/DocumentStatusTag';
import { extractErrorMessage, formatDate, formatDateTime, formatNumber, formatVnd } from '@/shared/utils/format';

export interface IssueDetailDrawerProps {
  issueId: number | null;
  open: boolean;
  onClose: () => void;
}

export function IssueDetailDrawer({ issueId, open, onClose }: IssueDetailDrawerProps) {
  const [cancelOpen, setCancelOpen] = useState(false);
  const [cancelError, setCancelError] = useState<unknown>(null);

  const isAdmin = useAuthStore((state) => state.isAdmin);
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  const detailQuery = useQuery({
    queryKey: ['stock-issue', issueId],
    queryFn: () => issueApi.getIssue(issueId!),
    enabled: open && issueId !== null,
  });

  const cancelMutation = useMutation({
    mutationFn: ({ id, cancelReason }: { id: number; cancelReason: string | null }) =>
      issueApi.cancelIssue(id, { cancelReason }),
    onSuccess: (cancelled) => {
      setCancelError(null);
      setCancelOpen(false);
      message.success(`Đã hủy phiếu xuất ${cancelled.issueCode} và hoàn tồn kho`);
      invalidateIssueRelatedQueries(queryClient, cancelled.id);
    },
    onError: (error) => {
      setCancelError(error);
    },
  });

  const issue = detailQuery.data;
  const allowCancel = Boolean(issue && isAdmin && issue.status === 'CONFIRMED');

  const itemColumns: NonNullable<TableProps<IssueItemResponse>['columns']> = [
    {
      title: 'Sản phẩm',
      dataIndex: 'productName',
      key: 'productName',
      render: (name: string, item) => (
        <div>
          <div className="font-mono-code text-xs font-semibold text-brand-navy">{item.sku}</div>
          <div className="font-medium text-slate-900">{name}</div>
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
          issue ? (
            <div className="flex flex-wrap items-center gap-2">
              <span>Chi tiết phiếu xuất</span>
              <span className="font-mono-code text-brand-navy">{issue.issueCode}</span>
              <DocumentStatusTag status={issue.status} />
            </div>
          ) : (
            'Chi tiết phiếu xuất kho'
          )
        }
        open={open}
        onClose={onClose}
        width={740}
        extra={
          allowCancel ? (
            <Button
              danger
              icon={<CloseCircleOutlined />}
              onClick={() => {
                setCancelError(null);
                setCancelOpen(true);
              }}
            >
              Hủy phiếu &amp; hoàn tồn
            </Button>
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
            message="Không thể tải chi tiết phiếu xuất"
            description={extractErrorMessage(detailQuery.error)}
          />
        ) : issue ? (
          <div className="space-y-5">
            <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }}>
              <Descriptions.Item label="Mã phiếu">
                <span className="font-mono-code font-semibold">{issue.issueCode}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Loại xuất kho">
                <IssueTypeTag issueType={issue.issueType} />
              </Descriptions.Item>
              <Descriptions.Item label="Khách hàng / Đối tượng">
                {issue.customerName ?? <span className="text-slate-400">Khách lẻ / Không ghi</span>}
              </Descriptions.Item>
              <Descriptions.Item label="Số điện thoại">
                {issue.customerPhone ? (
                  <span className="tabular-nums">{issue.customerPhone}</span>
                ) : (
                  <span className="text-slate-400">—</span>
                )}
              </Descriptions.Item>
              <Descriptions.Item label="Ngày xuất">
                <span className="tabular-nums">{formatDate(issue.issueDate)}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Người lập phiếu">
                {issue.createdBy ?? '—'}
              </Descriptions.Item>
              <Descriptions.Item label="Người xác nhận">
                {issue.confirmedBy ?? '—'}
              </Descriptions.Item>
              <Descriptions.Item label="Xác nhận lúc">
                <span className="tabular-nums">{formatDateTime(issue.confirmedAt)}</span>
              </Descriptions.Item>
              {issue.cancelledAt ? (
                <>
                  <Descriptions.Item label="Người hủy">
                    {issue.cancelledBy ?? '—'}
                  </Descriptions.Item>
                  <Descriptions.Item label="Thời gian hủy">
                    <span className="tabular-nums">{formatDateTime(issue.cancelledAt)}</span>
                  </Descriptions.Item>
                  <Descriptions.Item label="Lý do hủy" span={2}>
                    {issue.cancelReason ?? <span className="text-slate-400">Không ghi chú</span>}
                  </Descriptions.Item>
                </>
              ) : null}
              <Descriptions.Item label="Ghi chú" span={2}>
                {issue.note ?? <span className="text-slate-400">—</span>}
              </Descriptions.Item>
            </Descriptions>

            <Divider className="!my-2" />

            <div>
              <div className="mb-2 flex items-center justify-between">
                <span className="text-sm font-semibold text-slate-800">
                  Danh sách mặt hàng ({issue.items.length})
                </span>
                <span className="text-sm text-slate-600">
                  Tổng tiền:{' '}
                  <strong className="tabular-nums text-base text-brand-navy">
                    {formatVnd(issue.totalAmount)}
                  </strong>
                </span>
              </div>

              <Table<IssueItemResponse>
                rowKey="id"
                columns={itemColumns}
                dataSource={issue.items}
                pagination={false}
                size="small"
                scroll={{ x: 540 }}
              />
            </div>
          </div>
        ) : null}
      </Drawer>

      <CancelDocumentModal
        open={cancelOpen}
        title="Hủy phiếu xuất kho & hoàn tồn"
        documentCode={issue?.issueCode ?? ''}
        warningText="Hủy phiếu xuất đã xác nhận sẽ tạo bút toán hoàn lại tồn kho tương ứng (CANCEL_ISSUE) trong sổ cái."
        requireReason
        loading={cancelMutation.isPending}
        error={cancelError}
        onCancel={() => {
          setCancelError(null);
          setCancelOpen(false);
        }}
        onConfirm={(cancelReason) => {
          if (issue) {
            cancelMutation.mutate({ id: issue.id, cancelReason });
          }
        }}
      />
    </>
  );
}
