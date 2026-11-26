#!/bin/sh
# Synthetic demo data with ledger rules: the demo organizations, their members and their wallets,
# created through the API as the demo owner so that the same rules apply to them as to everything
# else. The people come first from demo-data.sql. Every name is fictional; the story is set in
# Medellín. Safe to repeat: whatever exists already is left as it is. Needs curl and jq.
set -eu

API="${LEDGER_PANEL_URL:-http://127.0.0.1:8701}/api/v1"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
JAR="$WORK/cookies"
BODY="$WORK/body"
: > "$JAR"

# request METHOD PATH [JSON [ORGANIZATION_ID]]: prints the HTTP status and leaves the body in $BODY.
request() {
    method=$1 path=$2 json=${3:-} organization=${4:-}
    xsrf=$(awk '$6 == "XSRF-TOKEN" { token = $7 } END { print token }' "$JAR")
    set -- --silent --show-error --cookie "$JAR" --cookie-jar "$JAR" --output "$BODY" --write-out '%{http_code}' \
        --request "$method" --header 'Accept: application/json' --header "X-XSRF-TOKEN: $xsrf"
    if [ -n "$json" ]; then
        set -- "$@" --header 'Content-Type: application/json' --data "$json"
    fi
    if [ -n "$organization" ]; then
        set -- "$@" --header "Organization-Id: $organization"
    fi
    curl "$@" "$API$path"
}

# expect STATUS WANTED [PROBLEM]: anything else stops the script. A 409 with the named problem type
# means the record exists already, which is what a repeated run finds.
expect() {
    if [ "$1" = "$2" ]; then
        return 0
    fi
    if [ "$1" = 409 ] && [ -n "${3:-}" ] && jq -e --arg type "$3" '.type | endswith("#" + $type)' "$BODY" > /dev/null; then
        return 0
    fi
    echo "Demo data: the API answered $1 where $2 was expected:" >&2
    cat "$BODY" >&2
    echo >&2
    exit 1
}

# organization NAME: prints the identifier of the demo owner's organization of that name, creating it if needed.
organization() {
    expect "$(request GET /organizations)" 200
    id=$(jq -r --arg name "$1" 'first(.items[] | select(.name == $name) | .id) // empty' "$BODY")
    if [ -z "$id" ]; then
        expect "$(request POST /organizations "$(jq -n --arg name "$1" '{name: $name}')")" 201
        id=$(jq -r .id "$BODY")
    fi
    printf '%s\n' "$id"
}

member() { # ORGANIZATION_ID EMAIL ROLE
    expect "$(request POST /organization/members "$(jq -n --arg email "$2" --arg role "$3" '{email: $email, role: $role}')" "$1")" \
        201 already-a-member
}

wallet() { # ORGANIZATION_ID HOLDER_KIND EXTERNAL_REFERENCE HOLDER_NAME
    json=$(jq -n --arg kind "$2" --arg reference "$3" --arg name "$4" \
        '{holder: {kind: $kind, externalReference: $reference, name: $name}, currency: "COP"}')
    expect "$(request POST /wallets "$json" "$1")" 201 wallet-already-exists
}

expect "$(request GET /auth/csrf)" 204
expect "$(request POST /auth/login '{"email":"demo@example.com","password":"password"}')" 200

WALLET=$(organization "Demo Wallet SAS")
MARKETPLACE=$(organization "Demo Marketplace SAS")

member "$WALLET" admin@example.com admin
member "$WALLET" operator@example.com operator
member "$WALLET" viewer@example.com viewer

wallet "$WALLET" customer CUS-0001 "Camila Ospina"
wallet "$WALLET" customer CUS-0002 "Andrés Vélez"
wallet "$WALLET" customer CUS-0003 "Laura Mejía"
wallet "$WALLET" customer CUS-0004 "Julián Cardona"
wallet "$WALLET" merchant MER-0001 "Panadería Demo Laureles"
wallet "$WALLET" merchant MER-0002 "Ferretería Demo Belén"

wallet "$MARKETPLACE" merchant MER-0001 "Flores Demo Santa Elena"
wallet "$MARKETPLACE" merchant MER-0002 "Café Demo Manila"

expect "$(request POST /auth/logout)" 204
