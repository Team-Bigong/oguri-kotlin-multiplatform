# WEB_ADMIN_SETUP

오구리 서버 수집과 분석 대시보드를 도입하는 개편안은 아래 문서에서 다룬다. [개편 기획](./WEB_ADMIN_PLAN.md) · [Amplitude·GA4 비교와 분석 설계](./WEB_ADMIN_ANALYTICS.md) · [화면 레이아웃](./WEB_ADMIN_LAYOUT.md)

## 목적
- Vite + React + React Native Web 기반 Web에서 공식 웹(`/`)과 어드민 웹(`/admin`, `#/admin`)을 함께 운영한다.
- 어드민 웹에서 자체 분석 지표를 조회하고 장소·국가·사용자·공휴일 데이터를 관리한다.
- 어드민은 서버 API와 Firebase Storage를 함께 사용한다.
- 공식 사이트와 어드민은 한 HTML 진입점에서 경로에 따라 분기한다. 여행 초대 안내는 별도의 정적 진입점이다.

## 현재 구조

```text
web/
├─ public/
│  ├─ app-ads.txt
│  └─ assets/official/
├─ src/
│  ├─ main.ts
│  ├─ config/env.ts
│  ├─ features/
│  │  ├─ routing/pathResolver.ts
│  │  └─ admin/
│  │     ├─ AdminApp.tsx
│  │     ├─ mountAdmin.tsx
│  │     ├─ components/
│  │     ├─ hooks/
│  │     ├─ styles/
│  │     ├─ types/
│  │     └─ utils/
│  ├─ lib/
│  │  ├─ apiClient.ts
│  │  ├─ firebase.ts
│  │  └─ imageProcessing.ts
│  └─ types/admin.ts
├─ index.html
├─ trip-invite/index.html
├─ package.json
├─ tsconfig.json
└─ vite.config.ts
```

