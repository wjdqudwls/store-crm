# store-crm

패션 오프라인 매장용 클라이언텔링 CRM. 판매를 기록하는 순간 고객관리가 시작되고, 언제 누구에게 연락할지 알려 준다. POS·ERP 옆에 붙어 상담 기록·콜리스트·고객 등급·후속 연락을 제공한다.

> 서비스 이름: CRM pos · 1인 포트폴리오 프로젝트, 마감 2026-12-09 · 상태는 아래 "진행 상황" (2026-12-01 기준)

## 링크

| 무엇 | 주소 | 비고 |
| --- | --- | --- |
| 실서버 | 없음 | 운영 구성은 맥의 로컬 k3s에서 검증함 (아래 "배포 구조") |
| 화면 데모 (가짜 데이터) | https://wjdqudwls.github.io/store-crm/ | GitHub Pages, 서버 없이 화면만 |

가짜 데이터로 만든 화면 데모다. 위쪽 '데모 계정'에서 매장·직원·본사를 바꿔 볼 수 있다.

## 화면 소개

모두 **가짜 데이터 데모 모드**에서 찍은 화면이다. 이름·번호는 가상이다. 화면의 "데모 계정" 선택 칸과 안내 상자는 데모에만 있다.

**판매 기록 (PC)** — 구매·환불·교환을 고르고, 고객의 등급과 할인 대상을 보며 저장한다.

<img src="assets/readme/02-sale-record-pc.png" alt="판매 기록 화면" width="100%">

**고객 상세** — 구매이력(반품·착용자 표시), 메모, 후속 연락, 가족, 등급 근거. PC와 폰.

<img src="assets/readme/04-customer-detail-pc.png" alt="고객 상세 PC 화면" width="100%">

**폰 화면** — 오늘 할 일, 고객 상세

<img src="assets/readme/03-today-phone.png" alt="폰 오늘 할 일 화면" width="32%"> <img src="assets/readme/05-customer-detail-phone.png" alt="폰 고객 상세 화면" width="32%">

**콜리스트** — 조건에 맞는 고객을 마지막 방문이 오래된 순으로 보고 연락 결과를 남긴다.

<img src="assets/readme/06-call-list-pc.png" alt="콜리스트 화면" width="100%">

**판매 내역과 하루 마감**

<img src="assets/readme/07-sales-closed-pc.png" alt="마감한 판매 내역 화면" width="100%">

**본사 매장 목록**

<img src="assets/readme/08-hq-stores-pc.png" alt="본사 매장 목록 화면" width="100%">

**로그인**

<img src="assets/readme/01-login-pc.png" alt="로그인 화면" width="60%">

## 기능

| 구분 | 기능 |
| --- | --- |
| 판매 | 판매 기록(등록 상품·직접 입력, 착용자), 반품, 교환, 정정, 기록 취소, 하루 마감·다시 열기, 판매 내역 |
| 고객 | 직원 등록과 QR·키오스크 등록, 중복 확인, 검색·상세·수정, 구매이력, 가족 구성원, 상담 메모 |
| 연락 | 후속 연락 할 일(방문 예약·재연락 포함), 콜리스트, 직원 알림함, 아침 9시 알림, 직원별 알림 설정 |
| 상품 | 등록·조회, 엑셀 폼 내려받기·올리기 (상품 등록은 선택 기능) |
| 본사 | 매장 목록·매장 상세 요약 |
| 계정 | JWT 로그인, 역할별 접근, 비밀번호 변경, 로그인 실패 잠금 |

**아직 안 된 것**: Jenkins가 스스로 배포하는 것 확인, 실제 휴대폰에서 웹 푸시 확인(맥 Chrome에서는 받는 것까지 확인).
**이번 범위에서 뺀 것**: 정기 등급 산정, 직원 관리·퇴사 이관, 매니저 승격(DB 제약 확인 테스트만).

## 진행 상황

| 영역 | 된 것 | 남은 것 |
| --- | --- | --- |
| 화면 (`frontend/`) | 판매·고객·가족·후속 연락·콜리스트·알림·상품·매장·로그인·키오스크·등급 기준·할인율·등급 이력·폰 푸시 켜기를 실제 API에 연결 | 화면 통합 확인 |
| 백엔드 (`backend/`) | 상품·고객·판매(반품·교환·정정·마감)·이벤트 연동·메모·후속 연락·콜리스트·알림함·웹 푸시 전송·등급 계산기·등급 상태와 API·로그인 | - |
| 배포 | Dockerfile, k3s 매니페스트, 맥 k3d용 배포 스크립트·Jenkinsfile, 백업 CronJob. 맥에서 배포·롤링 업데이트·되돌리기·백업 확인 | Jenkins 자동 배포(Poll SCM) 확인 |

