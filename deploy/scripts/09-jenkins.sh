#!/usr/bin/env bash
# 젠킨스 설치: 배포용 계정(RBAC)과 kubeconfig 만들기, 젠킨스 이미지 빌드·실행, 웹훅 경로만 밖에 열기. 레포 맨 위에서 실행.
# 필요한 환경변수: JENKINS_HOST (웹훅용 도메인). 비밀 값은 만들지 않는다 (Docker Hub 토큰·kubeconfig는 젠킨스 화면에서 사용자가 등록).
set -euo pipefail
: "${JENKINS_HOST:?JENKINS_HOST=웹훅용 도메인 을 앞에 붙여 실행하세요}"
ns=store-crm
out="${KUBECONFIG_OUT:-$HOME/jenkins-deployer.kubeconfig}"

echo "[1/4] 배포용 계정(RBAC)"
kubectl apply -f deploy/jenkins/rbac.yaml
sleep 3
token=$(kubectl -n $ns get secret jenkins-deployer-token -o jsonpath='{.data.token}' | base64 -d)
ca=$(kubectl -n $ns get secret jenkins-deployer-token -o jsonpath='{.data.ca\.crt}')
# 젠킨스는 --network host라 서버 주소는 127.0.0.1:6443이다.
umask 077
cat > "$out" <<KC
apiVersion: v1
kind: Config
clusters:
  - name: k3s
    cluster: { server: https://127.0.0.1:6443, certificate-authority-data: ${ca} }
users:
  - name: jenkins-deployer
    user: { token: ${token} }
contexts:
  - name: jenkins
    context: { cluster: k3s, user: jenkins-deployer, namespace: ${ns} }
current-context: jenkins
KC
echo "kubeconfig 파일: $out (젠킨스 화면의 Credentials에 'Secret file'로 올린 뒤 이 파일을 지운다)"

echo "[2/4] 젠킨스 이미지 빌드 (docker CLI + kubectl 포함)"
docker build -t store-crm-jenkins:local deploy/jenkins

echo "[3/4] 젠킨스 실행 (화면은 VM 안 8080에서만, 밖에는 열지 않음)"
docker volume create jenkins_home >/dev/null
docker rm -f jenkins >/dev/null 2>&1 || true
docker run -d --name jenkins --restart unless-stopped --network host \
  --group-add "$(stat -c %g /var/run/docker.sock)" \
  -v jenkins_home:/var/jenkins_home -v /var/run/docker.sock:/var/run/docker.sock \
  -e JAVA_OPTS="-Xmx768m -Duser.timezone=Asia/Seoul" \
  store-crm-jenkins:local
echo "처음 관리자 비밀번호는 다음 명령으로 읽는다(화면에 나오므로 채팅에 붙여 넣지 않는다):"
echo "  docker exec jenkins cat /var/jenkins_home/secrets/initialAdminPassword"
echo "화면 접속: 내 맥에서 ssh -i ~/.ssh/oracle_store_crm -L 8080:localhost:8080 ubuntu@<공인 IP> 후 브라우저에서 http://localhost:8080"

echo "[4/4] 웹훅 경로만 밖에 열기 (https://${JENKINS_HOST}/github-webhook/)"
node_ip=$(kubectl get node -o jsonpath='{.items[0].status.addresses[?(@.type=="InternalIP")].address}')
sed "s#NODE_IP_PLACEHOLDER#${node_ip}#; s#JENKINS_HOST_PLACEHOLDER#${JENKINS_HOST}#g" deploy/jenkins/webhook.yaml | kubectl apply -f -
kubectl -n $ns get ingress
