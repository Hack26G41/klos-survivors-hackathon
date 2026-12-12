#!/usr/bin/env bash
# Encrypts a clean baseline backup for one VM, to be sent as the assets of the
# repository release "azure-db-baseline" (see stage-baseline.sh, which decrypts it).
#
# Usage: encrypt-baseline.sh baseline.dump vm-public.pem out-dir
#   vm-public.pem  the key a deploy prints while no baseline is staged
# Writes out-dir/baseline.dump.enc and out-dir/baseline-ephemeral-public.pem.
# A fresh key pair is made for each transfer; its private half is deleted here.
set -euo pipefail
umask 077

dump=${1:?Usage: encrypt-baseline.sh baseline.dump vm-public.pem out-dir}
vm_public=${2:?vm-public.pem}
out=${3:?out-dir}
[[ $(head -c 5 "$dump") == PGDMP ]] || { printf >&2 '%s is not a PostgreSQL custom archive.\n' "$dump"; exit 1; }

mkdir -p "$out"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
openssl genpkey -algorithm X25519 -out "$work/ephemeral.pem"
openssl pkey -in "$work/ephemeral.pem" -pubout -out "$out/baseline-ephemeral-public.pem"
openssl pkeyutl -derive -inkey "$work/ephemeral.pem" -peerkey "$vm_public" -out "$work/shared.bin"
base64 -w0 "$work/shared.bin" > "$work/derived.pass"
openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt \
  -in "$dump" -out "$out/baseline.dump.enc" -pass "file:$work/derived.pass"
printf 'Wrote %s and %s\n' "$out/baseline.dump.enc" "$out/baseline-ephemeral-public.pem"
