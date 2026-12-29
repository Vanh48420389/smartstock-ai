import { useEffect, useState } from 'react';
import {
  CloseCircleOutlined,
  CloudUploadOutlined,
  FileImageOutlined,
  ScanOutlined,
} from '@ant-design/icons';
import { Alert, Button, Card, Input, Spin, Tag, Typography, Upload } from 'antd';
import type { UploadProps } from 'antd';
import {
  ALLOWED_INVOICE_MIME_TYPES,
  classifyScanError,
  validateInvoiceFile,
} from '@/features/ai-scan/aiScanHelpers';
import { extractErrorMessage } from '@/shared/utils/format';

export interface ScanUploadDropzoneProps {
  isScanning: boolean;
  scanError: unknown;
  onClearError: () => void;
  onSubmitScan: (file: File, note: string) => void;
}

function formatFileSize(bytes: number): string {
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KB`;
  }
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function ScanUploadDropzone({
  isScanning,
  scanError,
  onClearError,
  onSubmitScan,
}: ScanUploadDropzoneProps) {
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [note, setNote] = useState('');

  useEffect(() => {
    if (!selectedFile) {
      setPreviewUrl(null);
      return;
    }
    const objectUrl = URL.createObjectURL(selectedFile);
    setPreviewUrl(objectUrl);
    return () => {
      URL.revokeObjectURL(objectUrl);
    };
  }, [selectedFile]);

  const beforeUpload: UploadProps['beforeUpload'] = (file) => {
    onClearError();
    const validation = validateInvoiceFile(file);
    if (!validation.valid) {
      setFileError(validation.error ?? 'Tệp ảnh không hợp lệ.');
      setSelectedFile(null);
      return Upload.LIST_IGNORE;
    }
    setFileError(null);
    setSelectedFile(file);
    return false;
  };

  const handleRemoveFile = () => {
    setSelectedFile(null);
    setFileError(null);
    onClearError();
  };

  const handleScanClick = () => {
    if (!selectedFile || isScanning) {
      return;
    }
    onSubmitScan(selectedFile, note);
  };

  const errorMeta = scanError ? classifyScanError(scanError) : null;
  const errorDetail = scanError
    ? extractErrorMessage(scanError, 'Không thể trích xuất hóa đơn. Vui lòng thử lại.')
    : null;

  return (
    <Card className="border-slate-200 shadow-xs">
      <div className="mx-auto max-w-3xl space-y-5">
        <div className="space-y-1">
          <Typography.Title level={5} className="!m-0 text-slate-900">
            Tải ảnh hóa đơn nhập hàng để AI trích xuất
          </Typography.Title>
          <Typography.Text className="text-sm text-slate-500">
            AI chỉ tạo <strong>bản nháp đối chiếu</strong> trong chế độ Split-View — tồn kho tuyệt đối
            không tự động thay đổi cho đến khi bạn kiểm tra và nhấn Xác nhận nhập kho.
          </Typography.Text>
        </div>

        {fileError ? (
          <Alert
            role="alert"
            type="error"
            showIcon
            closable
            onClose={() => setFileError(null)}
            message="Tệp ảnh không hợp lệ"
            description={fileError}
          />
        ) : null}

        {errorMeta && errorDetail ? (
          <Alert
            role="alert"
            type={errorMeta.alertType}
            showIcon
            closable
            onClose={onClearError}
            message={
              <div className="flex flex-wrap items-center gap-2">
                <span>{errorMeta.title}</span>
                {errorMeta.code ? (
                  <Tag className="!m-0 font-mono-code text-[11px]">{errorMeta.code}</Tag>
                ) : null}
              </div>
            }
            description={
              <div className="space-y-1">
                <div>{errorDetail}</div>
                {errorMeta.code === 'AI_INVALID_DOCUMENT' ? (
                  <div className="text-xs text-slate-600">
                    Mẹo: Chụp thẳng hóa đơn dưới đủ ánh sáng, tránh bị mất góc, lóa flash hoặc mờ chữ.
                  </div>
                ) : null}
              </div>
            }
          />
        ) : null}

        {isScanning ? (
          <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-brand-accent/60 bg-teal-50/40 px-6 py-14 text-center">
            <Spin size="large" />
            <div className="mt-4 text-base font-semibold text-slate-900">
              Gemini Vision đang đọc hóa đơn &amp; đối khớp sản phẩm...
            </div>
            <div className="mt-1 text-sm text-slate-600">
              Hệ thống đang trích xuất nhà cung cấp, dòng hàng, kiểm tra số học và tìm SKU tương ứng.
            </div>
            <div className="mt-2 text-xs text-slate-500">
              Thời gian xử lý thông thường khoảng 3–15 giây tùy độ phân giải ảnh.
            </div>
          </div>
        ) : (
          <>
            <Upload.Dragger
              name="file"
              multiple={false}
              maxCount={1}
              showUploadList={false}
              accept={ALLOWED_INVOICE_MIME_TYPES.join(',')}
              beforeUpload={beforeUpload}
              disabled={isScanning}
              className="!rounded-xl !border-slate-300 !bg-slate-50/60 hover:!border-brand-accent"
            >
              <div className="py-5">
                <p className="ant-upload-drag-icon !mb-3">
                  <CloudUploadOutlined className="!text-brand-navy" />
                </p>
                <p className="ant-upload-text !text-base !font-medium !text-slate-900">
                  Kéo thả ảnh hóa đơn vào đây hoặc nhấn để chọn tệp
                </p>
                <p className="ant-upload-hint !text-xs !text-slate-500">
                  Hỗ trợ JPEG (.jpg/.jpeg), PNG (.png), WEBP (.webp) • Tối đa 10MB • Kiểm tra cả định
                  dạng thực tế (magic bytes) trên máy chủ.
                </p>
              </div>
            </Upload.Dragger>

            {selectedFile ? (
              <div className="flex flex-col gap-3 rounded-lg border border-slate-200 bg-white p-3 sm:flex-row sm:items-center sm:justify-between">
                <div className="flex min-w-0 items-center gap-3">
                  {previewUrl ? (
                    <img
                      src={previewUrl}
                      alt={selectedFile.name}
                      className="h-14 w-14 shrink-0 rounded-md border border-slate-200 object-cover"
                    />
                  ) : (
                    <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-md border border-slate-200 bg-slate-100 text-slate-400">
                      <FileImageOutlined className="text-xl" />
                    </div>
                  )}
                  <div className="min-w-0">
                    <div className="truncate text-sm font-medium text-slate-900">
                      {selectedFile.name}
                    </div>
                    <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-500">
                      <span className="tabular-nums">{formatFileSize(selectedFile.size)}</span>
                      <Tag color="cyan" className="!m-0 text-[11px]">
                        {selectedFile.type}
                      </Tag>
                    </div>
                  </div>
                </div>
                <Button
                  type="text"
                  danger
                  icon={<CloseCircleOutlined />}
                  onClick={handleRemoveFile}
                >
                  Bỏ chọn
                </Button>
              </div>
            ) : null}

            <div>
              <label
                htmlFor="ai-scan-note"
                className="mb-1.5 block text-sm font-medium text-slate-700"
              >
                Ghi chú ngữ cảnh cho AI (tùy chọn)
              </label>
              <Input.TextArea
                id="ai-scan-note"
                rows={2}
                maxLength={500}
                value={note}
                onChange={(e) => setNote(e.target.value)}
                placeholder="VD: Hóa đơn nhập nước giải khát đợt đầu tuần, chữ viết tay ở dòng cuối..."
              />
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
              <div className="text-xs text-slate-500">
                Bước tiếp theo: Đối chiếu ảnh gốc với bảng nháp trích xuất (Split-View).
              </div>
              <Button
                type="primary"
                size="large"
                icon={<ScanOutlined />}
                disabled={!selectedFile}
                loading={isScanning}
                onClick={handleScanClick}
              >
                Quét &amp; Trích xuất bằng AI
              </Button>
            </div>
          </>
        )}
      </div>
    </Card>
  );
}
