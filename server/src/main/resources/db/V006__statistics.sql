-- Version 0.4.0: numbers for the rankings and the profile (E-130). in_week belongs to the week in the column before it and is
-- worth nothing in any other one. The total of beaten zombie groups stays in player.zombies_defeated.
CREATE TABLE IF NOT EXISTS player_stat (
    player_id INTEGER NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    stat      TEXT    NOT NULL,
    total     INTEGER NOT NULL,
    week      TEXT    NOT NULL,
    in_week   INTEGER NOT NULL,
    PRIMARY KEY (player_id, stat)
);

CREATE TABLE IF NOT EXISTS alliance_stat (
    alliance_id INTEGER NOT NULL REFERENCES alliance (id) ON DELETE CASCADE,
    stat        TEXT    NOT NULL,
    total       INTEGER NOT NULL,
    week        TEXT    NOT NULL,
    in_week     INTEGER NOT NULL,
    PRIMARY KEY (alliance_id, stat)
);