## 성능 (가상 더미 데이터, 2026-11-23)

고객 5,000명·판매 20,000건에서 노트북 한 대로 잰 값이다 (한 번에 요청 하나, 100회). 자세한 표는 로컬 문서에 있다 (`docs/performance.md`, 레포에는 올리지 않는다).

- 고객 검색(이름) p95 12.4ms (기준 200ms 이하), 고객 상세 p95 9.2ms
- 판매 기록 → 고객 쪽 반영 p95 1.8초 (기준 5초 이내)
- 콜리스트 p95 43.8ms(기본값). 정기 산정·퇴사 이관은 이번 범위에서 빼서 재지 않았다. k3s 위에서 잰 값은 아니다

**동시 부하 (k6, 2026-12-03)**: 고객 검색 70%·판매 저장 30%를 동시 사용자 20·50명으로 2분씩 보냈다 (`perf/k6/mixed-load.js`, 커넥션 풀 기본 10).

- 요청 실패 0건, 영수증 번호 중복 0건, outbox 이벤트 실패 0건. 판매 증가 수가 성공 응답 수와 모두 같았다
- 쉬지 않고 보내면 초당 약 350 요청에서 멈춘다. 이때 검색 p95 65~163ms(기준 200ms 이하), 판매 p95 148~417ms
- 사용자가 1초씩 쉬는 조건(VU 50)에서는 커넥션 대기가 거의 없었다. 풀을 20으로 늘려도 나아지지 않아 기본값을 유지했다

## 실행 방법

```bash
cp .env.example .env              # 처음 한 번, 값은 직접 바꾼다
docker compose up -d              # 로컬 DB (MariaDB 11, 포트 3316)
cd backend && ./gradlew bootRun   # 서버 → http://localhost:8080/actuator/health
cd backend && ./gradlew test      # 테스트 (Docker 필요: Testcontainers MariaDB)
cd frontend && npm run dev        # 화면 개발 서버 (가짜 데이터 모드)
cd frontend && npm run build:demo # 화면 데모 빌드 (GitHub Pages용)
```

## 폴더 구성

| 경로 | 내용 |
| --- | --- |
| `backend/` | Spring Boot 4, Java 21, Gradle |
| `frontend/` | Vue 3 + Vite 화면 |
| `deploy/k8s/` | k3s 배포 매니페스트 (kustomize) |
| `deploy/local/` | 맥(k3d) 배포 스크립트와 Jenkinsfile |
| `Dockerfile` | 화면과 서버를 한 이미지로 빌드 |
| `docker-compose.yml` | 로컬 개발용 MariaDB |
| `.github/workflows/` | `backend-ci`, `frontend-ci`(PR 검사), `pages`(화면 데모 수동 배포) |

## 배포 구조

내 컴퓨터(Mac)의 Docker 안에 k3d로 k3s(가벼운 쿠버네티스)를 띄워 **운영 구성을 로컬에서 검증했다** (2026-12-10). 주소는 `http://localhost:8088`이고 HTTPS와 외부 공개는 없다. 앱은 Deployment, MariaDB는 PVC가 붙은 StatefulSet이고, 요청은 Traefik Ingress가 받는다.

- **확인한 것**: 배포, 로그인·판매 조회·고객 등급, 백업 Job, 롤링 업데이트, 배포가 실패하면 직전 버전으로 되돌리기(그동안 앱은 계속 응답)
- **배포 방식**: Jenkins가 `main`의 변경을 2분마다 확인해(Poll SCM) 이미지를 빌드하고, k3d 노드에 바로 넣은 뒤(Docker Hub는 쓰지 않는다) 롤아웃한다
- **아직 확인하지 않은 것**: Jenkins에 작업을 등록해 스스로 배포하는 것. 파이프라인의 명령은 Jenkins 컨테이너 안에서 손으로 실행해 확인했다

실행 방법은 [deploy/LOCAL.md](deploy/LOCAL.md)에 있다. 루트 `Jenkinsfile`과 `deploy/scripts/`는 클라우드 VM용이고, 나중을 위해 남겨 두었다. PR 검사는 GitHub Actions가 한다.

