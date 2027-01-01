#!/usr/bin/env bash
# DP1: start (or update) the stack on the server. Run as root, on boot by apartmentledger.service
# and by the deploy workflow through SSM Run Command:
#
#   start.sh <staging|prod> [backend image]
#
# 1. Reads every /apartmentledger/<env>/* SSM parameter with the instance role (SecureStrings
#    decrypted) into env files in a root-only folder on tmpfs (/run is tmpfs on Amazon Linux 2023),
#    so no secret is written to the repository or to normal disk. Rebooting wipes them; this script
#    recreates them on boot.
# 2. Runs `docker compose up -d` (with the staging-db profile on staging). On production servers,
#    where the boot script sets TRUSTED_PROXY_CIDR in /etc/apartmentledger.env, docker-compose.lb.yml
#    is added: no local Redis, and plain HTTP behind the load balancer.
#
# Parameter names are the variable names (e.g. /apartmentledger/prod/JWT_SECRET). Values must be
# one line and must not contain a single quote. A few are not given to the backend:
#   DB_ROOT_USER, DB_ROOT_PASSWORD  staging Postgres superuser (db.env only)
#   GHCR_READ_TOKEN                 optional, to pull a private image (docker login only)
#   ACME_EMAIL, APP_DOMAIN, API_DOMAIN, SITE_DOMAIN, FIREBASE_AUTH_DOMAIN  Caddy (caddy.env)
set -euo pipefail

ENV_NAME="${1:?usage: start.sh <staging|prod> [backend image]}"
case "$ENV_NAME" in staging|prod) ;; *) echo "env must be staging or prod" >&2; exit 2 ;; esac

REGION="${AWS_REGION:-ap-south-1}"
BASE=/opt/apartmentledger
ENV_DIR=/run/apartmentledger
IMAGE_FILE="$BASE/backend-image"
# The real release folder, not the "current" symlink: see the note at "start" below.
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"

[ "$(id -u)" -eq 0 ] || { echo "run as root" >&2; exit 1; }

# The backend image: from the argument (a deploy), else the last one deployed (a reboot).
if [ -n "${2:-}" ]; then
  printf '%s\n' "$2" > "$IMAGE_FILE"
fi
[ -s "$IMAGE_FILE" ] || { echo "no backend image yet: run a deploy first" >&2; exit 1; }
BACKEND_IMAGE="$(cat "$IMAGE_FILE")"

# --- secrets to tmpfs -------------------------------------------------------------------------
install -d -m 700 -o root -g root "$ENV_DIR"
if [ "$(findmnt -n -o FSTYPE --target "$ENV_DIR")" != "tmpfs" ]; then
  echo "$ENV_DIR is not on tmpfs; refusing to write secrets to disk" >&2
  exit 1
fi
umask 077

RAW="$(mktemp "$ENV_DIR/.params.XXXXXX")"
trap 'rm -f "$RAW" "$ENV_DIR"/.*.tmp' EXIT

# JSON, not text: values may contain spaces or tabs. The CLI pages through every parameter.
aws ssm get-parameters-by-path \
  --region "$REGION" \
  --path "/apartmentledger/$ENV_NAME/" \
  --recursive --with-decryption \
  --query 'Parameters[].[Name,Value]' --output json > "$RAW"

python3 - "$RAW" "$ENV_DIR" <<'PY'
import json, os, re, sys
raw, out = sys.argv[1], sys.argv[2]
params = {name.rsplit('/', 1)[-1]: value for name, value in json.load(open(raw))}
for key, value in params.items():
    if not re.fullmatch(r'[A-Z][A-Z0-9_]*', key):
        sys.exit(f'bad parameter name: {key}')
    if '\n' in value or "'" in value:
        sys.exit(f'{key}: values must be one line without single quotes')

missing = [k for k in ('JWT_SECRET', 'REDIS_PASSWORD', 'POSTGRES_HOST', 'POSTGRES_PASSWORD', 'APP_DOMAIN', 'API_DOMAIN', 'SITE_DOMAIN') if not params.get(k)]
if os.environ.get('TRUSTED_PROXY_CIDR'):
    missing += [k for k in ('REDIS_HOST', 'REDIS_SSL') if not params.get(k)]
if missing:
    sys.exit('missing parameters: ' + ', '.join(missing))

