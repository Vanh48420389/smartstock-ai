import type { ThemeConfig } from 'antd';

/**
 * Literal hex values synced with Layer 1/2 CSS tokens in src/index.css.
 * Ant Design 5 requires concrete color literals (not CSS var()) for runtime palette derivation.
 */
export const SMARTSTOCK_PALETTE = {
  primary: '#1E3A5F',
  primaryHover: '#274C7D',
  accent: '#0D9488',
  success: '#059669',
  warning: '#D97706',
  error: '#DC2626',
  bgCanvas: '#F8FAFC',
  bgSurface: '#FFFFFF',
  bgSider: '#0F172A',
  bgSiderDeep: '#0B1324',
  textPrimary: '#0F172A',
  textSecondary: '#475569',
  border: '#E2E8F0',
  borderSubtle: '#F1F5F9',
} as const;

export const smartStockTheme: ThemeConfig = {
  token: {
    colorPrimary: SMARTSTOCK_PALETTE.primary,
    colorInfo: SMARTSTOCK_PALETTE.accent,
    colorSuccess: SMARTSTOCK_PALETTE.success,
    colorWarning: SMARTSTOCK_PALETTE.warning,
    colorError: SMARTSTOCK_PALETTE.error,
    colorBgLayout: SMARTSTOCK_PALETTE.bgCanvas,
    colorBgContainer: SMARTSTOCK_PALETTE.bgSurface,
    colorText: SMARTSTOCK_PALETTE.textPrimary,
    colorTextSecondary: SMARTSTOCK_PALETTE.textSecondary,
    colorBorder: SMARTSTOCK_PALETTE.border,
    colorBorderSecondary: SMARTSTOCK_PALETTE.borderSubtle,
    borderRadius: 8,
    borderRadiusLG: 12,
    borderRadiusSM: 6,
    fontFamily:
      "'Be Vietnam Pro', 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif",
    fontFamilyCode: "'JetBrains Mono', ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace",
    fontSize: 14,
    controlHeight: 36,
  },
  components: {
    Layout: {
      siderBg: SMARTSTOCK_PALETTE.bgSider,
      headerBg: SMARTSTOCK_PALETTE.bgSurface,
      bodyBg: SMARTSTOCK_PALETTE.bgCanvas,
      headerHeight: 60,
      headerPadding: '0 24px',
    },
    Menu: {
      darkItemBg: SMARTSTOCK_PALETTE.bgSider,
      darkSubMenuItemBg: SMARTSTOCK_PALETTE.bgSiderDeep,
      darkItemSelectedBg: SMARTSTOCK_PALETTE.primary,
      darkItemColor: '#CBD5E1',
      darkItemHoverColor: '#FFFFFF',
      darkItemSelectedColor: '#FFFFFF',
      darkGroupTitleColor: '#94A3B8',
      itemBorderRadius: 8,
      itemMarginInline: 10,
      itemMarginBlock: 4,
    },
    Table: {
      headerBg: '#F1F5F9',
      headerColor: '#334155',
      headerSplitColor: '#E2E8F0',
      borderColor: '#E2E8F0',
      rowHoverBg: '#F8FAFC',
      cellPaddingBlock: 12,
      cellPaddingInline: 14,
    },
    Card: {
      borderRadiusLG: 12,
      paddingLG: 20,
    },
    Button: {
      fontWeight: 500,
      borderRadius: 8,
    },
    Tag: {
      borderRadiusSM: 6,
    },
  },
};
