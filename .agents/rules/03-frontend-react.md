---
trigger: glob
globs: frontend/**
description: Coding standards, Ant Design 5 + Tailwind CSS coexistence, API client, RBAC UI, and AI Split-View UX rules for the React + TypeScript frontend
---

# Frontend Rules (React + TypeScript + Vite + Ant Design 5 + Tailwind CSS)

## 1. Leverage Workspace Design Skills (`.agents/skills/`)
This workspace includes curated UI/UX & design skills under `.agents/skills/`. Always activate and apply them before designing or building UI components:
- **`ui-ux-pro-max`**: Consult before designing new pages, dashboards, charts, color palettes, typography pairings, interaction states, or UX reviews (especially Dashboard `SCR-02`, AI Split-View `SCR-07`, and AI Alerts `SCR-08`).
- **`design-system`**: Use to define a consistent 3-layer token architecture (primitive -> semantic -> component CSS variables) synced with Ant Design 5 `ConfigProvider` (`theme.token`) and Tailwind CSS theme.
- **`ui-styling`**: Apply its Tailwind CSS utility-first patterns, responsive layout guidelines, and accessibility best practices. **Important Override:** Keep **Ant Design 5** as the primary component library (do NOT migrate to or mix in shadcn/ui / Radix primitives).
- **`brand` / `design` / `banner-design`**: Use when creating SmartStock AI brand identity, SVG sidebar logo, icons, or README showcase visuals.
- **`slides`**: Use in Sprint 3 (`T28`) when generating the project defense/demo presentation slides.

## 2. Architecture & TypeScript Discipline
- Follow feature-based structure from `docs/03-ARCHITECTURE.md`: `src/app/`, `src/shared/{api,types,components,utils}/`, and `src/features/{auth,dashboard,products,suppliers,receipts,issues,movements,ai-scan,ai-alerts}/`.
- Enforce strict TypeScript (`strict: true`); avoid `any` — define typed interfaces matching `docs/04-API-SPEC.md` (`ApiResponse<T>`, `PageResponse<T>`).
- Use a single centralized `axiosClient` that:
  - Reads `VITE_API_BASE_URL` from env (works seamlessly with Nginx `/api` proxy and Vercel -> Cloud Backend).
  - Attaches `Authorization: Bearer <accessToken>` automatically.
  - Handles `401` token refresh cleanly without infinite retry loops.
  - Parses standard backend error payloads (`code`, `message`, `errors[]`) for clear Vietnamese UI notifications.
- Use **TanStack Query** for all server state (caching, loading states, cache invalidation on mutations).

## 3. Ant Design 5 + Tailwind CSS Coexistence
- Use **Ant Design 5** for enterprise data/form controls (`Table`, `Form`, `Modal`, `Drawer`, `Upload`, `Image`, `Select`, `Tag`, `DatePicker`, `Statistic`, `Popconfirm`).
- Use **Tailwind CSS** for layout grids, spacing, flexbox, and responsive utilities.
- **Prevent CSS Conflict:** Disable Tailwind `preflight` (`corePlugins: { preflight: false }` in Tailwind v3 or CSS `@layer` ordering in Tailwind v4) so Ant Design button/input/table styles are never overridden.

## 4. Domain UX & RBAC Requirements
- **Currency Formatting:** Display all monetary values consistently in VND (e.g., `150.000 ₫`) via shared `formatVnd()` helper; right-align numeric/currency table columns.
- **Role-Aware UI (`ADMIN` vs `STAFF`):**
  - Hide Admin-only navigation items (User Management, Full AI Scan Logs), hide Dashboard total inventory valuation card, disable/hide delete & confirmed-document cancellation buttons, and lock `importPrice`/`sellPrice`/`minStockThreshold` inputs for `STAFF`.
  - Remember UI hiding is UX only — Backend remains the security enforcement boundary.
- **AI Feature 1 (Split-View Review — `SCR-07`):**
  - Always display original uploaded invoice image (zoom/rotate via AntD `Image`) side-by-side with the editable draft table.
  - Highlight rows with `UNMATCHED`, `confidence < 0.75`, `LINE_TOTAL_MISMATCH`, or `GRAND_TOTAL_MISMATCH` in red/amber badges.
  - Keep **Confirm Receipt** button disabled until supplier is selected and every row maps to a valid `productId` with `quantity > 0`. Provide inline **"+ Tạo nhanh SP"** modal pre-filled from AI extracted fields.
- **AI Feature 2 (Low-Stock Alerts — `SCR-08`):**
  - Color-code `CRITICAL` (red), `HIGH` (orange), `MEDIUM` (gold); display clear Vietnamese AI explanation, 7d vs 30d sales metrics, fallback notice if `isFallback === true`, status actions (`ACKNOWLEDGED`/`ORDERED`), and a one-click **"Tạo phiếu nhập"** shortcut pre-filled with `suggestedReorderQty`.
- **Negative Stock UX:** On Stock Issue forms, show available `currentStock` per selected SKU and render item-level details when Backend returns `409 INSUFFICIENT_STOCK`.
