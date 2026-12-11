#!/bin/bash
# Integration test against local TLS server and CONNECT proxy, no external hosts.
# Usage: test/integration.sh <sslpoke.jar>   (JAVA and KEYTOOL select the JVM under test)
set -euo pipefail

jar=$(realpath "$1")
java=${JAVA:-java}
keytool=${KEYTOOL:-keytool}
testdir=$(dirname "$(realpath "$0")")
tmp=$(mktemp -d)
pids=()
cleanup() {
    for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
    rm -rf "$tmp"
}
trap cleanup EXIT
cd "$tmp"

free_port() {
    python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])'
}
wait_port() {
    for _ in $(seq 50); do
        (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null && return 0
        sleep 0.1
    done
    echo "port $1 did not open" >&2
    return 1
}

failed=0
# expect <exit code|any> <output regex> <args...>
expect() {
    local want=$1 pattern=$2 rc=0
    shift 2
    "$java" "$@" > out.txt 2>&1 || rc=$?
    if { [ "$want" = any ] || [ "$rc" = "$want" ]; } && grep -Eq -- "$pattern" out.txt; then
        echo "ok:   $*"
    else
        echo "FAIL: $* (exit $rc, want $want, pattern '$pattern')"
        sed 's/^/      /' out.txt
        failed=1
    fi
}

openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=sslpoke test CA" \
    -keyout ca.key -out ca.pem 2>/dev/null
openssl req -newkey rsa:2048 -nodes -subj "/CN=localhost" -keyout server.key -out server.csr 2>/dev/null
openssl x509 -req -in server.csr -CA ca.pem -CAkey ca.key -CAcreateserial -days 1 \
    -extfile <(printf 'subjectAltName=DNS:localhost\n') -out server.pem 2>/dev/null
"$keytool" -importcert -noprompt -alias ca -file ca.pem -keystore trust.p12 \
    -storetype PKCS12 -storepass changeit > /dev/null 2>&1
trust=(-Djavax.net.ssl.trustStore="$tmp/trust.p12" -Djavax.net.ssl.trustStoreType=PKCS12
       -Djavax.net.ssl.trustStorePassword=changeit)

tls_port=$(free_port)
openssl s_server -quiet -accept "127.0.0.1:$tls_port" -cert server.pem -key server.key -www \
    > /dev/null 2>&1 &
pids+=($!)
proxy_port=$(free_port)
python3 "$testdir/connect_proxy.py" "$proxy_port" &
pids+=($!)
wait_port "$tls_port"
wait_port "$proxy_port"

expect 2 '^Usage: '                 -jar "$jar"
expect 2 '^Invalid port'            -jar "$jar" localhost nope
expect 0 '^sslpoke [0-9a-f]'        -jar "$jar" --version
expect 0 'subject: CN=localhost'    "${trust[@]}" -jar "$jar" localhost "$tls_port"
expect 0 'Trusted certs: 1$'        "${trust[@]}" -jar "$jar" localhost "$tls_port"
expect 0 "Trust store: +$tmp/trust.p12" "${trust[@]}" -jar "$jar" localhost "$tls_port"
expect 1 'PKIX path building failed' -jar "$jar" localhost "$tls_port"
expect 1 'No subject alternative names matching IP address 127.0.0.1' \
                                    "${trust[@]}" -jar "$jar" 127.0.0.1 "$tls_port"
expect 0 'Successfully connected'   "${trust[@]}" -Dhttps.proxyHost=127.0.0.1 \
                                    -Dhttps.proxyPort="$proxy_port" -jar "$jar" localhost "$tls_port"
expect 0 "Using proxy: 127.0.0.1:$proxy_port" "${trust[@]}" -Dhttps.proxyHost=127.0.0.1 \
                                    -Dhttps.proxyPort="$proxy_port" -jar "$jar" localhost "$tls_port"
# the JVM falls back to its default trust store, so the exit code depends on the JVM
expect any 'WARNING: +trust store /nonexistent is not a readable file' \
                                    -Djavax.net.ssl.trustStore=/nonexistent -jar "$jar" localhost "$tls_port"
expect 1 'Connection refused'       "${trust[@]}" -jar "$jar" localhost "$(free_port)"

exit $failed