CADDY = {'ACME_EMAIL', 'APP_DOMAIN', 'API_DOMAIN', 'SITE_DOMAIN', 'FIREBASE_AUTH_DOMAIN'}
NOT_FOR_APP = {'DB_ROOT_USER', 'DB_ROOT_PASSWORD', 'GHCR_READ_TOKEN', 'ACME_EMAIL'}

def write(name, items):
    path = os.path.join(out, name)
    tmp = path + '.tmp'
    # Single quotes: Compose reads the value literally (no $ expansion).
    with open(os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), 'w') as f:
        for k, v in sorted(items.items()):
            f.write(f"{k}='{v}'\n")
    os.replace(tmp, path)

write('app.env', {k: v for k, v in params.items() if k not in NOT_FOR_APP})
write('caddy.env', {k: v for k, v in params.items() if k in CADDY})
write('redis.env', {'REDIS_PASSWORD': params.get('REDIS_PASSWORD', '')})
db = {}
if 'DB_ROOT_USER' in params:
    db = {'POSTGRES_USER': params['DB_ROOT_USER'], 'POSTGRES_PASSWORD': params.get('DB_ROOT_PASSWORD', ''),
          'POSTGRES_DB': params.get('POSTGRES_DB', 'apartmentledger')}
write('db.env', db)
PY

# --- optional private image pull --------------------------------------------------------------
TOKEN="$(python3 -c 'import json,sys; print(dict((n.rsplit("/",1)[-1],v) for n,v in json.load(open(sys.argv[1]))).get("GHCR_READ_TOKEN",""))' "$RAW")"
if [ -n "$TOKEN" ]; then
  OWNER="${BACKEND_IMAGE#ghcr.io/}"; OWNER="${OWNER%%/*}"
  printf '%s' "$TOKEN" | docker login ghcr.io -u "$OWNER" --password-stdin >/dev/null
fi
unset TOKEN
case "$BACKEND_IMAGE" in
  *.dkr.ecr.*.amazonaws.com/*)
    aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "${BACKEND_IMAGE%%/*}" >/dev/null ;;
esac
rm -f "$RAW"

# --- start ------------------------------------------------------------------------------------
FILES=(-f docker-compose.yml)
[ -n "${TRUSTED_PROXY_CIDR:-}" ] && FILES+=(-f docker-compose.lb.yml)
PROFILE=()
[ "$ENV_NAME" = "staging" ] && PROFILE=(--profile staging-db)

# Docker resolves a bind mount's symlinks once, when it creates the container, and `compose up`
# only recreates a container whose settings changed. Mounting ".../current/web" therefore kept
# Caddy on the first release's web app and site forever. Mounting the real release folder changes
# the mount on every deploy, so Compose recreates Caddy and it serves the new files (and Caddyfile).
# The project name is "name:" in docker-compose.yml. Never override it here: another name is a
# second stack, with its own empty database, that cannot take ports 80 and 443 from the first.
RELEASE_DIR="$(readlink -f "$BASE/current")"
export BACKEND_IMAGE AL_ENV_DIR="$ENV_DIR" AL_RELEASE_DIR="$RELEASE_DIR"
cd "$HERE"

# The 20 Dec 2026 release did override it, with "deploy", and left that second stack running.
# Remove its containers. Its volumes are kept (no -v). Does nothing once they are gone.
if [ -n "$(docker ps -aq --filter label=com.docker.compose.project=deploy)" ]; then
  docker compose -p deploy -f docker-compose.yml --profile staging-db down
fi

docker compose "${FILES[@]}" "${PROFILE[@]}" pull --quiet
docker compose "${FILES[@]}" "${PROFILE[@]}" up -d --remove-orphans
docker image prune -f >/dev/null
# prune leaves tagged images, and every deploy brings a new tag, so old backends would fill the disk. Keep the running
# one and the newest other one; older ones can be pulled again. A failure here must not fail a deploy that has started.
REPO="${BACKEND_IMAGE%%@*}"; REPO="${REPO%:*}"
docker image ls "$REPO" --format '{{.Repository}}:{{.Tag}}' \
  | awk -v keep="$BACKEND_IMAGE" '!/<none>/ && $0 != keep && ++n > 1' \
  | xargs -r docker image rm >/dev/null || echo "some old backend images could not be removed" >&2
echo "started $ENV_NAME with $BACKEND_IMAGE"
