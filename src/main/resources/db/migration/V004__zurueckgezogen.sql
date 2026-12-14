-- Status WITHDRAWN: eine Selbstmeldung, die vor der Bestätigung zurückgezogen wurde (SPEC 5.3).
-- SQLite kann einen CHECK-Constraint nicht ändern, deshalb wird die Tabelle nach dem Muster der SQLite-Doku
-- umgebaut: neue Tabelle, Daten kopieren, alte löschen, umbenennen, Index neu anlegen. Der Migrator läuft ohne
-- PRAGMA foreign_keys, Verweise aus request.target_sneeze_id zeigen danach auf die neue Tabelle gleichen Namens.

CREATE TABLE sneeze_neu (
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
    status             TEXT    NOT NULL CHECK (status IN ('ACTIVE', 'UNDONE', 'STRUCK', 'EXPIRED', 'WITHDRAWN')),
    UNIQUE (case_year, case_seq)
);

INSERT INTO sneeze_neu (id, case_year, case_seq, day, user_id, reporter_id, weight, created_at, sneezer_office_id,
                        sneezer_home, reporter_office_id, reporter_home, witness_id, witness_office_id, witness_home,
                        witness_kind, witnessed_at, status)
SELECT id, case_year, case_seq, day, user_id, reporter_id, weight, created_at, sneezer_office_id,
       sneezer_home, reporter_office_id, reporter_home, witness_id, witness_office_id, witness_home,
       witness_kind, witnessed_at, status
FROM sneeze;

-- Den AUTOINCREMENT-Stand übernehmen, damit IDs gelöschter Nieser (Rückgängig) nicht neu vergeben werden.
DELETE FROM sqlite_sequence WHERE name = 'sneeze_neu';
INSERT INTO sqlite_sequence (name, seq) SELECT 'sneeze_neu', seq FROM sqlite_sequence WHERE name = 'sneeze';

DROP TABLE sneeze;
ALTER TABLE sneeze_neu RENAME TO sneeze;
CREATE INDEX sneeze_day ON sneeze (day);
