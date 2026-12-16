# 여행 가계부 기능 명세

오구리 모바일에서 여행별 지출을 기록하고, 예산과 지출 통계를 확인하고, 여행 멤버끼리 정산한다. 화면 배치와 한국어 문구는 Figma의 `Screen` 페이지를 따른다. [가계부 상황별 화면 명세][figma-states]

## 1. 진입과 지출 목록

- 여행 상세 상단의 `일정 | 가계부` 탭으로 진입한다. 처음에는 `일정`을 연다. 두 탭은 여행 제목과 `더보기`를 함께 쓰고, 뒤로 가면 여행 상세를 나간다. `더보기`에는 가계부 행을 두지 않는다. [탭 시안][figma-tabs]
- 탭은 불러오는 중·조회 실패·오프라인에서도 표시하고, 여행을 열 수 없을 때만 숨긴다. 오프라인 배너는 탭 아래에 둔다. `일정` 탭에는 지출 금액을 표시하지 않는다.
- `지출 통계`와 `정산`은 탭 없이 각자의 제목을 쓰는 하위 화면으로 연다. 뒤로 가면 `가계부` 탭으로 돌아온다. 탭을 바꿔도 날짜 필터와 목록 위치를 유지한다.
- 가계부 탭은 `지금까지 쓴 돈`·예산 카드, `통계 · 여행 중`과 `정산` 바로가기, 날짜 필터, 지출 내역, 하단 고정 `+ 지출 추가` 순서다. 하단 탭은 숨긴다. [가계부 시안][figma-ledger]
- `전체`, `여행 전`, `1일차` 이후 일차 칩은 지출 목록에 적용한다. `전체`는 여행 중 내역을 최신 일차부터 보여주고 `여행 전`을 별도 그룹으로 둔다. 그룹 헤더에는 날짜 또는 `여행 전`과 소계를 표시한다. 요약 카드에는 여행 전체 기준 수치를 유지한다.
- 행에는 카테고리 아이콘, 지출 내용, 카테고리명과 결제자, 원화 금액을 표시한다. 본인이 냈으면 `내가 결제`로 표시한다. 외화 결제는 원래 금액과 통화를 원화 금액 아래에 표시한다. `예산에 포함`을 끈 항목은 `예산 제외`를 함께 표시한다. 행을 누르면 수정 시트를 연다.
- 지출이 없으면 파라솔 오구리와 `아직 지출이 없어요`·`첫 지출을 추가해 보세요`를 표시한다. 가운데 `예산 설정`과 하단 `+ 지출 추가`를 제공한다. 예산을 설정했다면 요약 카드와 칩을 유지하고 목록 자리에 `아직 지출이 없어요`를 표시한다. 필터 결과만 비면 칩을 유지해 다른 일차를 바로 볼 수 있게 한다. [가계부 시안][figma-ledger]

## 2. 지출 추가·수정·삭제

`지출 추가`와 `지출 수정`은 가계부 위에 여는 바텀시트다. 수정은 선택한 지출을 미리 채운다. 시트 본문을 스크롤할 수 있게 하고 `저장`을 하단에 둔다. 수정 시트에는 `지출 삭제`도 둔다. [지출 추가·수정 시안][figma-expense]

| 필드 | 입력과 표시 |
| --- | --- |
| 금액·통화 | 금액을 입력하고 `통화` 시트에서 통화를 선택한다. 시안은 동(VND), 원(KRW), 달러(USD)를 예로 든다. 외화 입력란 아래에 적용 환율과 `약 13,200원`처럼 환산값을 보여주고, 금액이나 통화를 바꾸면 다시 계산한다. 원·동·엔처럼 소수를 쓰지 않는 통화에는 소수점을 입력할 수 없다. |
| 내용 | `어디에 썼나요?`에 직접 입력하거나 `일정에서 고르기`로 여행에 등록한 방문을 선택한다. 선택 시 입력 시트로 돌아간다. |
| 카테고리 | `맛집`, `카페`, `관광`, `숙소`, `교통`, `쇼핑`, `기타` 중 하나를 고른다. [아이콘 시안][figma-icons] |
| 날짜 | `여행 전` 또는 `n일차 · M월 D일`을 고른다. 일차의 표시 날짜는 여행 기간을 기준으로 한다. |
| 예산에 포함 | 추가 시 켜진 상태로 시작한다. 수정 시에는 저장된 값을 표시한다. |
| 결제한 사람 · 함께 쓴 사람 | 결제자는 한 명, 함께 쓴 사람은 여러 명을 고를 수 있다. 본인은 `나`로 표시한다. 시안처럼 두 명이 함께 쓴 13,200원은 `1인당 6,600원`으로 표시한다. |

