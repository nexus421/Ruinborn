-- Last emergency recall of a player (E-98), 0 = never.

ALTER TABLE player ADD COLUMN emergency_recall_at INTEGER NOT NULL DEFAULT 0;
