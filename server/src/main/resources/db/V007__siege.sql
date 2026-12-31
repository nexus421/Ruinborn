-- Minigame "Zombie-Säuberung" and the weekly alarm. The record counts together with the HQ it was reached with.
CREATE TABLE IF NOT EXISTS siege_player (
    player_id INTEGER PRIMARY KEY REFERENCES player (id) ON DELETE CASCADE,
    record    INTEGER NOT NULL DEFAULT 0,
    record_hq INTEGER NOT NULL DEFAULT 0,
    record_at INTEGER NOT NULL DEFAULT 0,
    kills     INTEGER NOT NULL DEFAULT 0,
    found     TEXT    NOT NULL DEFAULT ''   -- names of SiegeFind with a task, separated by commas
);

CREATE TABLE IF NOT EXISTS siege_run (      -- the latest run of each kind
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    player_id  INTEGER NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    mode       TEXT    NOT NULL,
    rules      TEXT    NOT NULL,
    config     TEXT    NOT NULL,            -- SiegeConfig as JSON
    given      TEXT    NOT NULL,            -- when the seed of each section was handed out, separated by commas
    moves      TEXT    NOT NULL DEFAULT '', -- reported so far, nobody can change them any more
    until      INTEGER NOT NULL DEFAULT 0,  -- step the report went up to
    held       INTEGER NOT NULL DEFAULT 0,
    kills      INTEGER NOT NULL DEFAULT 0,  -- already added to siege_player
    result     TEXT,                        -- the run is over: SiegeResultDto as JSON, for an app that did not get the answer
    UNIQUE (player_id, mode)
);

CREATE TABLE IF NOT EXISTS siege_alarm (    -- the latest alarm of each player
    player_id  INTEGER PRIMARY KEY REFERENCES player (id) ON DELETE CASCADE,
    week       TEXT    NOT NULL,            -- Monday of the week it belongs to
    plan       INTEGER NOT NULL,            -- index into siege.alarm.list, it may still run when the next week begins
    started_at INTEGER NOT NULL,
    ends_at    INTEGER NOT NULL,
    attempts   INTEGER NOT NULL DEFAULT 0,
    outcome    TEXT,
    wounded    INTEGER NOT NULL DEFAULT 0
);
