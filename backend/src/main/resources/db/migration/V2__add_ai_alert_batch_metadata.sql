ALTER TABLE ai_stock_alerts
    ADD COLUMN IF NOT EXISTS executive_summary TEXT,
    ADD COLUMN IF NOT EXISTS target_cover_days INTEGER NOT NULL DEFAULT 14;