`일정에서 고르기`는 장소 수, 지도와 일차별 범례, 일차별 방문 목록을 보여준다. 선택한 행은 체크로 표시한다. 일정에 방문이 없으면 `일정에 추가한 장소가 없어요`와 `직접 입력`을 표시한다. `직접 입력`이나 선택 시트 닫기로 돌아와도 열려 있는 지출 입력을 이어갈 수 있다. [일정 선택 시안][figma-expense]

| 상황 | 화면 반응 |
| --- | --- |
| 금액·내용·카테고리·함께 쓴 사람 중 빠진 값이 있음 | `저장` 비활성. 금액과 내용을 입력하고 카테고리를 고르지 않았으면 `카테고리를 골라 주세요`를 표시한다. |
| 수정 시트에서 삭제 실패 | 시트에 `삭제하지 못했어요`를 표시하고 `다시 시도`는 삭제를 다시 요청한다. |
| 추가·수정 성공 | 가계부로 돌아가 목록·합계·예산·정산 요약을 갱신한다. `지출을 추가했어요` 또는 `지출을 수정했어요`를 표시한다. 저장 직후 예산 이내에서 초과로 바뀌면 `예산을 넘었어요` 한 건을 표시한다. |
| 저장 실패 | 시트에 `저장하지 못했어요`와 `입력한 내용은 남아 있어요`를 표시한다. 시트에서 입력을 보존하고 `다시 시도`를 제공한다. 시트를 닫으면 초안을 비운다. 이미 보낸 요청의 응답이 불명확하면 목록에서 해당 요청을 재시도할 수 있다. |
| 다른 멤버가 같은 지출을 먼저 수정 | 시트에 `다른 멤버가 이 지출을 수정했어요`와 저장된 값을 보여준다. 내 입력을 유지하고 `저장된 내용 쓰기` 또는 `내 입력으로 저장`을 선택하게 한다. |
| 입력 중 닫기·뒤로 가기 | 변경이 없으면 바로 닫는다. 변경했다면 `저장하지 않고 닫을까요?`에서 왼쪽 회색 `닫기`, 오른쪽 민트 `계속 작성`를 표시한다. [저장 없이 닫기 시안][figma-discard] |

목록에서 지출 행을 왼쪽으로 밀면 `삭제`가 드러난다. 삭제가 확정되면 기존 행 위치에 `{지출 내용} 지출을 삭제했어요`와 되돌리기를 표시하고 소계·요약을 갱신한다. 되돌리기가 확정되면 원래 위치와 합계를 복구한다. 마지막 지출을 삭제해도 되돌릴 수 있어야 한다. 수정 시트에서 삭제하면 `이 지출을 삭제할까요?`에 지출 내용과 원화 금액을 보여주고 `취소`·`삭제`를 제공한다. 삭제 성공 시 가계부로 돌아가 `지출을 삭제했어요`를 표시한다. 다른 멤버가 먼저 삭제한 경우 `이미 삭제된 지출이에요`를 표시하고 목록을 다시 불러온다. [다이얼로그 시안][figma-dialogs] · [스낵바 시안][figma-snackbars]

## 3. 예산과 지출 통계

