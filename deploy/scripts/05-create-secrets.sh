#!/usr/bin/env bash
# 쿠버네티스 Secret 만들기. 값은 파일에서 읽고 화면에 찍지 않는다.
# 사용: bash deploy/scripts/05-create-secrets.sh [vm.env 경로] [offsite.env 경로(선택)]
#   offsite.env 키: OCI_NAMESPACE OCI_REGION OCI_BUCKET OCI_ACCESS_KEY OCI_SECRET_KEY (VM 밖 백업용, 없으면 건너뜀)
set -euo pipefail
env_file="${1:-./vm.env}"
offsite_file="${2:-}"
ns=store-crm

for k in DB_PASSWORD DB_ROOT_PASSWORD JWT_SECRET CRYPTO_KEY HMAC_KEY HQ_INITIAL_PASSWORD STORE_INITIAL_PASSWORD STAFF_INITIAL_PASSWORD; do
  v=$(grep -E "^${k}=" "$env_file" | head -1 | cut -d= -f2-)
  [ -n "$v" ] || { echo "$env_file 에 $k 값이 없습니다"; exit 1; }
done

kubectl get ns "$ns" >/dev/null 2>&1 || kubectl create ns "$ns"
kubectl -n "$ns" create secret generic app-env --from-env-file="$env_file" --dry-run=client -o yaml | kubectl apply -f -
echo "Secret app-env 준비됨"

if [ -n "$offsite_file" ]; then
  kubectl -n "$ns" create secret generic offsite-backup --from-env-file="$offsite_file" --dry-run=client -o yaml | kubectl apply -f -
  echo "Secret offsite-backup 준비됨"
else
  echo "offsite-backup은 건너뜀 (VM 밖 백업은 db-backup-offsite가 실패로 남음. 버킷을 만든 뒤 다시 실행)"
fi
kubectl -n "$ns" get secret
