-- Last lightning attack of a player (E-165), 0 = never.

ALTER TABLE player ADD COLUMN blitz_at INTEGER NOT NULL DEFAULT 0;
