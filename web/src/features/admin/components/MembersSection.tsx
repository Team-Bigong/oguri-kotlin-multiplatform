import React from "react"
import { View } from "react-native"
import { Member } from "../../../types/admin"
import { styles } from "../styles/adminStyles"
import { MemberFormState } from "../types/adminLocalTypes"
import { AdminManagementWorkspace } from "./AdminManagementWorkspace"
import { ActionButton } from "./ActionButton"
import { LabelInput } from "./LabelInput"

type MembersSectionProps = {
  totalCount: number
  selectedItem?: Member
  memberFormState: MemberFormState
  setMemberFormState: React.Dispatch<React.SetStateAction<MemberFormState>>
  filteredMembers: Member[]
  memberListSearchKeyword: string
  setMemberListSearchKeyword: (value: string) => void
  onSubmitMember: () => void
  onDeleteMember: (memberId: string) => void
  onResetMemberForm: () => void
}

export const MembersSection = ({
  totalCount,
  selectedItem,
  memberFormState,
  setMemberFormState,
  filteredMembers,
  memberListSearchKeyword,
  setMemberListSearchKeyword,
  onSubmitMember,
  onDeleteMember,
  onResetMemberForm
}: MembersSectionProps): React.JSX.Element => {
  return (
    <AdminManagementWorkspace entity="사용자" searchLabel="ID나 닉네임으로 검색" search={memberListSearchKeyword}
      onSearch={setMemberListSearchKeyword} items={filteredMembers} totalCount={totalCount}
      selectedItem={selectedItem} onReset={onResetMemberForm} onDelete={onDeleteMember}
        title={member => member.nickname || member.id}
        detail={member => `${member.nickname ? member.id + " · " : ""}남은 연차 ${member.remainingDayOff}일`}
        onSelect={member => setMemberFormState({
          selectedId: member.id,
          id: member.id,
          nickname: member.nickname ?? "",
          preferredDayOff: String(member.preferredDayOff),
          remainingDayOff: String(member.remainingDayOff),
          onboardingCompleted: member.onboardingCompleted,
        })}>
        <View style={styles.editorFields}>
          {memberFormState.selectedId == null && (
            <LabelInput
              label="사용자 ID"
              value={memberFormState.id}
              onChangeText={(value) => setMemberFormState((previousState) => ({ ...previousState, id: value }))}
            />
          )}
          <LabelInput
            label="닉네임"
            value={memberFormState.nickname}
            onChangeText={(value) => setMemberFormState((previousState) => ({ ...previousState, nickname: value }))}
          />

          <div className="admin-field-grid">
            <LabelInput
              label="선호하는 연차 일수"
              keyboardType="numeric"
              value={memberFormState.preferredDayOff}
              onChangeText={(value) => setMemberFormState((previousState) => ({ ...previousState, preferredDayOff: value }))}
            />
            <LabelInput
              label="남은 연차"
              keyboardType="numeric"
              value={memberFormState.remainingDayOff}
              onChangeText={(value) => setMemberFormState((previousState) => ({ ...previousState, remainingDayOff: value }))}
            />
          </div>

          <label className="admin-editor-check">
            <input
              type="checkbox"
              checked={memberFormState.onboardingCompleted}
              onChange={(event) => {
                setMemberFormState((previousState) => ({ ...previousState, onboardingCompleted: event.target.checked }))
              }}
            />
            온보딩 완료
          </label>

          <View style={styles.rowButtonContainer}>
            <ActionButton label={memberFormState.selectedId == null ? "사용자 등록" : "변경 사항 저장"} onPress={onSubmitMember} />
            <ActionButton label="입력 초기화" variant="secondary" onPress={onResetMemberForm} />
          </View>
        </View>
    </AdminManagementWorkspace>
  )
}
