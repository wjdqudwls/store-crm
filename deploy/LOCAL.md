# 맥에서 k3s로 돌리기 (k3d)

클라우드 VM 대신 이 맥의 Docker Desktop 안에서 k3s를 돌린다 (ADR-037 변경). 외부에는 공개하지 않는다.
`RUNBOOK.md`와 `scripts/01~03, 06~09`, 루트 `Jenkinsfile`, VM 밖 백업(`db-backup-offsite`)은 **VM용**이다.

✅ 2026-12-10에 이 맥에서 확인함 / ⚠️ 아직 확인하지 않음

| 주소 | 내용 |
|---|---|
| http://localhost:8088 | 앱 (브라우저가 localhost를 안전한 주소로 보므로 웹 푸시 가능. 휴대폰은 안 됨) |
| http://localhost:8090 | 젠킨스 |

## 1. 준비 (처음 한 번)

- Docker Desktop 켜기 (메모리 8GB 정도, 디스크 여유 10GB 이상. 부족하면 `docker builder prune`).
- `brew install k3d`
- Node (웹 푸시 키를 만드는 데만 쓴다. 없으면 푸시 없이 알림함만 쌓인다).

## 2. 클러스터와 앱 ✅

레포 맨 위에서:

```bash
bash deploy/local/up.sh
```

클러스터 만들기 → 비밀 값(`~/.store-crm/vm.env`, 없을 때만 생성) → 이미지 빌드·import → 배포 → health 확인까지 한다.
`{"status":"UP"...}`이 보이면 성공이다. 처음에는 DB가 준비되기 전에 앱이 한두 번 다시 시작할 수 있다.
`~/.store-crm/vm.env`는 비밀번호 관리자에도 보관한다 (`CRYPTO_KEY`·`HMAC_KEY`를 잃으면 저장된 전화번호를 못 읽는다).

로그인 아이디는 `hq`, `store-gn01`, `store-hd01`, 직원 `gn01-manager`·`gn01-senior`·`gn01-junior`·`gn01-staff`·`hd01-senior`이고,
비밀번호는 같은 파일의 `HQ_INITIAL_PASSWORD`·`STORE_INITIAL_PASSWORD`·`STAFF_INITIAL_PASSWORD`다.

평소 `kubectl` 설정은 바뀌지 않는다. 직접 볼 때는:

```bash
KUBECONFIG=$(k3d kubeconfig write store-crm) kubectl -n store-crm get pods
```

### 데모용 가짜 데이터 (선택) ✅

고객 200명·판매 600건을 앱의 API로 만든다. 끝났다는 로그(`seed 생성 끝`)를 보고 두 번째 명령으로 되돌린다.

```bash
KUBECONFIG=$(k3d kubeconfig write store-crm) kubectl -n store-crm set env deploy/app SPRING_PROFILES_ACTIVE=prod,seed CRM_SEED_CUSTOMERS=200 CRM_SEED_SALES=600
```

```bash
KUBECONFIG=$(k3d kubeconfig write store-crm) kubectl -n store-crm set env deploy/app SPRING_PROFILES_ACTIVE=prod CRM_SEED_CUSTOMERS- CRM_SEED_SALES-
```

## 3. 젠킨스

`deploy/local/`이 `main`에 합쳐진 뒤에 작업을 만든다 (젠킨스는 GitHub의 `main`을 읽는다).

```bash
bash deploy/local/jenkins.sh
```

✅ 젠킨스 실행, 그 안에서 빌드 → import → 롤아웃, 실패 시 되돌리기(파이프라인의 명령을 손으로 실행해 확인).
⚠️ 아래 화면 설정과 Poll SCM으로 도는 실제 작업.

브라우저에서 http://localhost:8090 :

1. 초기 비밀번호 입력(스크립트가 알려 준 명령으로 읽음) → 추천 플러그인 설치 → 관리자 계정 만들기.
2. **Manage Jenkins → Credentials → Global → Add**: 종류 `Secret file`, ID `k3s-deployer-kubeconfig`,
   파일 `~/.store-crm/jenkins-deployer.kubeconfig` (파일 선택 창에서 `Cmd+Shift+.`을 누르면 숨은 폴더가 보인다). 올린 뒤 파일을 지운다.
