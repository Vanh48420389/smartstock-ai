/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  corePlugins: {
    preflight: false,
  },
  theme: {
    extend: {
      colors: {
        brand: {
          navy: 'var(--ss-color-primary)',
          'navy-hover': 'var(--ss-color-primary-hover)',
          teal: 'var(--ss-color-accent)',
          sider: 'var(--ss-sider-bg)',
        },
        surface: {
          canvas: 'var(--ss-color-bg-canvas)',
          card: 'var(--ss-color-bg-surface)',
          muted: 'var(--ss-color-bg-muted)',
        },
        ink: {
          primary: 'var(--ss-color-text-primary)',
          secondary: 'var(--ss-color-text-secondary)',
          muted: 'var(--ss-color-text-muted)',
        },
      },
      fontFamily: {
        sans: ['Be Vietnam Pro', 'Plus Jakarta Sans', '-apple-system', 'BlinkMacSystemFont', 'sans-serif'],
        mono: ['JetBrains Mono', 'ui-monospace', 'SFMono-Regular', 'monospace'],
      },
      boxShadow: {
        xs: 'var(--ss-shadow-xs)',
      },
    },
  },
  plugins: [],
};
