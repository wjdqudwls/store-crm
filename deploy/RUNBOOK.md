# 서버 배포 순서표 (K2~K4, ADR-037)

> **VM용 문서다.** 2026-12 클라우드 VM을 만들지 못해 지금은 [LOCAL.md](LOCAL.md)(맥 k3d)를 쓴다.

VM이 생기면 위에서부터 차례로 친다. 표시: ✅ 이 맥에서 문법·로컬 확인함 / ⚠️ **VM에서만 확인 가능**(아직 실제로 돌려 보지 않음).
모든 명령은 VM에 SSH로 들어가 레포 맨 위(`~/store-crm`)에서 한다. **비밀 값은 이 문서에도 스크립트에도 없다.** 값은 VM 안에서 만들어지거나 사용자가 직접 넣는다.

## 0. 시작 전에 받아 둘 것 (사용자)

| 값 | 어디서 |
| --- | --- |
| 공인 IP, 사용자 이름(`ubuntu`), 키 파일 경로 | Oracle 가입 안내문 5장 |
| 앱 도메인, 웹훅용 도메인 | DuckDNS (안내문 6장). 아래에서 `APP_HOST`, `JENKINS_HOST`로 부른다 |
| 인증서 알림 받을 이메일 | 본인 이메일. 레포에 적지 않고 명령 앞에만 붙인다 (`ACME_EMAIL`) |

## 1. VM 접속과 레포 받기 (K2)

```bash
ssh -i ~/.ssh/oracle_store_crm ubuntu@<공인 IP>
git clone https://github.com/wjdqudwls/store-crm.git ~/store-crm && cd ~/store-crm
```
⚠️ 접속은 안내문 5장에서 이미 확인한 방식이다.

## 2. VM 준비: 시간대·스왑·iptables·docker (K2) ⚠️

```bash
bash deploy/scripts/01-prepare-vm.sh
exit        # docker 그룹 적용을 위해 나갔다가 다시 SSH 접속하고 cd ~/store-crm
```
하는 일: 시간대 `Asia/Seoul`, 스왑 4GB, **VM 안 iptables에서 80·443 열기**(Oracle Ubuntu 이미지는 기본으로 막음), docker·git 설치. 8080(젠킨스)은 일부러 열지 않는다.
확인: 맥에서 `nc -zv <공인 IP> 80` 은 아직 서비스가 없어 연결 거절이어도 **시간 초과(timeout)가 아니면** 방화벽은 열린 것이다. ⚠️

## 3. k3s 설치 (K2) ⚠️

```bash
bash deploy/scripts/02-install-k3s.sh
```
노드가 `Ready`로 나오면 성공. 막히면: `sudo journalctl -u k3s -n 50`.
> 알려진 함정: Oracle Ubuntu에서 파드끼리/밖으로 통신이 안 되면 iptables `FORWARD`의 기본 REJECT 규칙이 원인일 수 있다. 증상이 있을 때만 그 규칙을 확인한다(`sudo iptables -L FORWARD -n --line-numbers`).

## 4. Traefik 인증서 설정 (K3) ⚠️

```bash
ACME_EMAIL=<본인 이메일> bash deploy/scripts/03-traefik.sh
```
Traefik 차트 값 이름이 k3s 버전과 다르면 `kubectl -n kube-system get helmchart traefik -o yaml`로 보고 `deploy/k8s/traefik-config.yaml`을 고친다.

## 5. 비밀 값 만들기 (K3) ✅ 만드는 스크립트는 맥에서 시험함

```bash
bash deploy/scripts/04-make-env.sh          # ./vm.env 생성 (권한 600, 레포에 올리지 않음)
cat vm.env                                   # 읽어서 **비밀번호 관리자에 따로 보관** (특히 CRYPTO_KEY, HMAC_KEY, 초기 비밀번호)
bash deploy/scripts/05-create-secrets.sh ./vm.env
```
- `CRYPTO_KEY`·`HMAC_KEY`는 한 번 정하면 바꾸지 않는다. 잃으면 백업 DB의 전화번호를 못 읽는다.
- 초기 비밀번호 3개(`HQ_`, `STORE_`, `STAFF_`)가 로그인 비밀번호다. 비밀번호 관리자에서 확인한다.
- VM 밖 백업을 쓰려면 `offsite.env`(OCI_NAMESPACE, OCI_REGION, OCI_BUCKET, OCI_ACCESS_KEY, OCI_SECRET_KEY)를 직접 만들어 `bash deploy/scripts/05-create-secrets.sh ./vm.env ./offsite.env`. 안내문 9장 참고.
- 끝나면 파일을 지운다: `shred -u vm.env offsite.env 2>/dev/null || rm -f vm.env offsite.env` (비밀번호 관리자에 저장한 뒤에).

## 6. 첫 이미지 만들기와 배포 (K3) ⚠️

젠킨스가 생기기 전에 health부터 보려고, 이 VM에서 직접 이미지를 빌드해 k3s에 넣는다(Docker Hub 불필요).

```bash
bash deploy/scripts/06-first-image.sh                      # 첫 빌드는 10분 안팎
APP_HOST=<앱 도메인> bash deploy/scripts/07-deploy.sh
```
`mariadb`, `app` 파드가 `Running 1/1`이 되면 된다. 앱이 안 뜨면: `kubectl -n store-crm logs deploy/app --tail=50` (환경변수·DB 접속 오류가 보인다. **로그에 비밀 값은 찍히지 않는다**).

## 7. 확인: health·인증서·백업 (K3, B0-4 완료 기준) ⚠️

