#!/usr/bin/env bash
# Stages the clean baseline backup (a fresh load of the organiser's files) on the VM,
# for reset-baseline.sh. Runs on every deploy and changes nothing once it is staged.
#
# The backup travels like the initial one (stage-initial-seed.sh): encrypted to the
# VM's own transfer key, as assets of the repository release "azure-db-baseline".
# Only this VM can decrypt it. Delete the release assets once a deploy has staged it.
# Until the release exists, this prints the VM's public key so a backup can be sent.
set -euo pipefail
umask 077

app_dir=${KLX_DEPLOY_DIR:-"$HOME/klx-learning-hub"}
baseline="$app_dir/baseline.dump"
private_key="$app_dir/transfer-x25519.pem"
repo=${GITHUB_REPOSITORY:-Hack26G41/klos-survivors-hackathon}
api="https://api.github.com/repos/$repo"

if [[ -s "$baseline" ]]; then
  printf 'Clean baseline backup is already staged.\n'
  exit 0
fi
if [[ ! -r "$private_key" ]]; then
  printf 'No VM transfer key, so no clean baseline backup can be staged.\n'
  exit 0
fi
: "${GH_TOKEN:?GitHub Actions token is required to read the release}"

work_dir=$(mktemp -d "$app_dir/.baseline-transfer.XXXXXX")
trap 'rm -rf -- "$work_dir"' EXIT
gh_api() {
  curl --fail --silent --show-error --location \
    --header "Authorization: Bearer $GH_TOKEN" \
    --header 'X-GitHub-Api-Version: 2022-11-28' "$@"
}

status=$(gh_api --output "$work_dir/release.json" --write-out '%{http_code}' \
  --header 'Accept: application/vnd.github+json' "$api/releases/tags/azure-db-baseline" 2>/dev/null || true)
if [[ "$status" != 200 ]]; then
  printf 'No clean baseline backup staged yet. To send one, encrypt it to this VM public key:\n'
  openssl pkey -in "$private_key" -pubout
  exit 0
fi

asset_id() {
  python3 -c 'import json,sys
ids=[a["id"] for a in json.load(open(sys.argv[1]))["assets"] if a["name"]==sys.argv[2]]
print(ids[0] if ids else "")' "$work_dir/release.json" "$1"
}
dump_id=$(asset_id baseline.dump.enc)
peer_id=$(asset_id baseline-ephemeral-public.pem)
if [[ -z "$dump_id" || -z "$peer_id" ]]; then
  printf 'The azure-db-baseline release has no backup assets. Nothing staged.\n'
  exit 0
fi
for pair in "$dump_id baseline.dump.enc" "$peer_id ephemeral-public.pem"; do
  set -- $pair
  gh_api --header 'Accept: application/octet-stream' "$api/releases/assets/$1" --output "$work_dir/$2"
done

openssl pkeyutl -derive -inkey "$private_key" \
  -peerkey "$work_dir/ephemeral-public.pem" -out "$work_dir/shared.bin"
base64 -w0 "$work_dir/shared.bin" > "$work_dir/derived.pass"
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
  -in "$work_dir/baseline.dump.enc" -out "$work_dir/baseline.dump" \
  -pass "file:$work_dir/derived.pass"
[[ $(head -c 5 "$work_dir/baseline.dump") == PGDMP ]] || {
  printf >&2 'The decrypted baseline is not a PostgreSQL custom archive.\n'
  exit 1
}
mv -- "$work_dir/baseline.dump" "$baseline"
printf 'Staged the clean baseline backup. reset-baseline.sh checks it again before using it.\n'