처음에는 Oracle Cloud 무료 VM에 올릴 계획이었으나 가입의 카드 인증이 거절되어 바꿨다 (ADR-037). 외부에서 접속하는 실서버는 운영하지 않는다. 단일 노드라 고가용성은 없고, 학습·포트폴리오 목적이다.

## 시스템 아키텍처

```mermaid
flowchart LR
  subgraph 화면["화면 (Vue 3, 서버가 정적 파일로 같이 내보냄)"]
    PC["PC 판매 기록·고객"]
    PHONE["폰 오늘 할 일·알림"]
  end
  subgraph 서버["Spring Boot 앱 (모듈러 모놀리스)"]
    SALES["sales<br/>판매·반품·마감"]
    CUST["customer<br/>고객·등급·후속 연락"]
    PROD["product<br/>상품"]
    COMMON["common<br/>인증·에러·공통"]
    OUTBOX[("outbox 이벤트")]
  end
  DB[("MariaDB 11")]
  PC --> SALES
  PC --> CUST
  PHONE --> CUST
  SALES --> OUTBOX
  OUTBOX -->|"1초마다 발행"| CUST
  SALES -. "api로 읽기" .-> PROD
  SALES --> DB
  CUST --> DB
  PROD --> DB
```

배포 구성은 로컬 k3s(k3d) 한 대다.

```mermaid
flowchart LR
  USER["브라우저 (localhost:8088)"] --> TRAEFIK
  subgraph MAC["내 Mac의 Docker"]
    subgraph K3S["k3d: k3s 단일 노드"]
      TRAEFIK["Traefik Ingress"] --> APP["app (Deployment)"]
      APP --> MARIA[("MariaDB (StatefulSet + PVC)")]
      BACKUP["백업 CronJob"] --> MARIA
    end
    JENKINS["Jenkins (Docker)"] -->|"이미지 import·롤아웃"| APP
  end
  GH["GitHub PR 검사 (Actions)"] --> MAIN["main 합침"]
  JENKINS -->|"2분마다 확인 (Poll SCM)"| MAIN
```

모듈 사이는 FK 없이 ID만 들고, 다른 모듈의 데이터는 그 모듈의 `api`로만 읽는다. 바꾸는 일은 outbox 이벤트로 한다 (ADR-002·012). 더 자세한 설명은 로컬 문서 `docs/04-architecture.md`에 있다.

## 현장 도입 전략 (판매 이중 입력 문제)

매장은 이미 POS·ERP에 판매를 입력한다. 같은 판매를 이 서비스에 또 입력하게 하면 직원 부담이 두 배가 되어 정착하지 못한다(이전 엑셀 툴이 정착하지 못한 이유와 같다). 그래서 한 번에 바꾸지 않고 세 단계로 입력 부담을 줄이는 계획이다.

| 단계 | 방식 | 이번 프로젝트 |
| --- | --- | --- |
| 1 | 단골·VIP 응대 때만 선택 입력 (관리하고 싶은 고객의 판매만 이 서비스에 넣음) | 지금 앱으로 가능한 운영 방침 |
| 2 | POS 판매 내역 엑셀 일괄 업로드 (상품 엑셀 올리기와 같은 구조) | **만들지 않음** (계획) |
| 3 | POS·ERP 웹훅 연동으로 자동 수집 | **만들지 않음** (계획) |

1단계에서는 입력한 판매만 구매이력·등급에 반영된다. 판매 데이터의 입구를 하나로 두는 설계라서, 2·3단계는 같은 입구에 새 출처를 더하는 방식으로 붙일 수 있게 했다(설계 의도이고, 아직 어댑터는 없다).

## 개발 방식: AI 에이전트 협업

AI 에이전트를 만든 것이 아니라, **AI 에이전트 팀을 운영하며** 개발했다 (Claude Code 멀티 세션, 오케스트레이터–워커 구조).

- 구성: 총괄 1 + 분야 워커(백엔드·화면·배포·문서), 필요하면 하위 세션. 세션 7개 (대화가 커지면 새 세션으로 교체), 머지한 PR 82개(2026-12-12 기준), 화면–서버 통합 확인 3회
- 직접 설계한 규칙: 역할·폴더(worktree) 분리, 받아 쓰는 쪽이 하는 연결 검토, 사람 승인(커밋·업무 규칙·새 의존성·보안)
- 비용 관리: 3줄 보고, 세션 교체, 모델 나눠 쓰기(총괄 Opus, 작업 Sonnet)

