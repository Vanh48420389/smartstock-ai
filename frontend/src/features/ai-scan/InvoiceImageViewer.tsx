import { useEffect, useState } from 'react';
import {
  ReloadOutlined,
  RotateLeftOutlined,
  RotateRightOutlined,
  ZoomInOutlined,
} from '@ant-design/icons';
import { Alert, Button, Image, Space, Spin, Tooltip } from 'antd';
import { aiScanApi } from '@/features/ai-scan/aiScanApi';
import { extractErrorMessage } from '@/shared/utils/format';

export interface InvoiceImageViewerProps {
  imageUrl: string;
  alt?: string;
}

export function InvoiceImageViewer({
  imageUrl,
  alt = 'Ảnh hóa đơn gốc',
}: InvoiceImageViewerProps) {
  const [objectUrl, setObjectUrl] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [rotation, setRotation] = useState(0);
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    let createdUrl: string | null = null;

    setIsLoading(true);
    setErrorMessage(null);
    setObjectUrl(null);
    setRotation(0);

    aiScanApi
      .fetchScanImageBlob(imageUrl, controller.signal)
      .then((blob) => {
        if (controller.signal.aborted) {
          return;
        }
        createdUrl = URL.createObjectURL(blob);
        setObjectUrl(createdUrl);
        setIsLoading(false);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) {
          return;
        }
        setErrorMessage(
          extractErrorMessage(error, 'Không thể tải ảnh hóa đơn gốc từ máy chủ.')
        );
        setIsLoading(false);
      });

    return () => {
      controller.abort();
      if (createdUrl) {
        URL.revokeObjectURL(createdUrl);
      }
    };
  }, [imageUrl, reloadNonce]);

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-xs font-medium text-slate-600">
          Nhấn vào ảnh để phóng to / xoay toàn màn hình
        </span>
        <Space size={4}>
          <Tooltip title="Xoay trái 90°">
            <Button
              size="small"
              icon={<RotateLeftOutlined />}
              disabled={!objectUrl}
              onClick={() => setRotation((prev) => prev - 90)}
              aria-label="Xoay trái"
            />
          </Tooltip>
          <Tooltip title="Xoay phải 90°">
            <Button
              size="small"
              icon={<RotateRightOutlined />}
              disabled={!objectUrl}
              onClick={() => setRotation((prev) => prev + 90)}
              aria-label="Xoay phải"
            />
          </Tooltip>
          {rotation !== 0 ? (
            <Button size="small" onClick={() => setRotation(0)}>
              Đặt lại
            </Button>
          ) : null}
        </Space>
      </div>

      <div className="flex min-h-[340px] max-h-[600px] items-center justify-center overflow-auto rounded-lg border border-slate-200 bg-slate-100 p-3">
        {isLoading ? (
          <div className="flex flex-col items-center gap-2 py-16 text-slate-500">
            <Spin />
            <span className="text-xs">Đang tải ảnh hóa đơn gốc...</span>
          </div>
        ) : errorMessage ? (
          <div className="w-full max-w-sm space-y-3 py-8 text-center">
            <Alert
              type="error"
              showIcon
              message="Lỗi tải ảnh hóa đơn"
              description={errorMessage}
            />
            <Button
              size="small"
              icon={<ReloadOutlined />}
              onClick={() => setReloadNonce((n) => n + 1)}
            >
              Thử tải lại
            </Button>
          </div>
        ) : objectUrl ? (
          <div
            className="flex items-center justify-center transition-transform duration-200"
            style={{ transform: `rotate(${rotation}deg)` }}
          >
            <Image
              src={objectUrl}
              alt={alt}
              className="max-h-[540px] w-auto rounded object-contain shadow-xs"
              preview={{
                mask: (
                  <span className="inline-flex items-center gap-1.5 text-xs font-medium">
                    <ZoomInOutlined />
                    Phóng to &amp; Kiểm tra
                  </span>
                ),
              }}
            />
          </div>
        ) : null}
      </div>
    </div>
  );
}