- `예산 설정` 시트에서 여행 전체 예산을 원화로 입력하고 1인당 예산을 확인한다. 기존 예산은 요약 카드의 `예산 수정`에서 연다. `저장` 완료 시 남은 예산을 다시 계산하고 `예산을 저장했어요`를 표시한다. `예산 삭제`는 `예산을 삭제할까요?`로 한 번 확인한다. 삭제 완료 시 지출 내역을 계속 보여주고 `예산을 삭제했어요`를 표시한다. [예산 시안][figma-summary]
- `지금까지 쓴 돈`과 날짜별 소계에는 모든 지출을 포함한다. 사용한 예산은 `예산에 포함`이 켜진 지출의 원화 합계다. `남은 예산`은 전체 예산에서 사용한 예산을 뺀 금액이다. 초과하면 주황 진행 막대와 `{금액}원 초과`를 함께 표시한다. 시안에서 쓴 돈 1,404,700원 중 항공권 780,000원을 제외하면, 2,000,000원 예산에서 1,375,300원이 남는다. [예산 제외 시안][figma-ledger]
- `지출 통계`는 `전체`와 `여행 중`을 전환한다. `여행 중`은 여행 전 지출을 뺀 범위다. 선택 범위의 쓴 돈, 하루 평균, 카테고리별 금액·비율·막대, 날짜별 금액을 표시한다. 가계부 바로가기는 시안처럼 `여행 중`의 지출이 가장 큰 카테고리와 금액을 보여준다. [지출 통계 시안][figma-summary]

## 4. 정산

- 가계부의 `정산` 카드에 내가 받을 돈 또는 보낼 돈을 표시한다. 상세는 상대와 원화 금액, `정산 내용 복사`, `함께 쓴 돈`과 `1인당`, 멤버별 `낸 돈`과 받을 돈·보낼 돈을 보여준다. `예산 제외` 지출도 함께 쓴 사람 기준으로 정산에 포함한다. [정산 시안][figma-summary]
- `정산 내용 복사`는 이름·금액을 텍스트로 복사한다. 복사 성공 시 `정산 내용을 복사했어요`를 표시한다.
- `정산 완료`를 누르면 `정산을 완료할까요?`에 `보내는 사람 → 받는 사람`과 금액을 표시한다. `완료`가 확정되면 `정산을 완료했어요`를 표시하고 완료 화면에서 `받음`·`보냄`으로 표시한다. `정산 완료 취소`를 누르면 `정산 완료를 취소할까요?`로 확인하고 해당 금액을 받을 돈·보낼 돈으로 다시 표시한다.
- 완료 후 지출이 바뀌면 이미 정산한 금액을 반영해 달라진 금액만 받을 돈·보낼 돈으로 표시한다. 멤버가 정산이 남은 채 `여행 나가기`를 누르면 `이 여행에서 나갈까요?`에 남은 받을 돈·보낼 돈을 표시하고 `취소`·`나가기`를 제공한다. [상황별 화면 명세][figma-states] · [다이얼로그 시안][figma-dialogs]

## 5. 연결 상태

| 상태 | 표시와 가능한 행동 |
| --- | --- |
| 첫 조회 중 | 요약, 카드, 칩, 목록 구조의 스켈레톤. `지출 추가` 비활성. |
| 조회 실패 | `정보를 불러오지 못했어요`·`일정은 그대로 볼 수 있어요`와 `다시 시도하기`. `일정` 탭으로 바꿔 일정을 볼 수 있다. |
| 오프라인에서 확인된 내역이 있음 | 상단 `오프라인 · 마지막으로 확인한 내역이에요` 배너와 읽기 전용 목록. 지출 추가·수정·삭제, 예산 변경, 정산 상태 변경은 비활성화한다. 화면을 보는 동안 주기적으로 다시 연결한다. |

연결 상태와 목록이 비어 있는 상태를 구분한다. [가계부 시안][figma-ledger] · [상황별 화면 명세][figma-states]

## 6. 기존 구현 재사용

