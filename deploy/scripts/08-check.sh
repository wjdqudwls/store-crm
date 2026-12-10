#!/usr/bin/env bash
# 배포 확인: 파드, health, 프로브, 인증서, 백업 작업 시험. 필요한 환경변수: APP_HOST
set -uo pipefail
: "${APP_HOST:?APP_HOST=도메인 을 앞에 붙여 실행하세요}"
ns=store-crm

echo "== 파드"; kubectl -n $ns get pods
echo "== health (https)"
for p in /actuator/health /actuator/health/liveness /actuator/health/readiness; do
  printf '%s -> ' "$p"; curl -s -o /dev/null -w '%{http_code}\n' "https://${APP_HOST}${p}"
done
echo "== 화면 첫 페이지"; curl -s -o /dev/null -w '%{http_code} %{content_type}\n' "https://${APP_HOST}/"
echo "== PWA 파일 캐시 헤더 (sw.js는 no-cache여야 함)"; curl -sI "https://${APP_HOST}/sw.js" | grep -iE '^(HTTP|cache-control|content-type)'
echo "== 인증서"; echo | openssl s_client -connect "${APP_HOST}:443" -servername "${APP_HOST}" 2>/dev/null | openssl x509 -noout -issuer -dates
echo "== DB 밖에서 접근 불가 확인(3306)"; (nc -z -w3 "${APP_HOST}" 3306 && echo "열려 있음(문제)") || echo "닫혀 있음(정상)"
echo "== 백업 작업 시험"
kubectl -n $ns delete job backup-test --ignore-not-found >/dev/null
kubectl -n $ns create job --from=cronjob/db-backup backup-test
kubectl -n $ns wait --for=condition=complete job/backup-test --timeout=180s && kubectl -n $ns logs job/backup-test | tail -5
echo "== 앱이 쓰는 메모리"; kubectl top pods -n $ns 2>/dev/null || echo "(metrics-server 준비 전일 수 있음)"; free -m | sed -n 1,2p
