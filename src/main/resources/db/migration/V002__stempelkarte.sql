-- Stempelkarte statt Doppelnieser-Joker (Regelwerk 3.0, §3.4).
-- Jede Zeile ist eine eingelöste volle Karte, sie zählt an [day] als ein zusätzlicher Nieser.

CREATE TABLE stamp_redemption (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id    INTEGER NOT NULL REFERENCES app_user (id),
    day        TEXT    NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX stamp_redemption_day ON stamp_redemption (day);