| 구현 영역 | 재사용할 코드와 적용 방법 |
| --- | --- |
| 진입·내비게이션 | `TravelPlanRoute`가 선택한 탭과 가계부 하위 화면을 보관하고 `TravelPlanScreen`이 `TravelPlanTabs` 아래에 가계부를 그린다. 가계부 ViewModel은 `MainNavHost`의 여행 상세 경로에서 여행·계정 세션에 묶는다. 미정산 안내는 `TravelMembersRoute`의 나가기 흐름에 연결한다. [TravelPlannerRoute.kt][code-trip-route] · [TravelPlanTabs.kt][code-tabs] · [TravelCollaborationRoute.kt][code-more] · [MainNavHost.kt][code-nav] |
| 화면·입력 | `TravelPlannerPage`, `TravelBottomAction`, `TravelChoiceChip`, `TravelFormSheet`의 헤더·시트·칩·버튼과 `TravelVisitEditor`의 입력·충돌 알림 배치를 활용한다. 가계부 날짜에는 기존 `TravelDates`와 일차 표시를 사용한다. [화면 공용 코드][code-page] · [폼 시트][code-sheet] · [선택 칩][code-chips] · [방문 편집][code-editor] · [여행 모델][code-trip] |
| 일정에서 고르기 | `TravelOverviewSheet`의 `PlatformTravelMap`, 일차별 마커·범례와 일차 그룹 목록을 활용한다. 지출에 장소를 연결할 때 방문 ID로 식별한다. 목록으로도 선택할 수 있게 해 지도 로딩 여부와 장소 선택을 분리한다. [TravelOverviewSheet.kt][code-overview] |
| 삭제·되돌리기 | `TravelPlanScreen`의 `TravelVisitRow`, `TravelRemovedVisitRow`를 참고해 행 밀기와 원래 위치의 되돌리기를 구현한다. 삭제는 스크린리더의 별도 동작에서도 실행할 수 있어야 한다. [TravelPlanScreen.kt][code-list] |
| 빈 화면·실패·피드백 | `TravelPlansEmpty`의 제목·보조 문구·버튼 배치, `img_oguri_parasol`과 `img_oguri_empty`, `SkeletonBox`, `OguriSnackBarHost`, `ConfirmAlertDialog`를 활용한다. 저장 없이 닫는 확인창은 가계부 호출에서만 시안의 버튼 순서를 지정한다. [빈 화면][code-empty] · [스켈레톤][code-skeleton] · [스낵바][code-snackbar] · [확인창][code-dialog] |
| 인증·공동 변경 | `AuthRequestExecutor.executeForSession`과 여행의 멤버십·변경 버전·요청 ID·삭제 되돌리기 패턴을 활용한다. 서버에서는 멤버 확인과 행 잠금 흐름을 사용한다. [여행 플래너 구현 가이드](../plan/TRAVEL_PLANNER_IMPLEMENTATION.md) · [TravelPlanService.kt][code-service] |
| 환율 | `ExchangeService`의 외부 시세 조회와 통화 코드 정규화를 활용한다. 현재 `getExchangeRateInfo`는 화면 표시에 맞춰 환율을 정수로 절삭하므로, 가계부 환산에는 절삭 전 환율과 기준 시각을 제공해야 한다. 통화 이름은 모바일의 `toCurrencyDisplayName()`을 활용한다. [ExchangeService.kt][code-exchange] · [통화 이름][code-currency] |

모바일은 `commonMain`의 여행 플래너에 가계부 화면을 추가한다. `OguriTheme`로 시안의 색과 타이포그래피를 적용하고, 하단 버튼과 시트에 시스템 바·키보드 인셋을 적용한다. 아이콘이나 색으로만 표현된 선택·초과·정산 방향에는 텍스트나 접근성 이름을 붙인다. 신규 문자열은 `values`, `values-ko`, `values-ja`, `values-zh`의 Compose 리소스로 관리한다. [디자인 시스템](DESIGN.md) · [모바일 코드 규칙](MOBILE_CODE_STYLE.md)

## 7. 구현 계약 초안

### 지출과 집계의 책임

