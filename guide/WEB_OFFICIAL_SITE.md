# WEB_OFFICIAL_SITE

## 목적
- 오구리 공식 웹(`/`)에서 앱 핵심 가치를 빠르게 전달하고 스토어 설치로 자연스럽게 전환한다.
- 앱 내 UX 라이팅 톤(`...해볼까요?`, 부담 없는 제안형)을 웹에서도 일관되게 사용한다.
- 공식 사이트와 어드민이 HTML 진입점을 공유한다. `/trip-invite/`는 앱 열기·설치를 안내하는 별도 HTML 진입점이다. [초대 배포 안내](../web/README.md#여행-초대-링크-배포)

## 현재 구조
- 공식 홈 시안의 HTML·CSS·애니메이션은 `web/index.html`의 `#official-home`에 둔다.
- `web/src/main.ts`에서 공식 홈을 표시하거나 어드민의 React 진입점을 불러온다. 경로 판정은 `web/src/features/routing/pathResolver.ts`가 맡는다.
- 여행 초대: [trip-invite/index.html](../web/trip-invite/index.html), [travelInviteModel.ts](../web/src/features/routing/travelInviteModel.ts)

## 반영된 화면 구성
- 고정 내비게이션과 앱 받기 링크
- 메인 문구, 스토어 버튼, 연차 조합 애니메이션
- 앱 홈 화면을 담은 다크 패널
- 연차 조합, 여행 동선, 추천 여행지, 저장 기능 소개
- FAQ, 앱 설치 안내, 푸터

## UX 라이팅 기준
- 참고 문자열 리소스:
  - `composeApp/src/commonMain/composeResources/values-ko/strings.xml`
  - 예시 키: `home_greeting_question`, `share_period_description`, `share_default_fallback_message`
- 톤 가이드:
  - 명령형보다 제안형 문장 사용
  - 과장보다 "쉽게/부담 없이" 뉘앙스 유지
  - 한 문장 길이를 짧게 유지
  - 앱의 "연차 조합 추천" 포지셔닝을 흐리지 않는다.

## 스토어 링크 설정
- 공식 웹은 아래 환경변수를 읽는다.
  - `VITE_PLAY_STORE_URL`
  - `VITE_APP_STORE_URL`
- 값이 비어 있으면 시안 HTML에 적힌 스토어 상세 페이지 주소를 사용한다.
- 공식 홈의 스토어 클릭과 캠페인 링크 연결은 `web/src/main.ts`와 `web/src/features/acquisition/websiteAnalytics.ts`에서 처리한다.

## 환경 변수
- 공식 홈은 Firebase 설정 없이 표시된다. 유입 이벤트 수집에는 `VITE_API_BASE_URL`이 필요하다.
- 어드민에는 [웹 환경 변수](WEB_ADMIN_SETUP.md#웹-변수)를 설정한다.

## 홍보 에셋 교체 경로
시안은 아래 로고·화면 이미지의 공식 웹 주소를 사용한다. 캐릭터 이미지 3개와 여행 동선 목업은 HTML에 포함되어 있다.

- `web/public/assets/official/screenshots/home-screen.png`
- `web/public/assets/official/screenshots/calendar-screen.png`
- `web/public/assets/official/screenshots/my-page-screen.png`
- `web/public/assets/official/screenshots/hero-back-card.png`
- `web/public/assets/official/store/play-store-logo.png`
- `web/public/assets/official/store/app-store-logo.png`
- `web/public/assets/official/app-icon.png`
- `web/public/assets/official/share-thumbnail.png`
- 앱 여행 초대 공유는 같은 에셋 디렉터리의 `travel-invite-thumbnail.png`를 사용한다. 초대 전용 이미지와 Open Graph 태그는 웹 배포 브랜치 `release-web`에서 관리한다. [에셋 가이드](../web/public/assets/official/README.md)

## 푸터 외부 링크
- 건의하기: Google Form
- 서비스 이용약관: Notion
- 개인정보 처리방침: Notion
- 링크는 `web/index.html`의 푸터에 둔다.

## 운영 체크리스트
- 실제 스토어 상세 페이지 URL로 `VITE_PLAY_STORE_URL`, `VITE_APP_STORE_URL` 설정
- 배포 후 모바일/데스크톱에서 CTA 클릭 동작 확인
- `/admin` 직접 접근을 위해 Render rewrite rule 확인
- `/#/admin` fallback 진입 확인
- `/trip-invite/` 페이지, Android·iOS 연결 파일과 초대 공유 썸네일 응답 확인
- `/app-ads.txt` 배포 결과 확인
- 푸터 외부 링크 확인

## 레퍼런스 반영 포인트
- 참고 사이트:
  - `https://www.websoso.kr/`
  - `https://hearit-landing.pages.dev/`
  - `https://perfect-break-finder.lovable.app`
- 반영 의도:
  - 첫 화면에서 즉시 CTA가 보이는 구조
  - Hero/Feature/Preview/CTA/Footer의 명확한 랜딩 흐름
  - 다크 히어로와 라이트 본문 대비
  - 문구는 오구리 앱 `strings.xml` 톤(제안형, 부담 없는 문장) 유지
