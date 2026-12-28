-- Badges from alliance help on `badge_day`, they are limited per day (E-101).

ALTER TABLE player ADD COLUMN help_badges INTEGER NOT NULL DEFAULT 0;
