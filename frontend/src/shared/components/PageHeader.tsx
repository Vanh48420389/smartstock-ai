import type { ReactNode } from 'react';
import { Typography } from 'antd';

export interface PageHeaderProps {
  title: string;
  subtitle?: string;
  badge?: ReactNode;
  extra?: ReactNode;
  breadcrumb?: ReactNode;
}

export function PageHeader({ title, subtitle, badge, extra, breadcrumb }: PageHeaderProps) {
  return (
    <div className="mb-5 flex flex-col gap-3 border-b border-slate-200 pb-4 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0">
        {breadcrumb ? <div className="mb-1.5">{breadcrumb}</div> : null}
        <div className="flex flex-wrap items-center gap-2.5">
          <Typography.Title level={3} className="!m-0 !text-xl !font-semibold !text-slate-900">
            {title}
          </Typography.Title>
          {badge}
        </div>
        {subtitle ? (
          <Typography.Text className="mt-1 block text-sm text-slate-500">{subtitle}</Typography.Text>
        ) : null}
      </div>
      {extra ? <div className="flex shrink-0 flex-wrap items-center gap-2">{extra}</div> : null}
    </div>
  );
}
