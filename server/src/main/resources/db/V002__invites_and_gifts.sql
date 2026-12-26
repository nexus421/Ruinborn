-- Version 0.2.0: invite codes created in the app (E-71), relocation lock (E-65) and HQ gifts (E-67).

CREATE TABLE invite_code (
    code       TEXT PRIMARY KEY,
    note       TEXT    NOT NULL DEFAULT '',
    max_uses   INTEGER,
    uses       INTEGER NOT NULL DEFAULT 0,
    expires_at INTEGER,
    revoked    INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL,
    created_by TEXT
);

ALTER TABLE account ADD COLUMN invite_code TEXT;

ALTER TABLE player ADD COLUMN last_attack_at INTEGER NOT NULL DEFAULT 0;
ALTER TABLE player ADD COLUMN hq_gift_seen INTEGER NOT NULL DEFAULT 1;

-- Players from before start at their current level, gifts begin with the next one.
UPDATE player SET hq_gift_seen =
    COALESCE((SELECT level FROM building WHERE building.player_id = player.id AND building.plot = 'HQ'), 1);
