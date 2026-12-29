import type { TablePaginationConfig } from 'antd';
import type { SorterResult } from 'antd/es/table/interface';

export interface TableQueryParams {
  page: number;
  size: number;
  sort: string;
}

export function resolveTableQueryParams<T>(
  pagination: TablePaginationConfig,
  sorter: SorterResult<T> | SorterResult<T>[],
  currentSize: number,
  defaultSort = 'createdAt,desc'
): TableQueryParams {
  const nextPage = Math.max(0, (pagination.current ?? 1) - 1);
  const nextSize = pagination.pageSize ?? currentSize;

  let nextSort = defaultSort;
  const singleSorter = Array.isArray(sorter) ? sorter[0] : sorter;
  const sortField = singleSorter?.columnKey ?? singleSorter?.field;
  if (sortField && singleSorter?.order) {
    const direction = singleSorter.order === 'ascend' ? 'asc' : 'desc';
    nextSort = `${String(sortField)},${direction}`;
  }

  return {
    page: nextSize !== currentSize ? 0 : nextPage,
    size: nextSize,
    sort: nextSort,
  };
}
