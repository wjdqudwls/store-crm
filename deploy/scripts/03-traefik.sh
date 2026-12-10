#!/usr/bin/env bash
# Traefik에 인증서(Let's Encrypt) 자동 발급과 http→https 이동을 켠다. 레포 맨 위에서 실행.
# 필요한 환경변수: ACME_EMAIL (인증서 알림을 받을 이메일. 레포에 적지 않고 여기서만 쓴다)
set -euo pipefail
: "${ACME_EMAIL:?ACME_EMAIL=이메일 을 앞에 붙여 실행하세요}"

sed "s#ACME_EMAIL_PLACEHOLDER#${ACME_EMAIL}#" deploy/k8s/traefik-config.yaml | kubectl apply -f -
echo "Traefik이 설정을 다시 읽도록 잠시 기다립니다"
sleep 20
kubectl -n kube-system rollout status deploy/traefik --timeout=120s
kubectl -n kube-system get pods -l app.kubernetes.io/name=traefik
