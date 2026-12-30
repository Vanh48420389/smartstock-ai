import { useId } from 'react';

interface BrandMarkProps {
  size?: number;
  className?: string;
}

export function BrandMark({ size = 34, className }: BrandMarkProps) {
  const uid = useId().replace(/:/g, '');
  const bgId = `ss-bg-${uid}`;
  const topId = `ss-top-${uid}`;
  const botId = `ss-bot-${uid}`;

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 64 64"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      className={className}
    >
      <defs>
        <linearGradient id={bgId} x1="6" y1="6" x2="58" y2="58" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#1E293B" />
          <stop offset="100%" stopColor="#0F172A" />
        </linearGradient>
        <linearGradient id={topId} x1="14" y1="12" x2="48" y2="34" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#5EEAD4" />
          <stop offset="100%" stopColor="#0D9488" />
        </linearGradient>
        <linearGradient id={botId} x1="16" y1="30" x2="50" y2="52" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#38BDF8" />
          <stop offset="100%" stopColor="#0284C7" />
        </linearGradient>
      </defs>
      <rect
        x="2"
        y="2"
        width="60"
        height="60"
        rx="16"
        fill={`url(#${bgId})`}
        stroke="#334155"
        strokeWidth="1.5"
      />
      <path
        d="M44 16H26C21.58 16 18 19.58 18 24C18 28.42 21.58 32 26 32H38L44 26H27.5C26.12 26 25 24.88 25 23.5C25 22.12 26.12 21 27.5 21H40L44 16Z"
        fill={`url(#${topId})`}
      />
      <path
        d="M20 48H38C42.42 48 46 44.42 46 40C46 35.58 42.42 32 38 32H26L20 38H36.5C37.88 38 39 39.12 39 40.5C39 41.88 37.88 43 36.5 43H24L20 48Z"
        fill={`url(#${botId})`}
      />
      <path
        d="M48 11L49.5 14.5L53 16L49.5 17.5L48 21L46.5 17.5L43 16L46.5 14.5L48 11Z"
        fill="#FBBF24"
      />
    </svg>
  );
}
