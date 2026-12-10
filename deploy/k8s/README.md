# k3s 매니페스트 (ADR-037)

Oracle 무료 VM의 k3s(단일 노드)에 올리는 파일이다. 비밀 값은 없다.

| 파일 | 내용 |
| --- | --- |
| `kustomization.yaml` | 묶음, 이미지 이름·태그 (젠킨스가 태그를 바꾼다) |
| `mariadb.yaml` | MariaDB 11 StatefulSet + PVC 5Gi, 클러스터 안에서만 접속 |
| `app.yaml` | 앱 Deployment(롤링, 프로브) + Service |
| `middlewares.yaml` | no-cache, immutable-cache |
| `ingress.yaml` | PWA 파일(no-cache) / `/assets`(1년 캐시) / 나머지 |
| `backup-cronjob.yaml` | 매일 새벽 4시 mysqldump → PVC `db-backup`, 7일 보관 |
| `backup-offsite-cronjob.yaml` | 매주 일요일 04:30 최근 백업을 Oracle Object Storage(VM 밖)에 올림 |
| `traefik-config.yaml` | 인증서 자동 발급·https 이동 (VM에서 한 번) |
| `secret.example.yaml` | 필요한 Secret의 키 이름만 (값 없음) |

## VM에서 처음 적용 (K3)

1. `traefik-config.yaml`의 `ACME_EMAIL_PLACEHOLDER`를 실제 값으로 바꿔 적용한다.
2. Secret을 만든다 (`secret.example.yaml` 위쪽 명령). 값은 VM에서 직접 적는다. **`CRYPTO_KEY`·`HMAC_KEY`·초기 비밀번호는 비밀번호 관리자에도 따로 보관한다**(VM이 사라져도 백업 DB의 전화번호를 읽으려면 같은 키가 있어야 한다).
3. 도메인을 넣어 적용한다:
   `kubectl kustomize deploy/k8s | sed 's/APP_HOST_PLACEHOLDER/<DuckDNS 도메인>/g' | kubectl apply -f -`
4. `kubectl -n store-crm rollout status deploy/app` 와 `kubectl -n store-crm get pods`로 확인한다.

## 알아 둘 것

- 앱 프로브는 `/actuator/health/liveness`·`readiness`다. 백엔드 `prod` 프로필에서 `health`가 노출돼야 하고, Spring Boot가 쿠버네티스를 감지하면 두 그룹이 자동으로 켜진다 (백엔드 세션에 확인 요청).
- 접근 제한은 앱의 로그인(JWT, B0-3)이 한다(5번 틀리면 10분 잠금). basicAuth는 `Authorization: Bearer`와 같은 헤더라 쓰지 않는다.
- 이 매니페스트는 아직 클러스터에 적용해 본 적이 없다. `kubectl kustomize`로 렌더링만 확인했다.

## 백업 복원 (K5에서 시험)

```bash
# 파일 목록
kubectl -n store-crm run bk-ls --rm -it --restart=Never --image=busybox \
  --overrides='{"spec":{"containers":[{"name":"bk-ls","image":"busybox","command":["ls","-l","/backup"],"volumeMounts":[{"name":"b","mountPath":"/backup"}]}],"volumes":[{"name":"b","persistentVolumeClaim":{"claimName":"db-backup"}}]}}'
# 복원: 파일을 mariadb Pod로 복사한 뒤 gunzip -c 파일 | mariadb -u crm -p crm
```

복원할 때 `CRYPTO_KEY`·`HMAC_KEY`가 백업 때와 같아야 전화번호를 읽을 수 있다 (VM 밖에 키를 따로 백업해 둔다).

## VM 밖 백업 (주 1회, Oracle Object Storage)

매일 백업(`db-backup`)은 같은 VM 디스크에만 있어서 VM을 잃으면 같이 사라진다. 그래서 `db-backup-offsite`가 주 1회 Object Storage(Always Free 20GB)로 올린다.

사용자가 할 일 (VM을 만든 뒤, 한 번):
1. Oracle 콘솔 → Storage → Object Storage → **Create Bucket** (이름 예: `store-crm-backup`, 공개 접근 끔). 같은 화면에서 **네임스페이스**를 메모한다.
2. 프로필(우측 위 사람 아이콘) → My profile → **Customer secret keys** → Generate. 나오는 **비밀 키는 이 화면에서 한 번만** 보이므로 바로 `offsite.env`에 직접 입력하고 비밀번호 관리자에도 저장한다. (채팅에 붙여 넣지 않는다.)
3. VM에서 `offsite.env`(키 5개)로 Secret `offsite-backup`을 만든다. 만든 뒤 파일은 지운다.
4. 한 번 바로 확인: `kubectl -n store-crm create job --from=cronjob/db-backup-offsite offsite-test` → `kubectl -n store-crm logs job/offsite-test`.

보조 절차(Object Storage가 안 될 때): 맥에서 주 1회 `scp -i ~/.ssh/oracle_store_crm ubuntu@<공인 IP>:<백업 폴더의 최신 파일> ~/backup/`. 백업 PVC의 실제 경로는 `kubectl get pv`로 찾는다 (K5에서 확인).

한계: Object Storage도 같은 Oracle 계정 안이라 계정 자체를 잃으면 둘 다 잃는다(VM 소실·회수는 막는다). 미확인: S3 호환 주소 모양(`<네임스페이스>.compat.objectstorage.<리전>.oraclecloud.com`)과 rclone 동작은 VM에서 첫 실행 때 확인한다.
