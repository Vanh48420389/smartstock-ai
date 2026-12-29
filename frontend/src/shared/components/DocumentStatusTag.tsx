import { Tag } from 'antd';

export type DocumentStatus = 'DRAFT' | 'CONFIRMED' | 'CANCELLED';
export type ReceiptSource = 'MANUAL' | 'AI_SCAN';
export type IssueType = 'SALE' | 'INTERNAL_USE' | 'DAMAGED' | 'RETURN_TO_SUPPLIER';
export type MovementType =
  | 'IN_RECEIPT'
  | 'OUT_ISSUE'
  | 'ADJUSTMENT_IN'
  | 'ADJUSTMENT_OUT'
  | 'CANCEL_RECEIPT'
  | 'CANCEL_ISSUE';
export type ReferenceType = 'STOCK_RECEIPT' | 'STOCK_ISSUE' | 'MANUAL_ADJUSTMENT';

export const DOCUMENT_STATUS_META: Record<DocumentStatus, { label: string; color: string }> = {
  DRAFT: { label: 'Nháp (DRAFT)', color: 'gold' },
  CONFIRMED: { label: 'Đã xác nhận', color: 'success' },
  CANCELLED: { label: 'Đã hủy', color: 'default' },
};

export const RECEIPT_SOURCE_META: Record<ReceiptSource, { label: string; color: string }> = {
  MANUAL: { label: 'Nhập tay', color: 'geekblue' },
  AI_SCAN: { label: 'AI Vision', color: 'cyan' },
};

export const ISSUE_TYPE_META: Record<IssueType, { label: string; color: string }> = {
  SALE: { label: 'Bán hàng', color: 'blue' },
  INTERNAL_USE: { label: 'Xuất nội bộ', color: 'purple' },
  DAMAGED: { label: 'Hư hỏng / Hủy', color: 'volcano' },
  RETURN_TO_SUPPLIER: { label: 'Trả hàng NCC', color: 'orange' },
};

export const MOVEMENT_TYPE_META: Record<MovementType, { label: string; color: string }> = {
  IN_RECEIPT: { label: 'Nhập kho', color: 'success' },
  OUT_ISSUE: { label: 'Xuất kho', color: 'error' },
  CANCEL_RECEIPT: { label: 'Hủy phiếu nhập', color: 'orange' },
  CANCEL_ISSUE: { label: 'Hủy phiếu xuất', color: 'cyan' },
  ADJUSTMENT_IN: { label: 'Điều chỉnh tăng', color: 'green' },
  ADJUSTMENT_OUT: { label: 'Điều chỉnh giảm', color: 'volcano' },
};

export const REFERENCE_TYPE_LABELS: Record<ReferenceType, string> = {
  STOCK_RECEIPT: 'Phiếu nhập kho',
  STOCK_ISSUE: 'Phiếu xuất kho',
  MANUAL_ADJUSTMENT: 'Điều chỉnh kiểm kê',
};

export function DocumentStatusTag({ status }: { status: DocumentStatus }) {
  const meta = DOCUMENT_STATUS_META[status];
  return (
    <Tag color={meta.color} className="!m-0 font-medium">
      {meta.label}
    </Tag>
  );
}

export function ReceiptSourceTag({ source }: { source: ReceiptSource }) {
  const meta = RECEIPT_SOURCE_META[source];
  return (
    <Tag color={meta.color} className="!m-0">
      {meta.label}
    </Tag>
  );
}

export function IssueTypeTag({ issueType }: { issueType: IssueType }) {
  const meta = ISSUE_TYPE_META[issueType];
  return (
    <Tag color={meta.color} className="!m-0">
      {meta.label}
    </Tag>
  );
}

export function MovementTypeTag({ movementType }: { movementType: MovementType }) {
  const meta = MOVEMENT_TYPE_META[movementType];
  return (
    <Tag color={meta.color} className="!m-0">
      {meta.label}
    </Tag>
  );
}
