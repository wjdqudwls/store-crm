#!/usr/bin/env bash
# k3s(단일 노드) 설치. 버전을 고정하려면 K3S_VERSION=v1.33.5+k3s1 처럼 환경변수로 준다 (kubectl 클라이언트와 ±1 마이너까지 호환).
set -euo pipefail

if ! command -v k3s >/dev/null; then
  curl -sfL https://get.k3s.io | INSTALL_K3S_VERSION="${K3S_VERSION:-}" sh -s - --write-kubeconfig-mode 644
fi

mkdir -p "$HOME/.kube"
sudo cp /etc/rancher/k3s/k3s.yaml "$HOME/.kube/config"
sudo chown "$USER":"$USER" "$HOME/.kube/config"
chmod 600 "$HOME/.kube/config"
if ! command -v kubectl >/dev/null; then sudo ln -sf "$(command -v k3s)" /usr/local/bin/kubectl; fi

echo "노드가 Ready가 될 때까지 기다립니다 (최대 2분)"
kubectl wait --for=condition=Ready node --all --timeout=120s
kubectl get nodes -o wide
kubectl -n kube-system get pods
