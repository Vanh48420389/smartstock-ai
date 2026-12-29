import { useEffect, useMemo, useState } from 'react';
import {
  ArrowLeftOutlined,
  DeleteOutlined,
  ExclamationCircleOutlined,
  PlusOutlined,
  SaveOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Col,
  DatePicker,
  Form,
  Input,
  InputNumber,
  Row,
  Select,
  Table,
  Tag,
} from 'antd';
import type { TableProps } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useNavigate } from 'react-router-dom';
import {
  invalidateIssueRelatedQueries,
  issueApi,
  type IssueCreatePayload,
} from '@/features/issues/issueApi';
import {
  formatShortfallItem,
  parseInsufficientStockError,
  type InsufficientStockBreakdown,
} from '@/features/issues/issueErrors';
import { productApi, type ProductResponse } from '@/features/products/productApi';
import { ISSUE_TYPE_META, type IssueType } from '@/shared/components/DocumentStatusTag';
import { PageHeader } from '@/shared/components/PageHeader';
import { extractErrorMessage, formatNumber, formatVnd } from '@/shared/utils/format';
import {
  computeDocumentTotal,
  computeLineTotal,
} from '@/shared/utils/inventoryMath';

interface IssueLineDraft {
  rowKey: string;
  productId: number | null;
  quantity: number | null;
  unitPrice: number | null;
  note: string;
}

interface IssueHeaderFormValues {
  issueType: IssueType;
  customerName?: string;
  customerPhone?: string;
  issueDate?: Dayjs;
  note?: string;
}

const ISSUE_TYPE_OPTIONS = (Object.keys(ISSUE_TYPE_META) as IssueType[]).map((key) => ({
  value: key,
  label: ISSUE_TYPE_META[key].label,
}));

function createEmptyLine(index: number): IssueLineDraft {
  return {
    rowKey: `issue-line-${Date.now()}-${index}-${Math.random().toString(36).slice(2, 7)}`,
    productId: null,
    quantity: 1,
    unitPrice: 0,
    note: '',
  };
}

