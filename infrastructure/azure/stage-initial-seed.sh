#!/usr/bin/env bash
set -euo pipefail
umask 077

app_dir=${KLX_DEPLOY_DIR:-"$HOME/klx-learning-hub"}
seed="$app_dir/initial.dump"
private_key="$app_dir/transfer-x25519.pem"
if [[ -s "$seed" ]]; then
  printf 'Initial database archive is already staged.\n'
  exit 0
fi
if [[ ! -r "$private_key" ]]; then
  printf >&2 'The VM-only database transfer key is missing.\n'
  exit 1
fi
: "${GH_TOKEN:?GitHub Actions token is required for the private draft release}"

mkdir -p "$app_dir"
work_dir=$(mktemp -d "$app_dir/.seed-transfer.XXXXXX")
trap 'rm -rf -- "$work_dir"' EXIT

download_asset() {
  local asset_id=$1 destination=$2
  curl --fail --silent --show-error --location \
    --header "Authorization: Bearer $GH_TOKEN" \
    --header 'Accept: application/octet-stream' \
    --header 'X-GitHub-Api-Version: 2022-11-28' \
    "https://api.github.com/repos/Hack26G41/klos-survivors-hackathon/releases/assets/$asset_id" \
    --output "$destination"
}

download_asset 868256363 "$work_dir/initial.dump.enc"
download_asset 868256364 "$work_dir/ephemeral-public.pem"
(
  cd "$work_dir"
  printf '%s  %s\n' \
    '50b8f3e328f82ed46ff7d3800164d0d367c7a7c44491ed5ec490de80348580b5' initial.dump.enc \
    '4148343d1382a4d813ef315e565ac30283de437d3131ad8aaa9943d5abe949bc' ephemeral-public.pem \
    | sha256sum --check --status
)
openssl pkeyutl -derive -inkey "$private_key" \
  -peerkey "$work_dir/ephemeral-public.pem" -out "$work_dir/shared.bin"
base64 -w0 "$work_dir/shared.bin" > "$work_dir/derived.pass"
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
  -in "$work_dir/initial.dump.enc" -out "$work_dir/initial.dump" \
  -pass "file:$work_dir/derived.pass"
[[ $(head -c 5 "$work_dir/initial.dump") == PGDMP ]] || {
  printf >&2 'The decrypted file is not a PostgreSQL custom archive.\n'
  exit 1
}
mv -- "$work_dir/initial.dump" "$seed"
printf 'Staged and verified the encrypted initial database archive.\n'