3. **New Item → 이름 `store-crm` → Pipeline**: Definition `Pipeline script from SCM` → Git `https://github.com/wjdqudwls/store-crm.git`
   → Branch `*/main` → Script Path `deploy/local/Jenkinsfile`
4. **Build Now** 한 번. 그 뒤에는 2분마다 `main`을 확인해 바뀌면 빌드 → import → 롤아웃하고, 실패하면 직전 버전으로 되돌린다.

## 4. 젠킨스가 안 되면 (접는 선) ✅

`main`을 받은 뒤 `bash deploy/local/up.sh`를 다시 실행하면 지금 코드가 배포된다.

## 5. 끄기·다시 켜기

```bash
k3d cluster stop store-crm && docker stop jenkins
```

```bash
k3d cluster start store-crm && docker start jenkins
```

`k3d cluster delete store-crm`은 **DB와 백업까지 지운다.**

## 한계

- 맥이 꺼지거나 잠들면 서비스, 새벽 백업(04:00), 정기 작업이 멈춘다.
- 백업은 같은 맥 안에만 있다. 데모 데이터는 가상 데이터라 받아들인다.
- 실서버를 운영한 것이 아니라 "로컬 k3s에서 운영 구성을 검증"한 것이다.

## 6. 데모 영상 시연 순서 (5분 안팎)

녹화 전: 2·3번을 끝내고, 가짜 데이터를 넣고, 터미널·브라우저 글자를 키운다. **`vm.env`와 비밀번호가 화면에 나오지 않게 한다.**

| 순서 | 보여 줄 것 | 하는 일 |
|---|---|---|
| 1 | 구조 | `kubectl -n store-crm get pods,cronjob`으로 앱·DB·백업이 k3s에서 도는 것 |
| 2 | 코드 변경 | 눈에 보이는 작은 변경(예: 화면 문구)을 PR로 `main`에 합치기. 녹화 직전에 PR을 만들어 두면 합치기 버튼만 누르면 된다 |
| 3 | 젠킨스 | 2분 안에 빌드가 저절로 시작 → Build → Import → Deploy 단계 (기다리는 부분은 편집으로 자름) |
| 4 | 롤아웃 | 다른 터미널에 `kubectl -n store-crm get pods -w`: 새 Pod가 준비된 뒤에 옛 Pod가 내려감 |
| 5 | 앱 확인 | http://localhost:8088 새로고침해 바뀐 문구 확인 → 로그인 → 판매 입력 → 고객 등급 보기 |
| 6 | 맥 알림 | 아래 '알림 보여 주기' |
| 7 | 되돌리기 | 젠킨스 **Build with Parameters → BREAK_DEPLOY 체크** → 빌드가 실패하고 직전 버전으로 되돌아감. 그동안 앱은 계속 열린다 |

### 알림 보여 주기 ⚠️

1. 맥 **시스템 설정 → 알림**에서 브라우저(Chrome) 알림을 켜고, 집중 모드를 끈다.
2. 일반 창에서 직원 `gn01-senior`로 로그인 → 계정 메뉴 **알림 설정** → 폰 푸시 켜기 → 브라우저의 알림 허용.
3. 시크릿 창에서 같은 매장의 다른 직원(`gn01-manager`)으로 로그인 → 고객 한 명을 골라(없으면 새로 등록) **담당 직원을 `gn01-senior`로** 정한 뒤, 그 고객에게 메모를 남긴다.
   (가짜 데이터로 만든 고객은 담당 직원이 없어, 담당을 정하지 않으면 알림이 가지 않는다.)
4. 맥에 "○○님이 △△님 메모를 남겼어요." 알림이 뜬다.

명령은 모두 앞에 `KUBECONFIG=$(k3d kubeconfig write store-crm)`을 붙이거나, 그 터미널에서 한 번
`export KUBECONFIG=$(k3d kubeconfig write store-crm)`을 실행하고 쓴다.
