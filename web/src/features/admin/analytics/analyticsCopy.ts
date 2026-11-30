import type { Section } from "./analyticsModel"

const firstInstall = "처음 확인한 앱 설치"

const columnLabels: Readonly<Record<string, string>> = {
  "최초 관측 설치": firstInstall,
  소스: "유입 출처",
  "보고 날짜": "스토어 집계일",
  "최초 다운로드": "첫 다운로드",
  열기: "페이지 방문",
  "스토어 클릭": "스토어 링크 클릭",
  "클릭한 페이지 열기": "스토어 링크를 누른 방문",
  "열기당 클릭 비율": "방문 중 스토어 링크 클릭 비율",
  "고유 회원": "중복을 뺀 회원 수",
  "관측 세션": "확인된 세션",
  "세션당 관측 이용시간": "세션당 기록된 이용 시간",
  "이용시간 수집 세션": "이용 시간을 기록한 세션",
  원천: "데이터 출처",
  "OS 수신": "OS 버전 수신율",
  "제조사 수신": "제조사 수신율",
  "기기 모델 수신": "기기 모델 수신율",
}

const sectionTitles: Readonly<Record<string, string>> = {
  installations: firstInstall,
  "installations-trend": firstInstall + " 추이",
  "acquisition-web": "공식 사이트·여행 초대 페이지",
  "acquisition-web-trend": "웹 방문과 스토어 링크 클릭 추이",
  "store-downloads": "스토어 첫 다운로드",
  "travel-quality": "방문 장소 저장 상태",
  "travel-start": "여행 생성과 참여",
}

const sources: Readonly<Record<string, string>> = {
  "공식 웹·여행 초대 안내": "웹 이벤트",
  "스토어 보고 날짜": "스토어 집계",
  "추천 흐름 · 여행 서버 확정 이력": "추천 기록 · 서버의 여행 생성 기록",
}

const notes: Readonly<Record<string, string>> = {
  "자체 수집을 도입한 뒤 처음 확인한 설치입니다. 이전 버전에서 업데이트한 설치도 포함될 수 있습니다.":
    "오구리에서 자체 집계를 시작한 뒤 처음 확인한 설치예요. 기존 앱을 업데이트한 경우가 포함될 수도 있어요.",
  "노출부터 24시간을 관측해 순서대로 이어진 행동을 셉니다. 전체 플랫폼 기준입니다.":
    "추천이 노출된 뒤 24시간 동안 같은 추천의 클릭과 여행 생성을 순서대로 확인해요. 모든 플랫폼을 합산해요.",
  "기존 기록은 단계별로 집계합니다.": "기존 기록은 추천에서 한 행동을 단계별로 따로 세어요.",
  "스토어 집계가 없는 날짜는 데이터 미제공으로 봅니다.": "등록된 스토어 집계가 없는 날짜는 수치를 표시하지 않아요.",
  "가입 플랫폼으로 대상을 선택하고 같은 계정의 모든 플랫폼에서 발생한 활동으로 재방문을 확인합니다.":
    "가입한 플랫폼으로 대상을 고르고, 같은 계정이 어느 플랫폼에서든 다시 활동하면 재방문으로 세어요.",
  "전체 활성 회원은 여러 기기에서 활동해도 계정당 한 번만 셉니다.": "회원이 여러 기기에서 활동해도 한 계정은 한 번만 세어요.",
  "여행 이력은 전체 플랫폼으로 집계합니다.":
    "모든 플랫폼의 여행 기록을 합산해요. ‘7일 이내 활성화’는 여행을 만든 뒤 7일 안에 날짜를 지정해 장소를 저장한 경우예요.",
  "출발 8일 이상 전에 시작한 여행에서 새 세션에 편집하거나 일정 확인 행동을 한 경우를 셉니다.":
    "출발 8일 이상 전에 시작한 여행이 대상이에요. 새 세션에서 일정을 편집하거나 확인한 경우를 세어요.",
  "사용자와 여행의 조합마다 한 번씩 셉니다.": "같은 사용자의 같은 여행은 한 번만 세어요.",
  "선택 기간에 종료한 여행을 기준으로 계정별 첫 종료를 사용합니다.":
    "조회 기간에 여행을 마친 계정마다 처음 마친 여행을 기준으로 세어요.",
  "첫 관측 여행을 만든 계정이 새 세션에서 같은 여행을 연 경우를 셉니다.":
    "조회 기간에 처음 확인한 여행 생성이 기준이에요. 같은 계정이 새 세션에서 그 여행을 다시 열면 재방문으로 세어요.",
}

export const analyticsColumnLabel = (label: string): string => columnLabels[label] ?? label

export const analyticsUnitText = (unit?: string | null): string => unit === "흐름" || unit === "설치" ? "건" : unit ?? ""

export function analyticsSectionText(section: Section): Section {
  const originalNote = section.note
  const note = originalNote && (notes[originalNote] ?? (section.key.startsWith("explore-funnel")
    ? originalNote.replace("관측 부족", "기록 부족").replace("확정 분모", "관측을 마친 첫 단계 대상")
    : originalNote))
  return {
    ...section,
    title: sectionTitles[section.key] ?? section.title,
    source: sources[section.source] ?? section.source,
    note,
    columns: section.columns.map(column => ({ ...column, label: analyticsColumnLabel(column.label) })),
  }
}
