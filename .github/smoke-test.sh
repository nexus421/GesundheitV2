#!/usr/bin/env bash
# Startet das Fat-JAR mit leerem Datenverzeichnis, wartet auf /healthz und prüft den Erststart:
# Initialpasswort im Log, Anmeldeseite erreichbar, Sicherheits-Header gesetzt. Aufruf: smoke-test.sh <jar>
set -euo pipefail

jar="$1"
port=18085
data="$(mktemp -d)"
log="$data/server.log"

java -jar "$jar" --port "$port" --host 127.0.0.1 --data-dir "$data" > "$log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; rm -rf "$data"' EXIT

for _ in $(seq 1 60); do
  if curl -fsS "http://127.0.0.1:$port/healthz" > /dev/null 2>&1; then break; fi
  if ! kill -0 "$pid" 2>/dev/null; then cat "$log"; echo "::error::Server ist beim Start beendet"; exit 1; fi
  sleep 1
done

test "$(curl -fsS "http://127.0.0.1:$port/healthz")" = "ok"
grep -q "Initialpasswort für 'admin'" "$log" || { cat "$log"; echo "::error::Kein Initialpasswort im Log"; exit 1; }
curl -fsS "http://127.0.0.1:$port/anmelden" | grep -q "Anmeldung"
curl -fsS -D - -o /dev/null "http://127.0.0.1:$port/anmelden" | grep -qi "^content-security-policy: default-src 'self'"
test -f "$data/nieserverwaltung.db"
echo "Rauchtest bestanden"
