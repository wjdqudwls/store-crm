#!/usr/bin/env bash
# 맥에 젠킨스를 컨테이너로 띄운다. up.sh를 먼저 실행한다. 레포 맨 위에서 실행.
# 비밀 값은 만들지 않는다: Docker Hub 토큰과 kubeconfig는 젠킨스 화면에서 사용자가 등록한다.
set -euo pipefail
cluster=store-crm
ns=store-crm
out="$HOME/.store-crm/jenkins-deployer.kubeconfig"
KUBECONFIG=$(k3d kubeconfig write "$cluster"); export KUBECONFIG

echo "[1/3] 배포용 계정(RBAC)과 kubeconfig"
kubectl apply -f deploy/jenkins/rbac.yaml
sleep 3
token=$(kubectl -n $ns get secret jenkins-deployer-token -o jsonpath='{.data.token}' | base64 -d)
ca=$(kubectl -n $ns get secret jenkins-deployer-token -o jsonpath='{.data.ca\.crt}')
mkdir -p "$(dirname "$out")"
(umask 077; cat > "$out" <<KC
apiVersion: v1
kind: Config
clusters:
  - name: k3d
    cluster: { server: https://k3d-${cluster}-serverlb:6443, certificate-authority-data: ${ca} }
users:
  - name: jenkins-deployer
    user: { token: ${token} }
contexts:
  - name: jenkins
    context: { cluster: k3d, user: jenkins-deployer, namespace: ${ns} }
current-context: jenkins
KC
)

echo "[2/3] 젠킨스 이미지"
docker build -t store-crm-jenkins:local deploy/jenkins

echo "[3/3] 실행 (화면은 이 맥에서만: http://localhost:8090)"
docker volume create jenkins_home >/dev/null
docker rm -f jenkins >/dev/null 2>&1 || true
# group 0: Docker Desktop 안의 docker.sock은 root 그룹이다.
docker run -d --name jenkins --restart unless-stopped \
  --network "k3d-${cluster}" -p 127.0.0.1:8090:8080 --group-add 0 \
  -v jenkins_home:/var/jenkins_home -v /var/run/docker.sock:/var/run/docker.sock \
  -e JAVA_OPTS="-Xmx768m -Duser.timezone=Asia/Seoul" \
  store-crm-jenkins:local
echo "kubeconfig 파일: $out (Credentials에 Secret file로 올린 뒤 지운다)"
echo "처음 관리자 비밀번호 (채팅에 붙여 넣지 않는다): docker exec jenkins cat /var/jenkins_home/secrets/initialAdminPassword"
