-- Nieserverwaltung, Grundschema (SPEC Abschnitt 9).
-- Zeitstempel: Millisekunden seit 1970 (UTC). Tage: ISO-Datum 'YYYY-MM-DD' in Gruppenzeit.

CREATE TABLE group_settings (
    id          INTEGER PRIMARY KEY CHECK (id = 1),
    name        TEXT    NOT NULL,
    timezone    TEXT    NOT NULL,
    setup_done  INTEGER NOT NULL DEFAULT 0,
    created_at  INTEGER NOT NULL
);

CREATE TABLE counter (
    name  TEXT PRIMARY KEY,
    value INTEGER NOT NULL
);

CREATE TABLE site (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    name       TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    created_at INTEGER NOT NULL
);

CREATE TABLE office (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    site_id    INTEGER NOT NULL REFERENCES site (id),
    name       TEXT    NOT NULL COLLATE NOCASE,
    created_at INTEGER NOT NULL,
    UNIQUE (site_id, name)
);

CREATE TABLE app_user (
    id                   INTEGER PRIMARY KEY AUTOINCREMENT,
    username             TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    password_hash        TEXT    NOT NULL,
    must_change_password INTEGER NOT NULL,
    role                 TEXT    NOT NULL CHECK (role IN ('ADMIN', 'PLAYER')),
    status               TEXT    NOT NULL CHECK (status IN ('ACTIVE', 'LOCKED', 'DELETED')),
    display_name         TEXT    UNIQUE COLLATE NOCASE,
    avatar_kind          TEXT    CHECK (avatar_kind IN ('PHOTO', 'NOSE')),
    avatar_ref           TEXT,
    birth_month          INTEGER CHECK (birth_month BETWEEN 1 AND 12),
    birth_day            INTEGER CHECK (birth_day BETWEEN 1 AND 31),
    work_office_id       INTEGER REFERENCES office (id),
    work_home_office     INTEGER NOT NULL DEFAULT 0,
    badge_no             INTEGER UNIQUE,
    sworn_at             INTEGER,
    created_at           INTEGER NOT NULL
);

CREATE TABLE session (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id      INTEGER NOT NULL REFERENCES app_user (id),
    token_hash   TEXT    NOT NULL UNIQUE,
    csrf_token   TEXT    NOT NULL,
    created_at   INTEGER NOT NULL,
    expires_at   INTEGER NOT NULL,
    last_seen_at INTEGER NOT NULL
);
CREATE INDEX session_user ON session (user_id);

CREATE TABLE rule_version (
    id                    INTEGER PRIMARY KEY AUTOINCREMENT,
    version               TEXT    NOT NULL UNIQUE,
    major                 INTEGER NOT NULL,
    minor                 INTEGER NOT NULL,
    text_markdown         TEXT    NOT NULL,
    valid_from            INTEGER NOT NULL,
    created_by_request_id INTEGER
);

CREATE TABLE signature (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id         INTEGER NOT NULL REFERENCES app_user (id),
    rule_version_id INTEGER NOT NULL REFERENCES rule_version (id),
    image_png       BLOB,
    signed_at       INTEGER NOT NULL,
    kind            TEXT    NOT NULL CHECK (kind IN ('SWORN', 'RULE_VOTE', 'NEW_MAJOR'))
);

CREATE TABLE sneeze (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    case_year          INTEGER NOT NULL,
    case_seq           INTEGER NOT NULL,
    day                TEXT    NOT NULL,
    user_id            INTEGER NOT NULL REFERENCES app_user (id),
    reporter_id        INTEGER NOT NULL REFERENCES app_user (id),
    weight             INTEGER NOT NULL CHECK (weight IN (1, 2)),
    created_at         INTEGER NOT NULL,
    sneezer_office_id  INTEGER REFERENCES office (id),
    sneezer_home       INTEGER NOT NULL,
    reporter_office_id INTEGER REFERENCES office (id),
    reporter_home      INTEGER NOT NULL,
    witness_id         INTEGER REFERENCES app_user (id),
    witness_office_id  INTEGER REFERENCES office (id),
    witness_home       INTEGER,
    witness_kind       TEXT CHECK (witness_kind IN ('SAME_OFFICE', 'NEIGHBOR', 'VIDEO')),
    witnessed_at       INTEGER,
    status             TEXT    NOT NULL CHECK (status IN ('ACTIVE', 'UNDONE', 'STRUCK', 'EXPIRED')),
    UNIQUE (case_year, case_seq)
);
CREATE INDEX sneeze_day ON sneeze (day);

CREATE TABLE request (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    case_year        INTEGER NOT NULL,
    case_seq         INTEGER NOT NULL,
    kind             TEXT    NOT NULL CHECK (kind IN ('OBJECTION', 'TISSUE', 'SABOTAGE', 'FRAUD', 'RULE')),
    created_by       INTEGER NOT NULL REFERENCES app_user (id),
    created_at       INTEGER NOT NULL,
    day              TEXT,
    deadline         INTEGER NOT NULL,
    target_user_id   INTEGER REFERENCES app_user (id),
    target_sneeze_id INTEGER REFERENCES sneeze (id),
    exclusion_days   INTEGER,
    rule_title       TEXT,
    rule_text        TEXT,
    reason           TEXT    NOT NULL,
    status           TEXT    NOT NULL CHECK (status IN ('OPEN', 'ACCEPTED', 'REJECTED')),
    closed_at        INTEGER,
    UNIQUE (case_year, case_seq)
);
CREATE INDEX request_day ON request (day);

CREATE TABLE request_voter (
    request_id INTEGER NOT NULL REFERENCES request (id),
    user_id    INTEGER NOT NULL REFERENCES app_user (id),
    PRIMARY KEY (request_id, user_id)
);

CREATE TABLE vote (
    request_id INTEGER NOT NULL REFERENCES request (id),
    user_id    INTEGER NOT NULL REFERENCES app_user (id),
    yes        INTEGER NOT NULL,
    voted_at   INTEGER NOT NULL,
    PRIMARY KEY (request_id, user_id)
);

CREATE TABLE exclusion (
    user_id    INTEGER NOT NULL REFERENCES app_user (id),
    day        TEXT    NOT NULL,
    request_id INTEGER NOT NULL REFERENCES request (id),
    PRIMARY KEY (user_id, day)
);

CREATE TABLE day_closure (
    day       TEXT PRIMARY KEY,
    closed_at INTEGER NOT NULL
);

CREATE TABLE day_result (
    day       TEXT    NOT NULL,
    user_id   INTEGER NOT NULL REFERENCES app_user (id),
    raw       INTEGER NOT NULL,
    counted   INTEGER NOT NULL,
    factor    INTEGER NOT NULL,
    sabotage  INTEGER NOT NULL,
    points    INTEGER NOT NULL,
    is_winner INTEGER NOT NULL,
    PRIMARY KEY (day, user_id)
);

CREATE TABLE award (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id    INTEGER NOT NULL REFERENCES app_user (id),
    kind       TEXT    NOT NULL CHECK (kind IN ('DAY', 'WEEK', 'MONTH', 'YEAR')),
    year       INTEGER NOT NULL,
    day        TEXT,
    created_at INTEGER NOT NULL
);
CREATE INDEX award_day ON award (day);

CREATE TABLE gazette (
    day        TEXT PRIMARY KEY,
    headline   TEXT    NOT NULL,
    body_json  TEXT    NOT NULL,
    created_at INTEGER NOT NULL
);