- 여행은 가계부의 식별 범위, 기간과 시간대, 멤버와 방문을 제공한다. 지출은 자체 ID·버전, 내용·카테고리, `여행 전` 또는 현지 날짜, 연결된 방문 ID, 결제자와 분담자, 예산 포함 여부를 가진다. 직접 입력한 지출은 방문 연결 없이 저장한다. 지출에 저장한 내용과 날짜를 기록의 기준으로 삼고, 선택한 방문이 `FLIGHT`이면 가계부 카테고리는 `교통`으로 매핑하는 안을 제안한다.
- 지출에는 원통화 금액·통화 코드와 저장 시 적용한 환율·기준 시각·원화 환산액을 함께 기록한다. 저장·집계는 정수 최소 화폐 단위와 정확한 십진 환율로 계산하는 안을 제안한다. `KRW`는 그대로 합산한다. 저장된 원화 금액을 목록·예산·통계·정산에서 공통으로 사용하면 이후 환율 갱신으로 금액이 움직이는 일을 피할 수 있다.
- 지출 저장 조건은 유효한 양수 금액, 공백을 제외한 내용, 지원 통화와 날짜, 결제자 한 명과 한 명 이상의 분담자로 제안한다. 결제자와 분담자는 여행 멤버 ID로 제출한다. 서버는 요청 당시의 멤버십으로 선택값을 검증한다.
- 가계부는 `지금까지 쓴 돈`, 예산에 포함된 금액, 기간별·카테고리별 합계를 계산한다. 정산은 지출마다 선택된 분담자에게 균등 배분하고, 멤버별 `낸 돈 - 분담액`으로 순액을 구한다. 원 단위 나머지를 배분한 뒤에도 분담액의 합이 원화 지출액과 같아야 한다. 완료한 정산 금액을 기록해 이후 수정 시 차액을 구하고, 완료 취소는 해당 완료 기록의 효과를 되돌린다.

### 서버와 모바일의 연결