```bash
APP_HOST=<앱 도메인> bash deploy/scripts/08-check.sh
```
볼 것: `/actuator/health`, `liveness`, `readiness`가 200 / 첫 화면 200 `text/html` / `sw.js`가 `Cache-Control: no-cache` / 인증서 발급자가 Let's Encrypt / 3306이 닫혀 있음 / 백업 작업 시험이 완료되어 `crm-*.sql.gz`가 생김 / 메모리(이 값으로 계획서 3장 메모리 표를 고친다).
- 브라우저에서 `https://<앱 도메인>` → 로그인 화면이 나오고, 초기 비밀번호로 로그인된다.
- 인증서가 안 나오면: 80번이 밖에서 열려 있는지(2장), DuckDNS가 VM IP를 가리키는지, `kubectl -n kube-system logs deploy/traefik --tail=50`.

## 8. 젠킨스 (K4) ⚠️

```bash
JENKINS_HOST=<웹훅용 도메인> bash deploy/scripts/09-jenkins.sh
```
스크립트가 하는 일: 배포용 계정(`jenkins-deployer`, 네임스페이스 `store-crm`만)과 kubeconfig 파일 만들기 → 젠킨스 이미지 빌드(docker CLI·kubectl 포함) → 컨테이너 실행(`--network host`, 화면은 VM 안 8080만) → 웹훅 경로(`/github-webhook/`) 하나만 밖에 열기.

사용자가 할 일(젠킨스 화면, 맥에서 SSH 터널로 접속):
1. `ssh -i ~/.ssh/oracle_store_crm -L 8080:localhost:8080 ubuntu@<공인 IP>` 후 브라우저에서 `http://localhost:8080`. 처음 비밀번호는 스크립트가 알려 준 명령으로 읽는다.
2. 추천 플러그인 설치(최소: Pipeline, Git, GitHub). 관리자 계정을 직접 만든다.
3. Manage Jenkins → Credentials에 두 개를 등록한다.
   - `dockerhub`: Username with password (Docker Hub 아이디 + Read & Write 액세스 토큰)
   - `k3s-deployer-kubeconfig`: Secret file (`~/jenkins-deployer.kubeconfig`). 올린 뒤 파일을 지운다.
4. Manage Jenkins → System → Global properties → 환경변수 `DOCKERHUB_REPO`(예: `<Docker Hub 아이디>/store-crm`), `APP_HOST`.
5. New Item → Pipeline → Pipeline script from SCM → Git `https://github.com/wjdqudwls/store-crm.git`, 브랜치 `*/main`, Script Path `Jenkinsfile`. 트리거 "GitHub hook trigger" (웹훅이 안 되면 "Poll SCM" `H/5 * * * *`).
6. GitHub 저장소 Settings → Webhooks → Add: Payload URL `https://<웹훅용 도메인>/github-webhook/`, 형식 `application/json`, push 이벤트.
7. Build Now로 첫 실행. 성공하면 앱 이미지가 Docker Hub에 올라가고 롤아웃이 끝난다.
8. **롤백 시험**: 일부러 깨진 변경으로 배포했을 때 직전 버전으로 돌아오는지 한 번 확인한다.

12/02까지 젠킨스가 안 되면 접는 선: `07-deploy.sh`를 `IMAGE`·`TAG`와 함께 손으로 돌리거나 배포 스크립트로 대체한다 (ADR-037).

## 9. 끝낸 뒤 정리

- 지울 것: `vm.env`, `offsite.env`, `~/jenkins-deployer.kubeconfig`.
- 보관할 곳(비밀번호 관리자): 초기 비밀번호 3개, `CRYPTO_KEY`, `HMAC_KEY`, Docker Hub 토큰, Object Storage 키, DuckDNS 토큰.
- 배포 세션에 알려 줄 것: 각 확인 결과(통과·실패 문구), 메모리 수치. 비밀 값은 보내지 않는다.

## 스크립트 목록

| 파일 | 하는 일 | 확인 |
| --- | --- | --- |
| `scripts/01-prepare-vm.sh` | 시간대, 스왑, iptables 80·443, docker | ⚠️ |
| `scripts/02-install-k3s.sh` | k3s 설치, kubeconfig | ⚠️ |
| `scripts/03-traefik.sh` | 인증서 자동 발급, https 이동 | ⚠️ |
| `scripts/04-make-env.sh` | 비밀 값 파일 생성(VM 안) | ✅ |
| `scripts/05-create-secrets.sh` | Secret 만들기 | ⚠️ |
| `scripts/06-first-image.sh` | 첫 이미지를 VM에서 빌드해 k3s에 넣기 | ⚠️ |
| `scripts/07-deploy.sh` | 매니페스트 적용 | ⚠️ |
| `scripts/08-check.sh` | 배포 확인 | ⚠️ |
| `scripts/09-jenkins.sh` | 젠킨스·배포용 계정·웹훅 | ⚠️ |

모든 스크립트는 `bash -n`으로 문법만 확인했다. 클러스터가 필요한 단계는 VM에서 처음 돌릴 때 확인한다.

## 접속자 IP가 제대로 전달되는지 확인 (공개 가입 제한용) ⚠️

공개 가입은 IP당 분당 5번 제한이다. 7장 확인 뒤에 한 번 본다.
1. 밖의 다른 네트워크(휴대폰 LTE)에서 공개 가입 화면을 열고 일부러 6번 이상 제출 → 6번째에 제한 응답이 나와야 한다.
2. 같은 때 집 와이파이에서는 막히지 않아야 한다(두 사람이 같은 IP로 보이면 안 된다 → `externalTrafficPolicy: Local`이 안 먹은 것).
3. 헤더 위조: `curl -H 'X-Forwarded-For: 1.2.3.4' https://<앱 도메인>/…` 를 여러 번 보내도 제한이 풀리지 않아야 한다(Traefik이 덮어씀).
