#!/bin/sh
# Run from a fresh bundle with: sh ops/deploy-vps.sh <public IPv4>
set -eu
cd "$(dirname "$0")/.."
umask 077
if [ "$(id -u)" != 0 ] && ! docker info >/dev/null 2>&1; then
  exec sudo sh ops/deploy-vps.sh "$@"
fi
if [ ! -f ops/.env ]; then
  ip=${1:?Supply the public IPv4 address of this VPS on first deployment}
  printf '%s\n' "$ip" | awk -F. 'NF != 4 {exit 1} {for(i=1;i<=4;i++) if ($i !~ /^[0-9]+$/ || $i > 255) exit 1}' ||
    { echo "Invalid IPv4 address" >&2; exit 1; }
  tmp=$(mktemp ops/.env.XXXXXX)
  trap 'rm -f "$tmp"' EXIT
  for key in N1_DB_PASSWORD APP_RUN_PASSWORD ACCESS_TOKEN_SECRET TURN_SECRET; do
    secret=$(od -An -N32 -tx1 /dev/urandom | tr -d '[:space:]')
    [ "${#secret}" -eq 64 ] || exit 1
    printf '%s=%s\n' "$key" "$secret" >> "$tmp"
  done
  printf 'TURN_EXTERNAL_IP=%s\nTURN_PORT=62199\nTURN_MIN_PORT=62158\nTURN_MAX_PORT=62198\nPUSH_PROVIDER=disabled\n' "$ip" >> "$tmp"
  ln "$tmp" ops/.env
  echo "Created ops/.env. Keep a secure backup before moving the database."
elif [ "$#" -gt 0 ] && ! grep -Fxq "TURN_EXTERNAL_IP=$1" ops/.env; then
  echo "Existing ops/.env preserved. Set TURN_EXTERNAL_IP in that file first." >&2
  exit 1
fi
# Keep Docker from creating a directory at the optional credential file path.
if [ ! -e ops/fcm-service-account.json ]; then
  : > ops/fcm-service-account.json
fi
if grep -Eq '^PUSH_PROVIDER=fcm[[:space:]]*$' ops/.env; then
  test -s ops/fcm-service-account.json || { echo "Missing FCM service account" >&2; exit 1; }
  if [ "$(id -u)" = 0 ]; then
    chown root:1000 ops/fcm-service-account.json
    chmod 440 ops/fcm-service-account.json
  fi
fi
compose() {
  docker compose -p luan-backend -f infra/compose.app.yml -f infra/compose.vps.yml --env-file ops/.env "$@"
}
chmod 644 ops/reset-delivery.mjs ops/fcm-token-provider.mjs
compose build server
compose up -d --wait --wait-timeout 120 postgres turn
gateway=$(docker network inspect luan-backend_default --format '{{(index .IPAM.Config 0).Gateway}}')
test -n "$gateway"
export TRUSTED_PROXY_CIDRS="$gateway/32"
compose up -d --no-build --wait --wait-timeout 120
