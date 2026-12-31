#!/usr/bin/env bash
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/../../.." && pwd)"
PREFIX="${PREFIX:-$ROOT/Core/Build/out/host/prefix}"
OPENSSL_BIN="${OPENSSL_BIN:?set OPENSSL_BIN to an openssl 3.5 or later binary with s_server}"
WORK="${WORK_DIR:-$ROOT/Core/Build/out/host/pqc-test}"
PORT_BASE="${PORT_BASE:-14500}"
mkdir -p "$WORK"

version="$("$OPENSSL_BIN" version | awk '{print $2}')"
case "$version" in
  3.[5-9]*|[4-9].*) ;;
  *) echo "OPENSSL_BIN is $version, 3.5 or later is required" >&2; exit 2 ;;
esac

gcc -Wall -Wextra -Werror -o "$WORK/tls_client" "$HERE/tls_client.c" \
  -I"$PREFIX/include/re" -I"$PREFIX/include" \
  "$PREFIX/lib/libre.a" "$PREFIX/lib/libssl.a" "$PREFIX/lib/libcrypto.a" \
  -lz -lresolv -lpthread -lm -ldl

openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes \
  -keyout "$WORK/key.pem" -out "$WORK/cert.pem" -days 2 \
  -subj "/CN=baresipkit-pqc" >/dev/null 2>&1

SERVER_PIDS=()
cleanup() {
  for pid in ${SERVER_PIDS[@]+"${SERVER_PIDS[@]}"}; do
    kill "$pid" 2>/dev/null || true
  done
}
trap cleanup EXIT

failures=0
port=$PORT_BASE

run_case() {
  local name="$1" expect_proto="$2" expect_key="$3"
  shift 3
  local out="$WORK/server-$name.out" rc=0 key proto
  port=$((port + 1))

  tail -f /dev/null | "$OPENSSL_BIN" s_server -accept "$port" \
    -cert "$WORK/cert.pem" -key "$WORK/key.pem" -naccept 1 -brief "$@" \
    >"$out" 2>&1 &
  SERVER_PIDS+=($!)
  sleep 1

  "$WORK/tls_client" 127.0.0.1 "$port" >"$WORK/client-$name.out" 2>&1 || rc=$?
  sleep 1

  proto="$(sed -n 's/^Protocol version: //p' "$out" | head -n1)"
  key="$(sed -n 's/^Peer Temp Key: //p' "$out" | head -n1)"

  if [[ $rc -eq 0 && "$proto" == "$expect_proto" && "$key" == $expect_key ]]; then
    printf 'PASS %-22s %s, key exchange %s\n' "$name" "$proto" "$key"
  else
    printf 'FAIL %-22s client rc=%s, protocol "%s" (want %s), key exchange "%s" (want %s)\n' \
      "$name" "$rc" "$proto" "$expect_proto" "$key" "$expect_key"
    failures=$((failures + 1))
  fi
}

echo "client: libre linked with the OpenSSL in $PREFIX/lib; server: $("$OPENSSL_BIN" version)"
run_case hybrid-offered       TLSv1.3 X25519MLKEM768 -tls1_3
run_case fallback-x25519      TLSv1.3 "X25519, *"        -tls1_3 -groups X25519
run_case fallback-p256        TLSv1.3 "ECDH, prime256v1*" -tls1_3 -groups secp256r1
run_case tls12-no-pqc         TLSv1.2 ""                 -tls1_2

if [[ $failures -ne 0 ]]; then
  echo "$failures case(s) failed" >&2
  exit 1
fi
