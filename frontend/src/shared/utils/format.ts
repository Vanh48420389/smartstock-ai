import axios from 'axios';
import dayjs from 'dayjs';
import { isApiError } from '@/shared/types/api';

const vndFormatter = new Intl.NumberFormat('vi-VN', {
  maximumFractionDigits: 2,
});

const integerFormatter = new Intl.NumberFormat('vi-VN', {
  maximumFractionDigits: 2,
});

function toFiniteNumber(value: number | string | null | undefined): number | null {
  if (value === null || value === undefined || value === '') {
    return null;
  }
  const numeric = typeof value === 'number' ? value : Number(value);
  return Number.isFinite(numeric) ? numeric : null;
}

export function formatVnd(amount: number | string | null | undefined): string {
  const numeric = toFiniteNumber(amount);
  if (numeric === null) {
    return '0 ₫';
  }
  return `${vndFormatter.format(numeric)} ₫`;
}

export function formatNumber(value: number | string | null | undefined): string {
  const numeric = toFiniteNumber(value);
  if (numeric === null) {
    return '0';
  }
  return integerFormatter.format(numeric);
}

export function formatDate(value: string | Date | null | undefined): string {
  if (!value) {
    return '—';
  }
  const parsed = dayjs(value);
  return parsed.isValid() ? parsed.format('DD/MM/YYYY') : '—';
}

export function formatDateTime(value: string | Date | null | undefined): string {
  if (!value) {
    return '—';
  }
  const parsed = dayjs(value);
  return parsed.isValid() ? parsed.format('DD/MM/YYYY HH:mm') : '—';
}

export function extractErrorMessage(
  error: unknown,
  fallbackMessage = 'Đã xảy ra lỗi không xác định. Vui lòng thử lại.'
): string {
  if (isApiError(error)) {
    const detailMessages = error.errors
      .map((item) => item.message?.trim())
      .filter((msg): msg is string => Boolean(msg));

    if (detailMessages.length > 0) {
      const uniqueDetails = Array.from(new Set(detailMessages));
      if (uniqueDetails.length === 1 && uniqueDetails[0] === error.message.trim()) {
        return error.message;
      }
      return `${error.message} (${uniqueDetails.join('; ')})`;
    }
    return error.message || fallbackMessage;
  }

  if (axios.isAxiosError(error)) {
    const data = error.response?.data as { message?: unknown; errors?: Array<{ message?: unknown }> } | undefined;
    const baseMsg = typeof data?.message === 'string' && data.message.trim() ? data.message.trim() : null;
    const detailMsgs = Array.isArray(data?.errors)
      ? data.errors
          .map((item) => (typeof item?.message === 'string' ? item.message.trim() : ''))
          .filter(Boolean)
      : [];

    if (baseMsg && detailMsgs.length > 0) {
      const uniqueDetails = Array.from(new Set(detailMsgs));
      if (uniqueDetails.length === 1 && uniqueDetails[0] === baseMsg) {
        return baseMsg;
      }
      return `${baseMsg} (${uniqueDetails.join('; ')})`;
    }
    if (baseMsg) {
      return baseMsg;
    }
    if (error.message) {
      return error.message;
    }
  }

  if (error instanceof Error && error.message.trim().length > 0) {
    return error.message;
  }

  if (typeof error === 'string' && error.trim().length > 0) {
    return error.trim();
  }

  return fallbackMessage;
}
