-- Version 0.4.0: 30 instead of 50 zombie levels (E-122) and the map boss (E-124).

-- Levels 21 to 50 become 20 to 30. Each one moves to the new level of the same strength, rounded down.
UPDATE player SET max_zombie_level = CASE
    WHEN max_zombie_level >= 50 THEN 30 WHEN max_zombie_level >= 45 THEN 29 WHEN max_zombie_level >= 40 THEN 28
    WHEN max_zombie_level >= 35 THEN 27 WHEN max_zombie_level >= 32 THEN 26 WHEN max_zombie_level >= 29 THEN 25
    WHEN max_zombie_level >= 27 THEN 24 WHEN max_zombie_level >= 25 THEN 23 WHEN max_zombie_level >= 23 THEN 22
    WHEN max_zombie_level = 22 THEN 21 ELSE 20 END
WHERE max_zombie_level > 20;

UPDATE map_object SET level = CASE
    WHEN level >= 50 THEN 30 WHEN level >= 45 THEN 29 WHEN level >= 40 THEN 28
    WHEN level >= 35 THEN 27 WHEN level >= 32 THEN 26 WHEN level >= 29 THEN 25
    WHEN level >= 27 THEN 24 WHEN level >= 25 THEN 23 WHEN level >= 23 THEN 22
    WHEN level = 22 THEN 21 ELSE 20 END
WHERE kind = 'ZOMBIE' AND level > 20;

-- The boss that is announced or on the map, at most one row. object_id is empty before it appears. What is left of it
-- stands in map_object.amount.
CREATE TABLE boss (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    starts_at    INTEGER NOT NULL,
    ends_at      INTEGER NOT NULL,
    x            INTEGER NOT NULL,
    y            INTEGER NOT NULL,
    object_id    INTEGER,
    units        INTEGER NOT NULL DEFAULT 0,
    atk          REAL    NOT NULL DEFAULT 0,
    def          REAL    NOT NULL DEFAULT 0,
    hp           REAL    NOT NULL DEFAULT 0,
    power        INTEGER NOT NULL DEFAULT 0,
    reward_level INTEGER NOT NULL DEFAULT 1
);

-- Who beat the last boss.
CREATE TABLE boss_trophy (
    player_id INTEGER PRIMARY KEY REFERENCES player (id) ON DELETE CASCADE
);
