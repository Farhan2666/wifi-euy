#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .radio-deps
fetch() {
  local name=$1 url=$2 rev=$3 dest=".radio-deps/$1"
  if [[ ! -d "$dest/.git" ]]; then
    mkdir -p "$dest"
    git -C "$dest" init -q
    git -C "$dest" remote add origin "$url"
  fi
  [[ "$(git -C "$dest" remote get-url origin)" == "$url" ]]
  git -C "$dest" fetch --depth=1 origin "$rev"
  git -C "$dest" checkout --detach "$rev"
  [[ "$(git -C "$dest" rev-parse HEAD)" == "$rev" ]]
  [[ -z "$(git -C "$dest" status --porcelain)" ]]
}
fetch libusb https://github.com/libusb/libusb.git 15a7ebb4d426c5ce196684347d2b7cafad862626
fetch devourer https://github.com/OpenIPC/devourer.git ae18ffe12653ba88b12427f1c162c457606a4bef
fetch mbedtls https://github.com/Mbed-TLS/mbedtls.git 82e69999f91126589a28b70dd75b69fbcabe2711
# The framework gitlink is pinned by the parent commit.
git -C .radio-deps/mbedtls submodule update --init --depth=1 framework
[[ -z "$(git -C .radio-deps/mbedtls status --porcelain)" ]]
