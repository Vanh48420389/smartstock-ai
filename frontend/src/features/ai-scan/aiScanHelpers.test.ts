import { describe, expect, it } from 'vitest';
import {
  MAX_INVOICE_FILE_SIZE_BYTES,
  buildEditableRowsFromPreview,
  canConfirmAiScan,
  classifyScanError,
  computeScanGrandTotal,
  computeScanLineTotal,
  countInvalidAiScanRows,
  formatConfidencePercent,
  formatLatency,
  getConfidenceBadgeColor,
  getMatchStatusMeta,
  getScanStatusMeta,
  getWarningTagMeta,
  isGrandTotalMismatch,
  rowHasCriticalWarning,
  rowHasWarning,
  validateInvoiceFile,
} from '@/features/ai-scan/aiScanHelpers';
import type { ReceiptScanPreviewResponse } from '@/features/ai-scan/aiScanApi';
import { ApiError } from '@/shared/types/api';

describe('aiScanHelpers', () => {
  it('validates allowed invoice image MIME types and max 10MB file size', () => {
    expect(validateInvoiceFile({ type: 'image/jpeg', size: 1024 }).valid).toBe(true);
    expect(validateInvoiceFile({ type: 'image/png', size: MAX_INVOICE_FILE_SIZE_BYTES }).valid).toBe(
      true
    );
    expect(validateInvoiceFile({ type: 'image/webp', size: 512 }).valid).toBe(true);

    const badMime = validateInvoiceFile({ type: 'application/pdf', size: 1024 });
    expect(badMime.valid).toBe(false);
    expect(badMime.error).toContain('JPEG');

    const emptyFile = validateInvoiceFile({ type: 'image/png', size: 0 });
    expect(emptyFile.valid).toBe(false);

    const tooLarge = validateInvoiceFile({
      type: 'image/jpeg',
      size: MAX_INVOICE_FILE_SIZE_BYTES + 1,
    });
    expect(tooLarge.valid).toBe(false);
    expect(tooLarge.error).toContain('10MB');
  });

  it('enforces confirm readiness gating strictly on supplier, productId, positive integer qty, and non-negative price', () => {
    expect(canConfirmAiScan(1, [{ productId: 10, quantity: 5, unitPrice: 12000 }])).toBe(true);
    expect(canConfirmAiScan(1, [{ productId: 10, quantity: 5, unitPrice: 0 }])).toBe(true);

    expect(canConfirmAiScan(undefined, [{ productId: 10, quantity: 5, unitPrice: 12000 }])).toBe(
      false
    );
    expect(canConfirmAiScan(0, [{ productId: 10, quantity: 5, unitPrice: 12000 }])).toBe(false);
    expect(canConfirmAiScan(1, [])).toBe(false);
    expect(canConfirmAiScan(1, [{ productId: null, quantity: 5, unitPrice: 12000 }])).toBe(false);
    expect(canConfirmAiScan(1, [{ productId: 10, quantity: 0, unitPrice: 12000 }])).toBe(false);
    expect(canConfirmAiScan(1, [{ productId: 10, quantity: 1.5, unitPrice: 12000 }])).toBe(false);
    expect(canConfirmAiScan(1, [{ productId: 10, quantity: 5, unitPrice: -100 }])).toBe(false);
    expect(
      canConfirmAiScan(1, [
        { productId: 10, quantity: 5, unitPrice: 12000 },
        { productId: null, quantity: 2, unitPrice: 5000 },
      ])
    ).toBe(false);
  });

  it('counts invalid AI scan rows across missing product, invalid qty, and null/negative price', () => {
    expect(
      countInvalidAiScanRows([
        { productId: 10, quantity: 5, unitPrice: 12000 },
        { productId: 11, quantity: 1, unitPrice: 0 },
      ])
    ).toBe(0);

    expect(
      countInvalidAiScanRows([
        { productId: 10, quantity: 5, unitPrice: 12000 }, // valid
        { productId: null, quantity: 2, unitPrice: 5000 }, // unmatched product
        { productId: 11, quantity: null, unitPrice: 5000 }, // cleared qty
        { productId: 12, quantity: 0, unitPrice: 5000 }, // non-positive qty
        { productId: 13, quantity: 2, unitPrice: null }, // cleared unitPrice
        { productId: 14, quantity: 2, unitPrice: -100 }, // negative unitPrice
      ])
    ).toBe(5);

    expect(countInvalidAiScanRows([{ productId: 10, quantity: 3 }])).toBe(0);
  });

  it('detects arithmetic mismatches > 1% and computes rounded VND totals', () => {
    expect(computeScanLineTotal(3, 3450.1)).toBe(10350.3);
    expect(
      computeScanGrandTotal([
        { quantity: 10, unitPrice: 5000 },
        { quantity: 2, unitPrice: 12500 },
      ])
    ).toBe(75000);

    expect(isGrandTotalMismatch(100000, 100500)).toBe(false);
    expect(isGrandTotalMismatch(100000, 101000)).toBe(false);
    expect(isGrandTotalMismatch(100000, 102000)).toBe(true);
    expect(isGrandTotalMismatch(100000, null)).toBe(false);
  });

  it('maps warning tags, confidence colors, status metadata, and latency cleanly', () => {
    expect(getWarningTagMeta('PRODUCT_UNMATCHED').color).toBe('red');
    expect(getWarningTagMeta('LINE_TOTAL_MISMATCH').label).toBe('Lệch thành tiền');
    expect(getWarningTagMeta('GRAND_TOTAL_MISMATCH').color).toBe('volcano');
    expect(getWarningTagMeta('LOW_CONFIDENCE').color).toBe('orange');

    expect(getConfidenceBadgeColor(0.95)).toBe('success');
    expect(getConfidenceBadgeColor(0.75)).toBe('gold');
    expect(getConfidenceBadgeColor(0.6)).toBe('error');
    expect(getConfidenceBadgeColor(null)).toBe('default');

    expect(formatConfidencePercent(0.874)).toBe('87%');
    expect(formatConfidencePercent(null)).toBe('—');
    expect(formatLatency(450)).toBe('450ms');
    expect(formatLatency(1840)).toMatch(/1,8s/);
    expect(formatLatency(null)).toBe('—');

    expect(getScanStatusMeta('EXTRACTED').color).toBe('gold');
    expect(getMatchStatusMeta('UNMATCHED').color).toBe('error');
  });

  it('flags critical and soft row warnings accurately', () => {
    expect(rowHasCriticalWarning({ productId: null, warnings: [] })).toBe(true);
    expect(rowHasCriticalWarning({ productId: 1, warnings: ['LINE_TOTAL_MISMATCH'] })).toBe(true);
    expect(rowHasCriticalWarning({ productId: 1, warnings: ['LOW_CONFIDENCE'] })).toBe(false);

    expect(rowHasWarning({ productId: 1, confidence: 0.72, warnings: [] })).toBe(true);
    expect(rowHasWarning({ productId: 1, confidence: 0.92, warnings: [] })).toBe(false);
  });

  it('builds editable rows from ReceiptScanPreviewResponse and classifies 422/400/429 scan errors', () => {
    const preview: ReceiptScanPreviewResponse = {
      scanLogId: 42,
      status: 'EXTRACTED',
      imageUrl: '/api/v1/ai/receipts/42/image',
      providerName: 'GEMINI',
      modelName: 'gemini-2.5-flash',
      latencyMs: 1850,
      overallConfidence: 0.89,
      extractedMeta: {
        invoiceNumber: 'HD-009',
        invoiceDate: '2026-12-20',
        currency: 'VND',
        extractedGrandTotal: 100000,
        computedGrandTotal: 90000,
        warnings: ['GRAND_TOTAL_MISMATCH'],
      },
      supplierMatch: {
        rawName: 'NCC Test',
        rawPhone: null,
        rawTaxCode: null,
        rawAddress: null,
        matchStatus: 'UNMATCHED',
        matchScore: 0,
        matchedSupplier: null,
        candidates: [],
      },
      items: [
        {
          lineIndex: 0,
          rawSku: 'AQUA-500ML',
          rawName: 'Nước suối Aquafina 500ml',
          rawUnit: 'chai',
          quantity: 10,
          unitPrice: 4000,
          extractedLineTotal: 40000,
          computedLineTotal: 40000,
          confidence: 0.95,
          warnings: [],
          note: null,
          matchStatus: 'EXACT_MATCH',
          matchedProduct: {
            id: 5,
            sku: 'AQUA-500ML',
            name: 'Nước suối Aquafina 500ml',
            unit: 'chai',
            currentStock: 20,
            currentImportPrice: 3500,
          },
          candidates: [],
        },
        {
          lineIndex: 1,
          rawSku: null,
          rawName: 'Mặt hàng lạ',
          rawUnit: 'hộp',
          quantity: 0,
          unitPrice: 25000,
          extractedLineTotal: 50000,
          computedLineTotal: 0,
          confidence: 0.62,
          warnings: ['PRODUCT_UNMATCHED', 'LOW_CONFIDENCE'],
          note: null,
          matchStatus: 'UNMATCHED',
          matchedProduct: null,
          candidates: [],
        },
      ],
    };

    const rows = buildEditableRowsFromPreview(preview);
    expect(rows).toHaveLength(2);
    expect(rows[0].productId).toBe(5);
    expect(rows[1].productId).toBeNull();
    expect(rows[1].quantity).toBe(1);
    expect(canConfirmAiScan(3, rows)).toBe(false);

    expect(
      classifyScanError(
        new ApiError({
          status: 422,
          code: 'AI_INVALID_DOCUMENT',
          message: 'Ảnh bị mờ',
        })
      ).alertType
    ).toBe('warning');
    expect(
      classifyScanError(
        new ApiError({
          status: 400,
          code: 'INVALID_FILE_FORMAT',
          message: 'Magic bytes không khớp',
        })
      ).alertType
    ).toBe('error');
    expect(
      classifyScanError(
        new ApiError({
          status: 429,
          code: 'AI_RATE_LIMITED',
          message: 'Thử lại sau',
        })
      ).alertType
    ).toBe('warning');
  });
});
