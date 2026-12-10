#!/usr/bin/env bash
# 비밀 값 파일(vm.env)을 이 VM 안에서 만든다. 값은 화면에 찍지 않고 파일(권한 600)에만 쓴다.
# 사용: bash deploy/scripts/04-make-env.sh [파일경로, 기본 ./vm.env]
# 만든 뒤 `cat vm.env`로 읽어 **비밀번호 관리자에 따로 보관**한다 (CRYPTO_KEY·HMAC_KEY는 잃으면 전화번호를 못 읽는다).
set -euo pipefail
out="${1:-./vm.env}"
[ -e "$out" ] && { echo "$out 가 이미 있어 덮어쓰지 않습니다. 지우고 다시 실행하세요."; exit 1; }
umask 077

# 8자 이상 영문+숫자 (로그인 초기 비밀번호 조건)
pw() { while :; do p=$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 16); echo "$p" | grep -q '[A-Za-z]' && echo "$p" | grep -q '[0-9]' && { echo "$p"; return; }; done; }

{
  echo "DB_PASSWORD=$(pw)"
  echo "DB_ROOT_PASSWORD=$(pw)"
  echo "JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')"
  echo "CRYPTO_KEY=$(openssl rand -base64 32 | tr -d '\n')"
  echo "HMAC_KEY=$(openssl rand -base64 32 | tr -d '\n')"
  echo "HQ_INITIAL_PASSWORD=$(pw)"
  echo "STORE_INITIAL_PASSWORD=$(pw)"
  echo "STAFF_INITIAL_PASSWORD=$(pw)"
  # 웹 푸시 키는 Node가 있을 때만 만든다 (없으면 알림함에만 쌓인다)
  if command -v node >/dev/null; then node "$(dirname "$0")/vapid-keys.js"; fi
} > "$out"
chmod 600 "$out"
echo "만들었습니다: $out (키 이름만 표시)"; cut -d= -f1 "$out"
echo "다음: cat $out 으로 읽어 비밀번호 관리자에 저장하세요. 이 파일은 레포에 올리지 않습니다."
grep -q '^VAPID_PUBLIC_KEY=' "$out" || echo "Node가 없어 웹 푸시 키는 만들지 않았습니다. 켜려면 node deploy/scripts/vapid-keys.js >> $out"
