#!/usr/bin/env bash
set -euo pipefail

escape_sed_replacement() {
  printf '%s' "$1" | sed -e 's/[\&|]/\\&/g'
}

proxy_url="$(escape_sed_replacement "${RSS_BRIDGE_PROXY_URL:-}")"
http_timeout="$(escape_sed_replacement "${RSS_BRIDGE_HTTP_TIMEOUT:-15}")"
http_retries="$(escape_sed_replacement "${RSS_BRIDGE_HTTP_RETRIES:-1}")"

mkdir -p /config
sed \
  -e "s|__RSS_BRIDGE_PROXY_URL__|${proxy_url}|g" \
  -e "s|__RSS_BRIDGE_HTTP_TIMEOUT__|${http_timeout}|g" \
  -e "s|__RSS_BRIDGE_HTTP_RETRIES__|${http_retries}|g" \
  /opt/pip-studio-rss-bridge/config.ini.php.template \
  > /config/config.ini.php

exec /app/docker-entrypoint.sh
