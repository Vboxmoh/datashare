#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKEND_DIR="$ROOT_DIR/backend"
FRONTEND_DIR="$ROOT_DIR/frontend"
ENV_FILE="$BACKEND_DIR/.env"

echo "1/4 - Configuration (backend/.env)"
if [ -f "$ENV_FILE" ]; then
  echo "      backend/.env existe déjà : conservé tel quel."
else
  JWT_SECRET="$(openssl rand -base64 32)"
  DB_PASSWORD="$(openssl rand -hex 16)"
  awk -v secret="$JWT_SECRET" -v password="$DB_PASSWORD" '
    /^JWT_SECRET=/ { print "JWT_SECRET=" secret; next }
    /^POSTGRES_PASSWORD=/ { print "POSTGRES_PASSWORD=" password; next }
    { print }
  ' "$BACKEND_DIR/.env.example" > "$ENV_FILE"
  echo "      backend/.env créé, avec un secret JWT et un mot de passe de base générés aléatoirement."
fi

DB_USER="$(grep '^POSTGRES_USER=' "$ENV_FILE" | cut -d '=' -f 2 | tr -d '\r')"
DB_NAME="$(grep '^POSTGRES_DB=' "$ENV_FILE" | cut -d '=' -f 2 | tr -d '\r')"

echo "2/4 - Base de données PostgreSQL (Docker Compose)"
cd "$BACKEND_DIR"
docker compose up -d
for attempt in $(seq 1 30); do
  if docker compose exec -T postgres pg_isready -U "$DB_USER" -d "$DB_NAME" > /dev/null 2>&1; then
    echo "      PostgreSQL est prêt : base « $DB_NAME » créée avec le schéma de db/init/01-schema.sql."
    break
  fi
  if [ "$attempt" -eq 30 ]; then
    echo "      PostgreSQL ne répond pas après 30 secondes : vérifier Docker Desktop." >&2
    exit 1
  fi
  sleep 1
done

echo "3/4 - Dépendances du back (Maven)"
./mvnw -q -DskipTests compile

echo "4/4 - Dépendances du front (npm)"
cd "$FRONTEND_DIR"
npm ci

echo ""
echo "Installation terminée. Pour lancer DataShare :"
echo "  API   : cd backend && ./mvnw spring-boot:run     -> http://localhost:8080"
echo "  Front : cd frontend && npx ng serve              -> http://localhost:4200"