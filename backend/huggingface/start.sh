#!/bin/sh
# Starts the backend on a free Hugging Face Space (Docker): no credit card, no secrets to paste.
# Hugging Face blocks outgoing database connections (port 5432), so PostgreSQL runs inside the same container.
# The database starts empty on every restart and Flyway reloads the tables and the synthetic demo data.
set -e
PGBIN=$(ls -d /usr/lib/postgresql/*/bin | tail -1)
PGDATA=/tmp/pgdata
rm -rf "$PGDATA"
"$PGBIN/initdb" -D "$PGDATA" -U clinic --auth=trust -E UTF8 >/tmp/initdb.log
"$PGBIN/pg_ctl" -D "$PGDATA" -o "-k /tmp -c listen_addresses=localhost -p 5432" -l /tmp/postgres.log -w start
"$PGBIN/createdb" -h localhost -p 5432 -U clinic clinic

export DB_URL="jdbc:postgresql://localhost:5432/clinic"
export DB_USERNAME=clinic
export DB_PASSWORD=clinic
# A fresh random signing key unless one is set in the Space's secrets (users log in again after a restart)
export JWT_SECRET="${JWT_SECRET:-$(head -c 48 /dev/urandom | base64 | tr -d '\n')}"
export FLYWAY_LOCATIONS="${FLYWAY_LOCATIONS:-classpath:db/migration,classpath:db/demo}"
export DSS_DEMO_MODE="${DSS_DEMO_MODE:-true}"
export APP_TIME_ZONE="${APP_TIME_ZONE:-Africa/Cairo}"
export CORS_ORIGINS="${CORS_ORIGINS:-http://localhost:3000}"

exec java -XX:MaxRAMPercentage=60 -jar /app/app.jar --server.port="${PORT:-7860}"
