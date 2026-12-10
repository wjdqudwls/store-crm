#!/usr/bin/env bash
# VM 처음 준비: 시간대, 스왑, 안쪽 방화벽(iptables) 80·443, docker, git. 여러 번 실행해도 안전하다.
# VM(Ubuntu)에서 `bash deploy/scripts/01-prepare-vm.sh`. 비밀 값은 쓰지 않는다.
set -euo pipefail

echo "[1/5] 시간대 Asia/Seoul"
sudo timedatectl set-timezone Asia/Seoul

echo "[2/5] 스왑 4GB (빌드 때 메모리 여유)"
if ! swapon --show | grep -q /swapfile; then
  sudo fallocate -l 4G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile >/dev/null
  sudo swapon /swapfile
  grep -q '/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi

echo "[3/5] 패키지"
sudo apt-get update -y
sudo DEBIAN_FRONTEND=noninteractive apt-get install -y docker.io git curl ca-certificates iptables-persistent
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER" || true

echo "[4/5] 안쪽 방화벽: 80·443 열기 (Oracle Ubuntu 이미지는 기본으로 막아 둠)"
for port in 80 443; do
  if ! sudo iptables -C INPUT -p tcp --dport "$port" -j ACCEPT 2>/dev/null; then
    # 마지막 REJECT 규칙보다 앞에 넣는다
    n=$(sudo iptables -L INPUT --line-numbers -n | awk '/REJECT/{print $1; exit}')
    if [ -n "${n:-}" ]; then sudo iptables -I INPUT "$n" -p tcp --dport "$port" -j ACCEPT
    else sudo iptables -A INPUT -p tcp --dport "$port" -j ACCEPT; fi
  fi
done
sudo netfilter-persistent save >/dev/null
# 8080(젠킨스 화면)은 일부러 열지 않는다. 밖에서 못 보게 SSH 터널로만 쓴다.

echo "[5/5] 확인"
date; free -m | sed -n 1,3p; sudo iptables -L INPUT -n --line-numbers | head -12
echo "완료. docker 그룹 적용을 위해 한 번 로그아웃 후 다시 SSH 접속하세요."