## 라우팅
- `web/src/main.ts`에서 공식 웹과 어드민 웹을 분기한다.
- `/admin`과 `/#/admin`은 로그인 후 현황을 연다. 분석 상세는 `/admin/analytics/{메뉴}`, 데이터 관리는 `/admin/manage/{메뉴}`에서 연다. 주소에서 기간과 적용한 필터를 복원한다.
- 공유 진입점의 나머지 경로는 `index.html`의 공식 홈을 표시한다. `/trip-invite/`는 [앱 초대 안내](../web/README.md#여행-초대-링크-배포) 빌드 결과를 제공한다.
- Render rewrite 설정 전 직접 접근 fallback으로 `/#/admin`을 사용할 수 있다.

## 어드민 인증
- 어드민 로그인 API는 `POST /api/admin/v1/auth/login`이다.
- 로그인 응답의 `accessToken`을 `sessionStorage`의 `oguri_admin_access_token`에 저장한다.
- 이후 어드민 API 요청에는 `Authorization: Bearer {token}`을 주입한다.
- 자동 로그인을 선택하면 서버가 30일짜리 암호화 쿠키를 발급한다. 브라우저를 다시 열거나 액세스 토큰이 만료되면 `POST /api/admin/v1/auth/session`으로 새 토큰을 받는다. 세션을 복원할 수 없으면 로그인 화면으로 돌아간다.
- `POST /api/admin/v1/auth/logout`은 서버의 자동 로그인 세션을 폐기하고 브라우저 쿠키를 만료시킨다.
- 서버 어드민 컨트롤러는 `@Hidden`으로 Swagger에 노출하지 않는다.

## 어드민 UI 레이아웃
- 현황과 분석 메뉴는 서버 집계를 조회한다. 장소·국가·사용자·공휴일 목록은 해당 관리 메뉴를 열 때 불러온다.
- 화면이 1360px 이상이면 관리 목록과 편집 양식을 나란히 표시한다. 좁은 화면에서는 목록에서 항목을 선택해 편집 양식을 연다.
- 장소 관리에서는 국가, Storage 슬러그, 추천 기간 두 구간, 비행시간과 항공권 링크, 기간별 날씨, 이미지, 체험을 편집한다. 화면별 경로와 필터는 [화면 레이아웃](./WEB_ADMIN_LAYOUT.md)을 따른다.

## Firebase 이미지 정책
- 장소 이미지는 crop/압축 후 Firebase Storage에 업로드한다.
- 장소 이미지 출력 폭은 1280px이다.
- 체험 썸네일 출력 폭은 1200px이다.
- 압축 목표는 800KB 이하이고, 최소 품질은 0.45, 최대 품질은 0.92이다.
- 장소 이미지 경로는 `places/{countrySlug}/{citySlug}/{index}.jpg`이다.
- 체험 썸네일 경로는 `places/{countrySlug}/{citySlug}/experiences/{index}.jpg`이다.
- `{countrySlug}`, `{citySlug}`는 `^[a-z0-9]+(?:-[a-z0-9]+)*$`만 허용한다.
- Storage slug 추천 목록은 하드코딩하지 않고 DB에 저장된 장소 이미지/체험 썸네일 URL에서 추출한다.
- 새 파일명 번호는 현재 폼의 이미지/체험 URL에서 읽은 최대 번호 + 1을 사용한다.
- 삭제 대상 판정은 URL token이 아니라 Firebase object path 기준으로 처리한다.

## 이미지 정리 정책
- 장소 수정 시 폼에서 제거된 기존 장소 이미지와 체험 썸네일은 저장 성공 후 Firebase에서 삭제한다.
- 장소 삭제 시 해당 장소의 모든 장소 이미지와 체험 썸네일을 Firebase에서 삭제한다.
- 장소 편집 중 새로 업로드한 이미지는 폼 초기화 또는 다른 장소 불러오기 시 Firebase에서 정리한다.
- 새로 업로드한 이미지를 저장 전 교체/삭제하면 즉시 Firebase에서 삭제한다.
- Firebase 삭제 실패는 장소 저장/삭제 완료 메시지에 실패 건수로 표시한다.

## 서버 어드민 API
- Prefix: `/api/admin/v1`
- 인증: `POST /api/admin/v1/auth/login`으로 토큰 발급 후 `Authorization: Bearer {token}` 사용

### 인증
- `POST /api/admin/v1/auth/login`

### 분석
- 현황·사용자·유입·추천 탐색·여행 계획·이벤트·수집 상태는 `GET /api/admin/v1/analytics/{메뉴}`로 조회한다.
- 탐색 분석은 `POST /api/admin/v1/analytics/explore`를 사용한다. 리포트·세그먼트·캠페인은 같은 인증 아래에서 관리한다. [집계 API 목록](./WEB_ADMIN_PLAN.md#집계-api-초안)

### 국가
- `GET /api/admin/v1/countries`
- `POST /api/admin/v1/countries`
- `PUT /api/admin/v1/countries/{countryId}`
- `DELETE /api/admin/v1/countries/{countryId}`

국가 요청에는 `name`, `currencyCode`, `bigMacIndex`가 들어간다. 응답은 `id`를 함께 반환한다.

### 장소
- `GET /api/admin/v1/destinations`
- `POST /api/admin/v1/destinations`
- `PUT /api/admin/v1/destinations/{destinationId}`
- `DELETE /api/admin/v1/destinations/{destinationId}`

장소 요청/응답 주요 필드:
- `countryId`
- `name`
- `summary`
- `description`
- `recommendStartMonth1`, `recommendEndMonth1`
- `recommendStartMonth2`, `recommendEndMonth2`
- `flightTimeMinutes`
- `flightUrl`
- `weatherTemp1`, `weatherPrecipitationMm1`
- `weatherTemp2`, `weatherPrecipitationMm2`
- `images`
- `experiences`

`images` 항목:
- `imageUrl`
- `isThumbnail`
- `sortOrder`

`experiences` 항목:
- `title`
- `description`
- `thumbnailUrl`
- `link`
- `sortOrder`

장소 응답에는 `id`와 `countryName`이 있으며, 이미지와 체험 항목에도 각각 `id`가 있다.

### 사용자
- `GET /api/admin/v1/members`
- `POST /api/admin/v1/members`
- `PUT /api/admin/v1/members/{memberId}`
- `DELETE /api/admin/v1/members/{memberId}`

생성·수정 요청은 `nickname`, `preferredDayOff`, `remainingDayOff`, `onboardingCompleted`를 받는다. 생성에는 본문의 `id`, 수정에는 경로의 `memberId`를 사용한다. 응답은 `id`와 `updatedAt`을 함께 반환한다.

### 공휴일
- `GET /api/admin/v1/public-holidays`
- `POST /api/admin/v1/public-holidays`
- `PUT /api/admin/v1/public-holidays/{holidayId}`
- `DELETE /api/admin/v1/public-holidays/{holidayId}`

공휴일 요청에는 `holidayDate`, `name`, `isActualHoliday`가 들어간다. 응답은 `id`를 함께 반환한다.

## 환경 변수 작성 위치
- 웹은 Vite의 `envDir: ".."` 설정에 따라 프로젝트 루트 `.env`를 읽는다. `web/src/config/env.ts`는 React 진입점에 필요한 값을 초기화할 때 검사한다.
- 서버 설정은 실행 환경의 환경 변수 또는 `server/src/main/resources/application-local.yaml`에 둔다. Spring의 설정과 Vite의 `.env` 로딩은 별개다. [application.yaml](../server/src/main/resources/application.yaml)

### 서버 변수
- `SPRING_DATASOURCE_URL`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`
- `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE`
- `SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE`
- `SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT`
- `SPRING_DATASOURCE_HIKARI_MAX_LIFETIME`
- `SPRING_DATASOURCE_HIKARI_LEAK_DETECTION_THRESHOLD`
- `SPRING_MAIN_LAZY_INITIALIZATION`
- `SPRING_DATA_JPA_REPOSITORIES_BOOTSTRAP_MODE`
- `SPRING_JPA_HIBERNATE_DDL_AUTO`
- `PORT`
- `JWT_SECRET`
- `JWT_ACCESS_TOKEN_VALIDITY_SECONDS`
- `JWT_REFRESH_TOKEN_VALIDITY_SECONDS`
- `APPLE_CLIENT_ID`
- `GOOGLE_WEB_CLIENT_ID`
- `AUTH_HTTP_CONNECT_TIMEOUT_MILLIS`
- `AUTH_HTTP_READ_TIMEOUT_MILLIS`
- `ADMIN_USERNAME`
- `ADMIN_PASSWORD`
- `ADMIN_SESSION_SECRET`
- `ADMIN_SESSION_VALIDITY_SECONDS`
- `ADMIN_AUTH_ALLOWED_ORIGINS`는 쿠키를 사용하는 어드민 인증 요청의 출처 목록이다. 기본값은 `https://www.oguri.kr,https://oguri.kr`이다.
- `ANALYTICS_COLLECTION_ENABLED`는 자체 수집을 제어한다. 기본값은 `true`다.
- `ANALYTICS_TEST_RUN_CODE`는 검증 서버에서 테스트 이벤트를 수신하고 조회할 때만 설정한다.

### 웹 변수
- `VITE_API_BASE_URL`
  - 운영 자동 로그인은 웹과 API가 같은 사이트에서 HTTPS로 제공되어야 한다. 운영 API는 `https://api.oguri.kr`을 사용한다. 로컬에서는 웹·API 주소의 호스트를 모두 `localhost`로 맞추고 웹 주소를 `ADMIN_AUTH_ALLOWED_ORIGINS`에 넣는다.
- `VITE_FIREBASE_API_KEY`
- `VITE_FIREBASE_AUTH_DOMAIN`
- `VITE_FIREBASE_PROJECT_ID`
- `VITE_FIREBASE_STORAGE_BUCKET`
- `VITE_FIREBASE_MESSAGING_SENDER_ID`
- `VITE_FIREBASE_APP_ID`
- `VITE_FIREBASE_MEASUREMENT_ID` (선택)
- `VITE_PLAY_STORE_URL` (선택)
- `VITE_APP_STORE_URL` (선택)
- `ANDROID_APP_LINKS_SHA256`, `IOS_UNIVERSAL_LINKS_APP_ID`는 초대 링크 연결 파일용 빌드 변수다. [초대 배포 안내](../web/README.md#여행-초대-링크-배포)

## Render Static Web 배포
- Root Directory: `web`
- Build Command: `npm ci && npm run build`
- Publish Directory: `dist`
- Rewrite Rule: `/* -> /index.html`. 여행 초대 경로와 연결 파일의 응답은 [웹 배포 가이드](../web/README.md)를 따른다.

## 분석 배포와 검증

1. 서버를 먼저 배포하고 PostgreSQL의 `V53__add_admin_analytics.sql` 적용을 확인한다.
2. 웹을 배포하고 로그인 후 현황, 상세 주소, 관리 메뉴를 연다. 수집 시작일은 각 원천의 첫 기록에 따라 표시된다.
3. 검증 서버에 별도의 PostgreSQL을 연결하고 `ANALYTICS_TEST_RUN_CODE`를 설정한다. 앱 빌드의 `local.properties`에 같은 `analytics.test.run.code`를 지정한다. 디버그 빌드에서는 `analytics.debug.enabled=true`도 설정한다. 앱에서 기록한 이벤트를 어드민의 **수집 상태 → 테스트 이벤트**에서 조회한다.
4. Android·iOS 출시 후보로 수집과 보고서를 대조한다. 운영 리포트 이관 결과와 Amplitude 수신 종료 시점은 [전환 순서](./WEB_ADMIN_PLAN.md#전환-순서)에 따라 기록한다.

로컬 PostgreSQL에서 서버 통합 테스트를 실행하려면 `python3 scripts/verify_travel_postgres.py`를 사용한다. 웹은 `npm --prefix web test`와 `npm --prefix web run build`로 확인한다.

## 주의 사항
- 어드민 비밀값은 서버 환경변수에만 둔다.
- 웹의 Firebase 값은 공개 가능한 client config이지만, Storage 보안 규칙은 별도로 관리해야 한다.
- 보안 강화를 위해 추후 IP 제한 또는 별도 Admin Auth로 확장할 수 있다.

## Firebase 이미지 경로 예시
- 공개 URL 예시: `https://firebasestorage.googleapis.com/v0/b/oguri-74e46.firebasestorage.app/o/places%2Faustralia%2Fbrisbane%2F1.jpg?alt=media&token=...`
- object path 예시: `places/australia/brisbane/1.jpg`
- 체험 썸네일 object path 예시: `places/australia/brisbane/experiences/1.jpg`