export function IssueCreatePage() {
  const [form] = Form.useForm<IssueHeaderFormValues>();
  const navigate = useNavigate();
  const { message } = App.useApp();
  const queryClient = useQueryClient();

  const [lines, setLines] = useState<IssueLineDraft[]>(() => [createEmptyLine(0)]);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [shortfallBreakdown, setShortfallBreakdown] = useState<InsufficientStockBreakdown | null>(
    null
  );
  const [lineValidationError, setLineValidationError] = useState<string | null>(null);

  const [productSearchInput, setProductSearchInput] = useState('');
  const [productKeyword, setProductKeyword] = useState('');
  const [selectedProductsMap, setSelectedProductsMap] = useState<Record<number, ProductResponse>>({});

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setProductKeyword(productSearchInput.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [productSearchInput]);

  const productsQuery = useQuery({
    queryKey: ['products', 'issue-picker', productKeyword],
    queryFn: () =>
      productApi.listProducts({
        keyword: productKeyword || undefined,
        includeInactive: false,
        size: 100,
        sort: 'name,asc',
      }),
    staleTime: 15_000,
  });

  // Always prefer fresh server product snapshots from productsQuery over cached picks
  const productById = useMemo(() => {
    const map = new Map<number, ProductResponse>();
    for (const prod of Object.values(selectedProductsMap)) {
      map.set(prod.id, prod);
    }
    for (const prod of productsQuery.data?.items ?? []) {
      map.set(prod.id, prod);
    }
    return map;
  }, [productsQuery.data?.items, selectedProductsMap]);

  const productOptions = useMemo(() => {
    const sourceItems = productKeyword
      ? (productsQuery.data?.items ?? [])
      : Array.from(productById.values());
    return sourceItems.map((prod) => ({
      value: prod.id,
      label: `${prod.sku} — ${prod.name}`,
    }));
  }, [productKeyword, productsQuery.data?.items, productById]);

  // Aggregate requested quantity per SKU across duplicate rows to match backend validation
  const requestedQtyByProduct = useMemo(() => {
    const totals = new Map<number, number>();
    for (const line of lines) {
      if (
        line.productId &&
        line.quantity !== null &&
        Number.isFinite(line.quantity) &&
        line.quantity > 0
      ) {
        totals.set(line.productId, (totals.get(line.productId) ?? 0) + line.quantity);
      }
    }
    return totals;
  }, [lines]);

  const clientOverStockCount = useMemo(() => {
    let count = 0;
    for (const [productId, totalRequested] of requestedQtyByProduct.entries()) {
      const prod = productById.get(productId);
      if (prod && totalRequested > prod.currentStock) {
        count++;
      }
    }
    return count;
  }, [requestedQtyByProduct, productById]);

  const serverShortfallProductIds = useMemo(() => {
    const ids = new Set<number>();
    if (!shortfallBreakdown) {
      return ids;
    }
    for (const item of shortfallBreakdown.shortfalls) {
      if (item.productId !== null) {
        ids.add(item.productId);
      }
    }
    return ids;
  }, [shortfallBreakdown]);

  const createMutation = useMutation({
    mutationFn: (payload: IssueCreatePayload) => issueApi.createIssue(payload),
    onSuccess: (created) => {
      setSubmitError(null);
      setShortfallBreakdown(null);
      message.success(`Đã xuất kho thành công phiếu ${created.issueCode}`);
      invalidateIssueRelatedQueries(queryClient, created.id);
      navigate('/issues');
    },
    onError: (error) => {
      const breakdown = parseInsufficientStockError(error);
      if (breakdown) {
        setShortfallBreakdown(breakdown);
        setSubmitError(null);
        // Refresh product stock levels immediately so UI shows authoritative server stock
        void queryClient.invalidateQueries({ queryKey: ['products'] });
      } else {
        setShortfallBreakdown(null);
        setSubmitError(extractErrorMessage(error, 'Không thể tạo phiếu xuất kho. Vui lòng kiểm tra lại.'));
      }
    },
  });

  const handleSelectProduct = (rowKey: string, productId: number) => {
    const picked = productById.get(productId);
    if (picked) {
      setSelectedProductsMap((prev) => ({ ...prev, [picked.id]: picked }));
    }
    setLineValidationError(null);
    setShortfallBreakdown(null);
    setProductSearchInput('');
    setProductKeyword('');
    setLines((prev) =>
      prev.map((line) => {
        if (line.rowKey !== rowKey) {
          return line;
        }
        return {
          ...line,
          productId,
          unitPrice: picked ? picked.sellPrice : line.unitPrice,
        };
      })
    );
  };

  const handleRemoveLine = (rowKey: string) => {
    setShortfallBreakdown(null);
    setLines((prev) => {
      if (prev.length <= 1) {
        return prev;
      }
      return prev.filter((line) => line.rowKey !== rowKey);
    });
  };

  const handleFinish = (values: IssueHeaderFormValues) => {
    setSubmitError(null);
    setShortfallBreakdown(null);
    setLineValidationError(null);

    if (lines.length === 0) {
      setLineValidationError('Phiếu xuất phải có ít nhất 1 mặt hàng.');
      return;
    }

    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      if (!line.productId) {
        setLineValidationError(`Dòng ${i + 1}: Vui lòng chọn sản phẩm.`);
        return;
      }
      if (line.quantity === null || !Number.isInteger(line.quantity) || line.quantity <= 0) {
        setLineValidationError(`Dòng ${i + 1}: Số lượng xuất phải là số nguyên lớn hơn 0.`);
        return;
      }
      if (line.unitPrice === null || line.unitPrice < 0) {
        setLineValidationError(`Dòng ${i + 1}: Đơn giá xuất không được âm.`);
        return;
      }
    }

    const trimmedName = values.customerName?.trim();
    const trimmedPhone = values.customerPhone?.trim();
    const trimmedNote = values.note?.trim();

    createMutation.mutate({
      issueType: values.issueType,
      customerName: trimmedName && trimmedName.length > 0 ? trimmedName : null,
      customerPhone: trimmedPhone && trimmedPhone.length > 0 ? trimmedPhone : null,
      issueDate: values.issueDate ? values.issueDate.format('YYYY-MM-DD') : null,
      note: trimmedNote && trimmedNote.length > 0 ? trimmedNote : null,
      items: lines.map((line) => ({
        productId: line.productId!,
        quantity: line.quantity!,
        unitPrice: line.unitPrice!,
        note: line.note.trim() || null,
      })),
    });
  };

  const grandTotal = useMemo(() => computeDocumentTotal(lines), [lines]);
  const totalQuantity = useMemo(
    () =>
      lines.reduce(
        (sum, line) => sum + (line.quantity !== null && Number.isFinite(line.quantity) ? line.quantity : 0),
        0
      ),
    [lines]
  );

  const lineColumns: NonNullable<TableProps<IssueLineDraft>['columns']> = [
    {
      title: '#',
      key: 'index',
      width: 48,
      align: 'center',
      render: (_value, _record, index) => <span className="text-slate-500">{index + 1}</span>,
    },
    {
      title: 'Sản phẩm',
      key: 'productId',
      minWidth: 300,
      render: (_value, line) => {
        const selectedProd = line.productId ? productById.get(line.productId) : undefined;
        const aggregatedQty = line.productId ? (requestedQtyByProduct.get(line.productId) ?? 0) : 0;
        const isOverStock = Boolean(selectedProd && aggregatedQty > selectedProd.currentStock);

        return (
          <div className="space-y-1">
            <Select<number>
              showSearch
              value={line.productId ?? undefined}
              placeholder="Tìm theo SKU, barcode hoặc tên sản phẩm..."
              className="w-full"
              loading={productsQuery.isFetching}
              onSearch={setProductSearchInput}
              filterOption={false}
              onOpenChange={(open) => {
                if (!open) {
                  setProductSearchInput('');
                  setProductKeyword('');
                }
              }}
              labelRender={(item) => {
                const prod = productById.get(Number(item.value));
                return prod ? `${prod.sku} — ${prod.name}` : item.label;
              }}
              onChange={(val) => handleSelectProduct(line.rowKey, val)}
              options={productOptions}
              optionRender={(option) => {
                const prod = productById.get(Number(option.value));
                if (!prod) {
                  return option.label;
                }
                const stockTagColor =
                  prod.currentStock <= 0 ? 'error' : prod.isLowStock ? 'warning' : 'success';
                return (
                  <div className="flex items-center justify-between gap-2 py-0.5">
                    <div className="min-w-0">
                      <div>
                        <span className="font-mono-code mr-1.5 text-xs font-semibold text-brand-navy">
                          {prod.sku}
                        </span>
                        <span className="text-slate-900">{prod.name}</span>
                      </div>
                      {prod.barcode ? (
                        <div className="font-mono-code text-[11px] text-slate-400">
                          Barcode: {prod.barcode}
                        </div>
                      ) : null}
                    </div>
                    <div className="flex shrink-0 items-center gap-2">
                      <span className="tabular-nums text-xs text-slate-500">
                        {formatVnd(prod.sellPrice)}
                      </span>
                      <Tag color={stockTagColor} className="!m-0 tabular-nums text-[11px]">
                        Tồn: {formatNumber(prod.currentStock)} {prod.unit}
                      </Tag>
                    </div>
                  </div>
                );
              }}
            />

            {selectedProd ? (
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <Tag
                  color={
                    selectedProd.currentStock <= 0
                      ? 'error'
                      : isOverStock
                        ? 'warning'
                        : 'success'
                  }
                  className="!m-0 tabular-nums"
                >
                  Tồn hiện tại: {formatNumber(selectedProd.currentStock)} {selectedProd.unit}
                </Tag>
                <span className="text-slate-500">
                  Giá bán niêm yết:{' '}
                  <strong className="tabular-nums text-slate-700">
                    {formatVnd(selectedProd.sellPrice)}
                  </strong>
                </span>
                {isOverStock ? (
                  <span className="inline-flex items-center gap-1 font-medium text-red-600">
                    <ExclamationCircleOutlined />
                    Tổng yêu cầu {formatNumber(aggregatedQty)} vượt tồn!
                  </span>
                ) : null}
              </div>
            ) : null}
          </div>
        );
      },
    },
    {
      title: 'Số lượng',
      key: 'quantity',
      width: 120,
      align: 'right',
      render: (_value, line) => {
        const selectedProd = line.productId ? productById.get(line.productId) : undefined;
        const aggregatedQty = line.productId ? (requestedQtyByProduct.get(line.productId) ?? 0) : 0;
        const isOverStock = Boolean(selectedProd && aggregatedQty > selectedProd.currentStock);

        return (
          <InputNumber<number>
            min={1}
            precision={0}
            status={isOverStock ? 'error' : undefined}
            value={line.quantity}
            onChange={(val) => {
              setLineValidationError(null);
              setShortfallBreakdown(null);
              setLines((prev) =>
                prev.map((item) =>
                  item.rowKey === line.rowKey ? { ...item, quantity: val } : item
                )
              );
            }}
            className="w-full tabular-nums"
          />
        );
      },
    },
    {
      title: 'Đơn giá xuất',
      key: 'unitPrice',
      width: 170,
      align: 'right',
      render: (_value, line) => (
        <InputNumber<number>
          min={0}
          max={9999999999999.99}
          addonAfter="₫"
          value={line.unitPrice}
          onChange={(val) => {
            setLineValidationError(null);
            setLines((prev) =>
              prev.map((item) =>
                item.rowKey === line.rowKey ? { ...item, unitPrice: val } : item
              )
            );
          }}
          className="w-full tabular-nums"
        />
      ),
    },
    {
      title: 'Thành tiền',
      key: 'lineTotal',
      width: 150,
      align: 'right',
      render: (_value, line) => (
        <span className="tabular-nums font-semibold text-slate-900">
          {formatVnd(computeLineTotal(line.quantity, line.unitPrice))}
        </span>
      ),
    },
    {
      title: 'Ghi chú dòng',
      key: 'note',
      width: 170,
      render: (_value, line) => (
        <Input
          value={line.note}
          maxLength={255}
          placeholder="Ghi chú..."
          onChange={(e) => {
            const val = e.target.value;
            setLines((prev) =>
              prev.map((item) => (item.rowKey === line.rowKey ? { ...item, note: val } : item))
            );
          }}
        />
      ),
    },
    {
      title: '',
      key: 'remove',
      width: 52,
      align: 'center',
      render: (_value, line) => (
        <Button
          type="text"
          danger
          size="small"
          icon={<DeleteOutlined />}
          disabled={lines.length <= 1}
          onClick={() => handleRemoveLine(line.rowKey)}
          aria-label="Xóa dòng hàng"
        />
      ),
    },
  ];

  return (
    <div>
      <PageHeader
        title="Tạo phiếu xuất kho / Bán hàng"
        subtitle="Ghi nhận xuất bán hoặc xuất kho và kiểm tra tồn khả dụng theo giao dịch ACID chống âm kho."
        badge={
          <Tag color="geekblue" className="!m-0 font-mono-code">
            SCR-06
          </Tag>
        }
        extra={
          <Button icon={<ArrowLeftOutlined />} onClick={() => navigate('/issues')}>
            Quay lại danh sách
          </Button>
        }
      />

      {shortfallBreakdown ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message={`Từ chối xuất kho (409 INSUFFICIENT_STOCK): ${shortfallBreakdown.summaryMessage}`}
          description={
            shortfallBreakdown.shortfalls.length > 0 ? (
              <div className="mt-2 space-y-2">
                <div className="overflow-x-auto rounded border border-red-200 bg-white">
                  <table className="w-full border-collapse text-left text-xs">
                    <thead className="bg-red-50 text-red-900">
                      <tr>
                        <th className="px-3 py-1.5 font-semibold">SKU</th>
                        <th className="px-3 py-1.5 text-right font-semibold">Tồn hiện tại</th>
                        <th className="px-3 py-1.5 text-right font-semibold">Yêu cầu xuất</th>
                        <th className="px-3 py-1.5 text-right font-semibold">Thiếu</th>
                      </tr>
                    </thead>
                    <tbody>
                      {shortfallBreakdown.shortfalls.map((item, idx) => (
                        <tr key={`${item.sku}-${idx}`} className="border-t border-red-100">
                          <td className="font-mono-code px-3 py-1.5 font-semibold text-slate-900">
                            {item.sku}
                          </td>
                          <td className="tabular-nums px-3 py-1.5 text-right text-slate-700">
                            {formatNumber(item.availableStock)}
                          </td>
                          <td className="tabular-nums px-3 py-1.5 text-right text-slate-700">
                            {formatNumber(item.requestedQuantity)}
                          </td>
                          <td className="tabular-nums px-3 py-1.5 text-right font-semibold text-red-600">
                            -{formatNumber(item.shortfallQuantity)}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <ul className="m-0 list-disc pl-4 text-xs text-red-800">
                  {shortfallBreakdown.shortfalls.map((item, idx) => (
                    <li key={`msg-${item.sku}-${idx}`}>{formatShortfallItem(item)}</li>
                  ))}
                </ul>
              </div>
            ) : null
          }
        />
      ) : null}

      {submitError ? (
        <Alert
          role="alert"
          type="error"
          showIcon
          className="mb-4"
          message="Tạo phiếu xuất kho thất bại"
          description={submitError}
        />
      ) : null}

      {lineValidationError ? (
        <Alert
          role="alert"
          type="warning"
          showIcon
          className="mb-4"
          message={lineValidationError}
        />
      ) : null}

      {clientOverStockCount > 0 && !shortfallBreakdown ? (
        <Alert
          type="warning"
          showIcon
          className="mb-4"
          message={`Cảnh báo: Có ${clientOverStockCount} mặt hàng có tổng số lượng yêu cầu vượt tồn kho hiện tại`}
          description="Hệ thống áp dụng khóa chống âm kho 3 lớp ở máy chủ — giao dịch sẽ bị từ chối với mã lỗi 409 INSUFFICIENT_STOCK nếu tồn kho thực tế không đủ."
        />
      ) : null}

      <Form<IssueHeaderFormValues>
        form={form}
        layout="vertical"
        initialValues={{
          issueType: 'SALE',
          issueDate: dayjs(),
        }}
        onFinish={handleFinish}
      >
        <Card title="Thông tin chứng từ xuất" className="mb-4 border-slate-200 shadow-xs">
          <Row gutter={16}>
            <Col xs={24} sm={12} lg={6}>
              <Form.Item
                name="issueType"
                label="Loại xuất kho"
                rules={[{ required: true, message: 'Vui lòng chọn loại xuất kho' }]}
              >
                <Select<IssueType> options={ISSUE_TYPE_OPTIONS} />
              </Form.Item>
            </Col>

            <Col xs={24} sm={12} lg={7}>
              <Form.Item
                name="customerName"
                label="Khách hàng / Bộ phận nhận"
                rules={[{ max: 200, message: 'Tên khách hàng tối đa 200 ký tự' }]}
              >
                <Input placeholder="VD: Khách lẻ, Chị Lan..." />
              </Form.Item>
            </Col>

            <Col xs={24} sm={12} lg={6}>
              <Form.Item
                name="customerPhone"
                label="Số điện thoại"
                rules={[{ max: 30, message: 'Số điện thoại tối đa 30 ký tự' }]}
              >
                <Input placeholder="VD: 0909123456" />
              </Form.Item>
            </Col>

            <Col xs={24} sm={12} lg={5}>
              <Form.Item name="issueDate" label="Ngày xuất kho">
                <DatePicker format="DD/MM/YYYY" className="w-full" />
              </Form.Item>
            </Col>
          </Row>

          <Form.Item name="note" label="Ghi chú phiếu xuất" className="!mb-0">
            <Input.TextArea rows={2} placeholder="Ghi chú đơn hàng, lý do xuất hủy/trả NCC..." />
          </Form.Item>
        </Card>

        <Card
          title="Danh sách mặt hàng xuất"
          extra={
            <Button
              type="dashed"
              icon={<PlusOutlined />}
              onClick={() => setLines((prev) => [...prev, createEmptyLine(prev.length)])}
            >
              Thêm dòng
            </Button>
          }
          className="border-slate-200 shadow-xs"
        >
          <Table<IssueLineDraft>
            rowKey="rowKey"
            columns={lineColumns}
            dataSource={lines}
            pagination={false}
            size="small"
            scroll={{ x: 980 }}
            rowClassName={(line) => {
              if (!line.productId) {
                return '';
              }
              const prod = productById.get(line.productId);
              const totalReq = requestedQtyByProduct.get(line.productId) ?? 0;
              const isOver = Boolean(prod && totalReq > prod.currentStock);
              if (serverShortfallProductIds.has(line.productId) || isOver) {
                return 'bg-red-50/70';
              }
              return '';
            }}
          />

          <div className="mt-5 flex flex-col items-start justify-between gap-4 border-t border-slate-200 pt-4 sm:flex-row sm:items-center">
            <div className="text-xs text-slate-500">
              Tổng cộng <strong>{lines.length}</strong> dòng hàng • Tổng số lượng xuất:{' '}
              <strong className="tabular-nums text-slate-800">{formatNumber(totalQuantity)}</strong>
              <span className="block sm:inline sm:before:mx-2 sm:before:content-['•']">
                Phiếu xuất sẽ xác nhận và trừ tồn kho ngay sau khi lưu.
              </span>
            </div>

            <div className="flex flex-wrap items-center gap-4 self-end sm:self-auto">
              <div className="text-right">
                <div className="text-xs text-slate-500">Tổng tiền dự kiến</div>
                <div className="tabular-nums text-xl font-bold text-brand-navy">
                  {formatVnd(grandTotal)}
                </div>
              </div>

              <Button
                type="primary"
                size="large"
                htmlType="submit"
                icon={<SaveOutlined />}
                loading={createMutation.isPending}
              >
                Xác nhận xuất kho
              </Button>
            </div>
          </div>
        </Card>
      </Form>
    </div>
  );
}
