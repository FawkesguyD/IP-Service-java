#!/usr/bin/env bash
set -euo pipefail

url="${1:-http://127.0.0.1:8000}"
curl -fsS --retry 15 --retry-delay 1 --retry-connrefused --max-time 5 \
  "$url/health" | jq -e 'select(. == {"status":"ok"})'
curl -fsS "$url/network?cidr=192.168.1.15/24" | \
  jq -e 'select(.cidr == "192.168.1.0/24" and .hosts == 254)'
curl -fsS "$url/network?cidr=::/0" | \
  grep -F '"addresses":340282366920938463463374607431768211456'
status=$(curl -sS -o /dev/null -w '%{http_code}' "$url/network?cidr=bad")
test "$status" = 422
curl -fsS "$url/metrics" | grep -E '^ip_requests_total\{route="/network",status="422"\} [1-9]'
