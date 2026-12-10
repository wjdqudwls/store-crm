#!/usr/bin/env bash
# 매니페스트 적용. 젠킨스가 하는 일(Jenkinsfile Deploy 단계)을 손으로 한 번 하는 것이다.
# 필요한 환경변수: APP_HOST (앱 도메인). 선택: IMAGE (기본 store-crm), TAG (기본 first)
# 레포 맨 위에서 실행.
set -euo pipefail
: "${APP_HOST:?APP_HOST=도메인 을 앞에 붙여 실행하세요 (예: APP_HOST=store-crm-xxxx.duckdns.org)}"
IMAGE="${IMAGE:-store-crm}"
TAG="${TAG:-first}"

kubectl -n store-crm get secret app-env >/dev/null
rm -rf .deploy-tmp && cp -r deploy/k8s .deploy-tmp
sed -i "s#DOCKERHUB_USER/store-crm#${IMAGE}#; s#newTag: .*#newTag: \"${TAG}\"#" .deploy-tmp/kustomization.yaml
kubectl kustomize .deploy-tmp | sed "s#APP_HOST_PLACEHOLDER#${APP_HOST}#g" | kubectl apply -f -
rm -rf .deploy-tmp

kubectl -n store-crm rollout status statefulset/mariadb --timeout=180s
kubectl -n store-crm rollout status deploy/app --timeout=240s
kubectl -n store-crm get pods,ingress
