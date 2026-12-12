-- Vermerk „Nimmt es nicht so genau“ für eine falsche Antwort bei den Kontrollfragen der Vereidigung (SPEC 4).
ALTER TABLE app_user ADD COLUMN careless INTEGER NOT NULL DEFAULT 0;
