#!/usr/bin/env bash
# 맥에서 k3d 클러스터 만들기 → 비밀 값 → 이미지 빌드 → 배포 → 확인. 여러 번 실행해도 된다. 레포 맨 위에서 실행.
# 젠킨스가 안 될 때의 배포 스크립트이기도 하다 (ADR-037 접는 선): 다시 실행하면 지금 코드가 배포된다.
set -euo pipefail
cluster=store-crm
env_file="${STORE_CRM_ENV:-$HOME/.store-crm/vm.env}" # 레포 밖에 둔다 (NFR-06)

command -v k3d >/dev/null || { echo "k3d가 없습니다: brew install k3d"; exit 1; }
docker info >/dev/null 2>&1 || { echo "Docker Desktop을 켜세요"; exit 1; }

echo "[1/5] 클러스터"
if ! k3d cluster list "$cluster" >/dev/null 2>&1; then
  # 포트는 이 맥(127.0.0.1)에서만 연다. 밖에 공개하지 않는다.
  k3d cluster create "$cluster" --image rancher/k3s:v1.33.5-k3s1 \
    -p "127.0.0.1:8088:80@loadbalancer" --api-port 127.0.0.1:6550 \
    --k3s-arg "--tls-san=k3d-${cluster}-serverlb@server:0" \
    --kubeconfig-update-default=false --kubeconfig-switch-context=false
fi
k3d cluster start "$cluster" >/dev/null
# 이 스크립트 안에서만 k3d를 가리킨다. 평소 kubectl 설정(docker-desktop)은 바꾸지 않는다.
KUBECONFIG=$(k3d kubeconfig write "$cluster"); export KUBECONFIG
kubectl wait --for=condition=Ready node --all --timeout=120s
until kubectl get crd middlewares.traefik.io >/dev/null 2>&1; do echo "  Traefik 준비 기다림"; sleep 5; done

echo "[2/5] 비밀 값"
if [ ! -e "$env_file" ]; then
  mkdir -p "$(dirname "$env_file")"; chmod 700 "$(dirname "$env_file")"
  bash deploy/scripts/04-make-env.sh "$env_file"
fi
bash deploy/scripts/05-create-secrets.sh "$env_file"

echo "[3/5] 이미지 빌드와 클러스터에 넣기"
tag="dev-$(git rev-parse --short=7 HEAD)-$(date +%H%M%S)"
docker build -t "store-crm:${tag}" .
k3d image import "store-crm:${tag}" -c "$cluster"

echo "[4/5] 배포"
rm -rf .deploy-tmp && mkdir .deploy-tmp && cp -R deploy/k8s deploy/local .deploy-tmp/
sed -i '' "s#newTag: dev .*#newTag: ${tag}#" .deploy-tmp/local/kustomization.yaml
kubectl apply -k .deploy-tmp/local
rm -rf .deploy-tmp
kubectl -n store-crm rollout status statefulset/mariadb --timeout=240s
kubectl -n store-crm rollout status deploy/app --timeout=300s

echo "[5/5] 확인"
kubectl -n store-crm get pods,ingress,cronjob
curl -fsS --retry 10 --retry-delay 3 --retry-all-errors http://localhost:8088/actuator/health; echo
echo "앱: http://localhost:8088  /  초기 비밀번호: $env_file (화면에 찍지 않음)"
