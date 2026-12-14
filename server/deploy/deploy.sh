#!/usr/bin/env bash
# Puts the Wick server on a VPS that already runs Docker and a shared Caddy. Run from wick/server:
#   WICK_DOMAIN=wick.example.com deploy/deploy.sh
#   WICK_HOST=other WICK_DOMAIN=x.example.com deploy/deploy.sh
# 1. rsyncs the code to /opt/wick/app.
# 2. First time only: writes the server's .env from the local one (mode 600).
# 3. Builds the image and (re)starts the container on 127.0.0.1:7733.
# 4. First time only: adds the site to the shared Caddyfile (backup, validate, restart).
# 5. Checks /health through the public name.
# The domain needs an A record to the box before Caddy can get a certificate.
set -euo pipefail
host="${WICK_HOST:-edu-server}"
domain="${WICK_DOMAIN:?set WICK_DOMAIN to the public host name}"
dir=/opt/wick
cd "$(dirname "$0")/.."
ssh_() { ssh -o BatchMode=yes -o ConnectTimeout=15 "$host" "$@"; }

echo "== code to $host:$dir"
ssh_ "mkdir -p $dir/app"
rsync -az --delete --exclude .git --exclude node_modules --exclude .env --exclude '.env.*' --include .env.example --exclude .DS_Store ./ "$host:$dir/app/"

if ! ssh_ "test -f $dir/.env"; then
  echo "== first deploy: server .env"
  grep -qE '^COINGECKO_API_KEY=.+' .env || { echo "local .env has no COINGECKO_API_KEY" >&2; exit 1; }
  # SITE_URL is the name the wallet shows and the sign in message is bound to; ANDROID_CERT_SHA256 lets a wallet verify the APK.
  { grep -E '^(COINGECKO_API_KEY|COINGECKO_PLAN|SOLANA_RPC_URL|JUPITER_API_KEY|ANTHROPIC_API_KEY|ASK_MODEL|REPO_URL|SKR_MINT|ANDROID_CERT_SHA256|GAIAN_API_KEY|GAIAN_API_SECRET|GAIAN_BASE_URL|SESSION_SECRET)=' .env; echo "SITE_URL=https://$domain"; echo "PORT=7733"; } | ssh_ "umask 077; cat > $dir/.env"
fi

echo "== image and container"
ssh_ "cd $dir/app && docker build -q -f deploy/Dockerfile -t wick-server:latest . >/dev/null \
  && (docker rm -f wick-server >/dev/null 2>&1 || true) \
  && docker run -d --name wick-server --restart unless-stopped --env-file $dir/.env -p 127.0.0.1:7733:7733 wick-server:latest >/dev/null \
  && docker image prune -f --filter label=app=wick-server >/dev/null"

echo "== caddy"
block=$(grep -v '^#' deploy/wick.caddy | sed "s/wick.example.com/$domain/")
ssh_ bash -s <<EOS
set -euo pipefail
f=/etc/caddy/Caddyfile
if grep -q '^$domain ' \$f; then echo 'site already in the Caddyfile'; exit 0; fi
cp \$f \$f.bak-wick-\$(date +%Y%m%d%H%M%S)
cp \$f /tmp/Caddyfile.wick
cat >> /tmp/Caddyfile.wick <<'BLOCK'

# Wick: API and public pages
$block
BLOCK
caddy validate --config /tmp/Caddyfile.wick --adapter caddyfile >/dev/null 2>&1
cp /tmp/Caddyfile.wick \$f
systemctl restart caddy
echo 'site added, caddy restarted'
EOS

echo "== check"
sleep 4
curl -fsS -m 20 "https://$domain/health" && echo