- `develop-backend`의 API는 여행 ID 아래에 가계부 조회, 지출 추가·수정·삭제·복구, 예산 설정·삭제, 정산 완료·취소를 제공한다. API 경로는 `/api/v1/trips/{tripId}/ledger`를 기준으로 협의한다. 가계부 조회는 버전과 확정된 목록·집계·정산 상태를, 환율 조회는 선택 통화의 환율과 기준 시각을 제공한다. 여행 권한을 조회와 쓰기마다 검증하고, 입출력은 DTO로 전달한다. 서버가 원화 환산·집계·정산의 확정값을 반환한다. [서버 가이드](GEMINI.md)
- 쓰기는 요청 ID와 내용을 짝지어 같은 요청의 중복 적용을 막는다. 지출 변경은 편집을 시작한 지출 버전, 정산 완료는 확인창에 제시한 금액의 기준 버전을 대조한다. `내 입력으로 저장`은 사용자가 확인한 최신 지출 버전으로 다시 시도한다. 그 사이 지출이 다시 바뀌었다면 충돌을 다시 표시한다. 삭제 복구는 원래 삭제 요청과 연결해 한 번만 적용하고, 멤버십을 다시 확인한다.
- 모바일 UI는 domain의 가계부 조회·편집 역할을 호출하고, data는 Ktor DTO를 매핑해 repository 인터페이스를 구현한다. Metro `AppGraph`에서 연결한다. `Route`가 `collectAsStateWithLifecycle()`로 상태를 받고 `Screen`이 상태·콜백만 사용한다. 지출 ID를 목록 키로 쓰고, 서버 확정 상태와 편집 중 입력을 각각 보관한다. [모바일 아키텍처](MOBILE_CONVENTIONS.md)
- ViewModel 작업은 `viewModelScope`에서 실행한다. 화면이 활성 상태인 동안 조회를 관찰하고, 화면·여행·계정이 바뀌면 이전 조회의 취소를 전파한다. 쓰기는 별도 사용자 명령으로 처리해 연타를 막고, 응답이 불명확한 저장을 다시 보낼 때 같은 요청 ID와 내용을 사용한다. 충돌·저장 실패의 입력과 재시도 정보는 UI 상태로 유지한다. 복귀 시 서버의 최신 상태를 확인한다.
- 오프라인에는 여행과 계정이 일치하는 마지막 확정 내역을 사용한다. 기존 여행 복구 저장소의 보호 방식을 참고해 가계부용 보관 정책을 정한다. 접속이 돌아오면 권한과 최신 상태를 확인한다. 여행 접근 종료나 계정 변경이 확인되면 이전 응답을 폐기하고 가계부 데이터와 초안을 화면·보관소에서 정리한다. [여행의 모바일 복구 방식](../plan/TRAVEL_PLANNER_IMPLEMENTATION.md#4-모바일-상태복귀)

### 구현하면서 확정할 정책

| 항목 | Figma에 표시된 범위와 확인할 점 |
| --- | --- |
| 입력 기본값과 일정 변경 | 시안은 VND, 2일차, 본인 결제, 두 멤버 분담을 보여준다. 여러 도시의 초기 통화, 초기 날짜, 분담자 기본값, 방문 선택으로 채울 필드, 여행 기간이 바뀌어 기존 지출이 범위 밖으로 나간 경우의 표시를 확정한다. |
| 환율과 분담 | 지원 통화, 환율 기준일과 조회 실패 처리, 통화별 소수 자릿수, 원화 반올림과 분담 나머지 배정 순서를 확정한다. 시안의 `1,000동 = 55원`은 화면 예시다. |
| 요약과 정산 | `하루 평균`의 일수, 일부 멤버만 함께 쓴 지출이 있을 때 `1인당` 표기, 잔액이 없을 때의 정산 상태, 세 명 이상일 때 정산 상대와 완료 단위를 확정한다. |
| 역할과 복구 | 다른 멤버가 등록한 지출의 수정·삭제 권한, 예산·정산 조작 주체, 나갔거나 탈퇴한 멤버의 지출·정산 기록 처리, 되돌리기 제공 기간, 오프라인 보관 기간을 확정한다. |

## 8. 브랜치별 구현 순서

| 순서 | 브랜치 | 작업 단위 |
| --- | --- | --- |
| 1 | `develop-backend` | 여행 권한과 가계부 조회 계약, 환율·지출 저장, 수정 충돌 및 요청 중복 방지, 삭제·되돌리기를 구현한다. |
| 2 | `develop-mobile` | 여행 상세의 가계부 탭, 지출 목록·필터·오프라인 표시, 추가·수정·일정 선택·삭제 시트를 연결한다. 조회 형태를 맞춘 뒤 모바일 화면과 서버 구현을 병행할 수 있다. |
| 3 | `develop-backend` | 예산·통계 집계, 정산 차액·완료·취소, 나가기 확인에 필요한 미정산 금액을 제공한다. |
| 4 | `develop-mobile` | 예산·통계·정산 화면과 미정산 여행 나가기 다이얼로그를 연결한다. |

구현 확인은 두 흐름으로 시작한다.

1. Figma의 예시 환율로 외화 지출을 추가하고 날짜 필터에서 확인한다. `예산 제외` 수정이 사용 예산에만 반영되는지 확인하고, 밀어서 삭제한 뒤 원래 위치로 되돌린다.
2. 두 멤버가 같은 지출을 수정해 충돌이 표시되고 내 입력이 남는지 확인한다. 정산 완료 후 지출이 변하면 차액만 표시되는지, 연결을 끊으면 마지막 확인 내역으로 전환되고 수정할 수 없는지 확인한다.

[figma-states]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-2502
[figma-tabs]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1371-2213
[figma-ledger]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-227
[figma-expense]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-5
[figma-summary]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-1730
[figma-dialogs]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-2281
[figma-discard]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-2293
[figma-snackbars]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-2348
[figma-icons]: https://www.figma.com/design/0yWNBZYA5pNBRrHKjxr3gk/%EC%98%A4%EA%B5%AC%EB%A6%AC?node-id=1360-2404

[code-trip-route]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/TravelPlannerRoute.kt
[code-tabs]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/component/TravelPlanTabs.kt
[code-more]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/TravelCollaborationRoute.kt
[code-nav]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/core/navigation/MainNavHost.kt
[code-page]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/component/TravelPlannerComponents.kt
[code-sheet]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/component/TravelFormSheet.kt
[code-chips]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/component/TravelCategoryPicker.kt
[code-editor]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/component/TravelVisitEditor.kt
[code-trip]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/domain/model/TravelPlan.kt
[code-overview]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/component/TravelOverviewSheet.kt
[code-list]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/TravelPlanScreen.kt
[code-empty]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/feature/travelplanner/ui/TravelPlansScreen.kt
[code-skeleton]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/core/ui/component/SkeletonBox.kt
[code-snackbar]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/core/ui/component/OguriSnackBar.kt
[code-dialog]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/core/ui/component/ConfirmAlertDialog.kt
[code-service]: ../server/src/main/kotlin/com/bigong/oguri/service/TravelPlanService.kt
[code-exchange]: ../server/src/main/kotlin/com/bigong/oguri/service/ExchangeService.kt
[code-currency]: ../composeApp/src/commonMain/kotlin/com/bigong/oguri/core/util/extension/StringExtensions.kt
