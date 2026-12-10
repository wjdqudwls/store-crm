#!/usr/bin/env bash
# 첫 이미지: 젠킨스가 생기기 전에 health를 보려면 이미지가 필요하다. 이 VM에서 직접 빌드해 k3s에 넣는다(레지스트리 불필요).
# 레포 맨 위에서 실행. 이미지 이름은 store-crm:first (07-deploy.sh의 기본값과 같다).
# 첫 빌드는 의존성을 받느라 10분 안팎 걸릴 수 있다. 메모리 부족이면 스왑이 켜져 있는지 확인(01).
set -euo pipefail
tag="${1:-first}"
docker build -t "store-crm:${tag}" .
docker save "store-crm:${tag}" | sudo k3s ctr images import -
sudo k3s ctr images ls | grep "store-crm:${tag}"