## 문서 (읽는 순서 = 만드는 순서)

> **기획 문서(`docs/`)는 레포에 올리지 않는다** (2026-11-19, `.gitignore`). 아래 표의 문서는 작성자의 로컬 폴더에만 있다. 이 README와 코드만 레포에 있다.

| 순서 | 문서 | 내용 | 상태 |
| --- | --- | --- | --- |
| 0 | `docs/00-idea.md` | 왜 만드는가, 문제, 대상, 범위 | 확정 |
| 1 | `docs/01-requirements.md` | 기능·비기능 요구사항, 비즈니스 규칙, 8주 일정 | 확정 |
| 2 | `docs/02-erd.md` | 데이터 모델 개념·논리 (ERD 그림은 문서 안 mermaid). 구현 뒤 물리 명세는 Flyway 마이그레이션(`backend/src/main/resources/db/migration`) | 확정 |
| 3 | `docs/03-api.md` | API 명세, 에러 코드, 모듈 간 이벤트 계약 | 확정 |
| 4 | `docs/04-architecture.md` | 시스템 구성, 모듈 의존 방향, 패키지 구조, 이벤트 흐름, 보안, 실행 환경 | 초안 |
| 5 | `docs/05-screens.md` | 화면설계: 계정별 화면·메뉴, 화면 흐름, 화면별 칸·검증·버튼·쓰는 API (그림은 피그마) | 정함 |
| - | `docs/project-plan.md` | 프로젝트 계획 (목표, 우선순위, 일정·마일스톤, 검증, 리스크) | 초안 |
| - | `docs/wbs.md` | WBS: 12단계 진행 순서와 작업 상태 (매일 갱신) | 계속 갱신 |
| - | `docs/dev-plan.md` | 개발 계획 (백엔드·프론트엔드 PR 단위 작업, 완료 기준, 테스트, 정할 기술 결정) | 초안 |
| - | `docs/decisions.md` | 기술 결정 기록 (ADR) | 계속 추가 |
| - | `docs/architecture-review.md` | 시스템 아키텍처 점검 (통과한 것, 개발하면서 정할 것 A1~A12, 요구사항 대조) | 초안 |
| - | `docs/erd-review.md` | ERD 개념·논리 점검 (추적표, 시나리오, 찾은 것과 결정, 화면설계서와 대조) | 완료 (2026-11-05) |
| - | `docs/screen-interview.md` | 화면설계 인터뷰 기록 (질문과 답, 추천안대로 정한 것 W1~W14) | 완료 (2026-11-04) |
| - | `docs/worklog.md` | 작업 시간 기록 (날짜, 한 일, 걸린 시간). 일정 점검의 근거 | 계속 추가 |
| - | `docs/sessions.md` | 세션 운영 규칙(총괄·문서·백엔드·화면·배포 세션, 검토·승인 흐름)과 마무리 3주 계획 | 확정 (2026-11-18) |
| - | `docs/ui-test-report.md` | UI 테스트 결과서 (화면별 확인 항목과 결과, 가짜 데이터 기준. 12단계에서 실제 API로 다시) | 진행 (2026-11-18) |
| - | `docs/research.md` | 시장·사용자 조사 (역할별 고객관리, 비슷한 서비스 비교, 시장 규모, 확인 못 한 가설) | 참고 |

규칙

- 앞 단계 문서의 핵심(범위, 규칙)이 정해지면 다음 단계를 시작한다. 다음 단계를 쓰다 드러난 문제는 앞 문서에 반영하고, 1주 차 안에 01~03을 모두 확정한다.
- 확정된 문서를 바꾸면 그 문서 상단에 변경을 적고, 기술 결정이면 `docs/decisions.md`에 ADR로 남긴다.
- 결정 기록은 두 곳이다: 업무 규칙 결정은 01-requirements.md 8장, 기술 결정은 decisions.md.
- 구현 뒤 최신 명세는 API는 `/swagger-ui`, DB 물리 명세는 Flyway 마이그레이션(`db/migration`)이다. 03과 02는 설계 의도와 개념·논리를 남긴다 (ADR-039).

## 기술 스택

Java 21 · Spring Boot 4 · Spring Data JPA · MyBatis · MariaDB · Vue 3 · Element Plus · Docker · k3s · Jenkins
