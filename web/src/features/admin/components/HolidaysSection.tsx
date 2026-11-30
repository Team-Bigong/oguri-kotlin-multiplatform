import React from "react"
import { PublicHoliday } from "../../../types/admin"
import { HolidayFormState } from "../types/adminLocalTypes"
import { AdminManagementWorkspace } from "./AdminManagementWorkspace"
import { ActionButton } from "./ActionButton"

type HolidaysSectionProps = {
  totalCount: number
  selectedItem?: PublicHoliday
  holidayFormState: HolidayFormState
  setHolidayFormState: React.Dispatch<React.SetStateAction<HolidayFormState>>
  filteredPublicHolidays: PublicHoliday[]
  holidayListSearchKeyword: string
  setHolidayListSearchKeyword: (value: string) => void
  onSubmitHoliday: () => void
  onDeleteHoliday: (holidayId: number) => void
  onResetHolidayForm: () => void
}

export const HolidaysSection = ({
  totalCount,
  selectedItem,
  holidayFormState,
  setHolidayFormState,
  filteredPublicHolidays,
  holidayListSearchKeyword,
  setHolidayListSearchKeyword,
  onSubmitHoliday,
  onDeleteHoliday,
  onResetHolidayForm
}: HolidaysSectionProps): React.JSX.Element => {
  return (
    <AdminManagementWorkspace entity="공휴일" searchLabel="날짜나 이름으로 검색" search={holidayListSearchKeyword}
      onSearch={setHolidayListSearchKeyword} items={filteredPublicHolidays} totalCount={totalCount}
      selectedItem={selectedItem} onReset={onResetHolidayForm} onDelete={onDeleteHoliday}
        title={holiday => holiday.name}
        detail={holiday => `${holiday.holidayDate} · ${holiday.isActualHoliday ? "실제 공휴일" : "참고용 날짜"}`}
        onSelect={holiday => setHolidayFormState({
          selectedId: holiday.id,
          holidayDate: holiday.holidayDate,
          name: holiday.name,
          isActualHoliday: holiday.isActualHoliday,
        })}>
        <form className="admin-stack" onSubmit={event => {
          event.preventDefault()
          onSubmitHoliday()
        }}>
          <label>
            공휴일 날짜
            <input
              type="date"
              required
              value={holidayFormState.holidayDate}
              onChange={(event) => {
                setHolidayFormState((previousState) => ({ ...previousState, holidayDate: event.target.value }))
              }}
            />
          </label>
          <label>
            이름
            <input required pattern={".*\\S.*"} value={holidayFormState.name}
              onChange={event => setHolidayFormState(previousState => ({ ...previousState, name: event.target.value }))} />
          </label>
          <label className="admin-editor-check">
            <input
              type="checkbox"
              checked={holidayFormState.isActualHoliday}
              onChange={(event) => {
                setHolidayFormState((previousState) => ({ ...previousState, isActualHoliday: event.target.checked }))
              }}
            />
            실제 공휴일
          </label>

          <div className="admin-actions">
            <button className="admin-primary" type="submit">{holidayFormState.selectedId == null ? "공휴일 등록" : "변경 사항 저장"}</button>
            <ActionButton label="입력 초기화" variant="secondary" onPress={onResetHolidayForm} />
          </div>
        </form>
    </AdminManagementWorkspace>
  )
}
