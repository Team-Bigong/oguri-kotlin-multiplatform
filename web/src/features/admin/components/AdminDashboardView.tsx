import React from "react"
import { ActivityIndicator, Text, View } from "react-native"
import { Country, Destination, Member, PublicHoliday } from "../../../types/admin"
import { CountriesSection } from "./CountriesSection"
import { DestinationsSection } from "./DestinationsSection"
import { HolidaysSection } from "./HolidaysSection"
import { MembersSection } from "./MembersSection"
import { styles } from "../styles/adminStyles"
import {
  AdminTab,
  DestinationFormState,
  HolidayFormState,
  MemberFormState,
  CountryFormState,
  StorageCountryOption,
  UploadStage
} from "../types/adminLocalTypes"
import { createInitialCountryFormState, createInitialHolidayFormState, createInitialMemberFormState, parseFlightTimeMinutes } from "../utils/adminHelpers"

type AdminDashboardViewProps = {
  isWideDesktopLayout: boolean
  activeTab: AdminTab
  loading: boolean
  noticeMessage: string
  errorMessage: string
  isUploadingImages: boolean
  currentUploadStage: UploadStage | null
  countries: Country[]
  destinations: Destination[]
  members: Member[]
  publicHolidays: PublicHoliday[]
  storageCountryOptions: StorageCountryOption[]
  selectedStorageCountryOption: StorageCountryOption | undefined
  destinationFormState: DestinationFormState
  setDestinationFormState: React.Dispatch<React.SetStateAction<DestinationFormState>>
  uploadingDestinationImageCount: number
  uploadingExperienceIndexes: number[]
  memberFormState: MemberFormState
  setMemberFormState: React.Dispatch<React.SetStateAction<MemberFormState>>
  holidayFormState: HolidayFormState
  setHolidayFormState: React.Dispatch<React.SetStateAction<HolidayFormState>>
  destinationListSearchKeyword: string
  setDestinationListSearchKeyword: React.Dispatch<React.SetStateAction<string>>
  filteredDestinations: Destination[]
  memberListSearchKeyword: string
  setMemberListSearchKeyword: React.Dispatch<React.SetStateAction<string>>
  filteredMembers: Member[]
  holidayListSearchKeyword: string
  setHolidayListSearchKeyword: React.Dispatch<React.SetStateAction<string>>
  filteredPublicHolidays: PublicHoliday[]
  countryFormState: CountryFormState
  setCountryFormState: React.Dispatch<React.SetStateAction<CountryFormState>>
  countryListSearchKeyword: string
  setCountryListSearchKeyword: React.Dispatch<React.SetStateAction<string>>
  filteredCountries: Country[]
  handleImageFileSelection: (event: React.ChangeEvent<HTMLInputElement>) => void
  handleRemoveDestinationImage: (destinationImageIndex: number) => void
  addExperienceItem: () => void
  moveExperienceItem: (experienceIndex: number, direction: "up" | "down") => void
  removeExperienceItem: (experienceIndex: number) => void
  handleExperienceThumbnailFileSelection: (
    experienceIndex: number,
    event: React.ChangeEvent<HTMLInputElement>
  ) => void
  onSubmitDestination: () => void
  onResetDestinationForm: () => void
  onLoadDestination: (destination: Destination) => void
  onDeleteDestination: (destinationId: number) => void
  onSubmitMember: () => void
  onDeleteMember: (memberId: string) => void
  onSubmitHoliday: () => void
  onDeleteHoliday: (holidayId: number) => void
  onSubmitCountry: () => void
  onDeleteCountry: (countryId: number) => void
  onLoadCountry: (country: Country) => void
}

export const AdminDashboardView = ({
  isWideDesktopLayout,
  activeTab,
  loading,
  noticeMessage,
  errorMessage,
  isUploadingImages,
  currentUploadStage,
  countries,
  destinations,
  members,
  publicHolidays,
  storageCountryOptions,
  selectedStorageCountryOption,
  destinationFormState,
  setDestinationFormState,
  uploadingDestinationImageCount,
  uploadingExperienceIndexes,
  memberFormState,
  setMemberFormState,
  holidayFormState,
  setHolidayFormState,
  destinationListSearchKeyword,
  setDestinationListSearchKeyword,
  filteredDestinations,
  memberListSearchKeyword,
  setMemberListSearchKeyword,
  filteredMembers,
  holidayListSearchKeyword,
  setHolidayListSearchKeyword,
  filteredPublicHolidays,
  countryFormState,
  setCountryFormState,
  countryListSearchKeyword,
  setCountryListSearchKeyword,
  filteredCountries,
  handleImageFileSelection,
  handleRemoveDestinationImage,
  addExperienceItem,
  moveExperienceItem,
  removeExperienceItem,
  handleExperienceThumbnailFileSelection,
  onSubmitDestination,
  onResetDestinationForm,
  onLoadDestination,
  onDeleteDestination,
  onSubmitMember,
  onDeleteMember,
  onSubmitHoliday,
  onDeleteHoliday,
  onSubmitCountry,
  onDeleteCountry,
  onLoadCountry
}: AdminDashboardViewProps): React.JSX.Element => {
  const counts = {
    destinations: destinations.length, members: members.length, countries: countries.length, holidays: publicHolidays.length
  }
  return (
    <View style={styles.mainPanel}>
          {!loading && !errorMessage && <p className="admin-small" role="status">전체 {counts[activeTab].toLocaleString("ko-KR")}건</p>}
          {noticeMessage.length > 0 && <Text style={styles.noticeText}>{noticeMessage}</Text>}
          {errorMessage.length > 0 && <Text style={styles.errorText}>{errorMessage}</Text>}
          {isUploadingImages && (
            <View style={styles.uploadStatusCard}>
              <ActivityIndicator color="#2a6bd8" />
              <View style={styles.uploadStatusTextContainer}>
                <Text style={styles.uploadStatusTitle}>이미지 업로드 진행 중</Text>
                <Text style={styles.uploadStatusDescription}>
                  {currentUploadStage === "preparing" ? "크롭/압축 처리 중" : "Firebase 업로드 중"} · 다른 입력 작업은 계속 가능합니다.
                </Text>
              </View>
            </View>
          )}

          {loading ? (
            <View style={styles.loadingContainer} accessibilityRole="progressbar" accessibilityLabel="불러오는 중">
              <ActivityIndicator color="#2a6bd8" />
            </View>
          ) : (
            <View style={styles.contentInnerContainer}>
              {activeTab === "destinations" && (
                <DestinationsSection
                  isWideDesktopLayout={isWideDesktopLayout}
                  countries={countries}
                  storageCountryOptions={storageCountryOptions}
                  selectedStorageCountryOption={selectedStorageCountryOption}
                  destinationFormState={destinationFormState}
                  setDestinationFormState={setDestinationFormState}
                  parseFlightTimeMinutes={parseFlightTimeMinutes}
                  handleImageFileSelection={handleImageFileSelection}
                  uploadingDestinationImageCount={uploadingDestinationImageCount}
                  handleRemoveDestinationImage={handleRemoveDestinationImage}
                  addExperienceItem={addExperienceItem}
                  moveExperienceItem={moveExperienceItem}
                  removeExperienceItem={removeExperienceItem}
                  handleExperienceThumbnailFileSelection={handleExperienceThumbnailFileSelection}
                  uploadingExperienceIndexes={uploadingExperienceIndexes}
                  onSubmitDestination={onSubmitDestination}
                  onResetDestinationForm={onResetDestinationForm}
                  destinationListSearchKeyword={destinationListSearchKeyword}
                  setDestinationListSearchKeyword={setDestinationListSearchKeyword}
                  filteredDestinations={filteredDestinations}
                  onLoadDestination={onLoadDestination}
                  onDeleteDestination={onDeleteDestination}
                />
              )}

              {activeTab === "members" && (
                <MembersSection
                  isWideDesktopLayout={isWideDesktopLayout}
                  memberFormState={memberFormState}
                  setMemberFormState={setMemberFormState}
                  filteredMembers={filteredMembers}
                  memberListSearchKeyword={memberListSearchKeyword}
                  setMemberListSearchKeyword={setMemberListSearchKeyword}
                  onSubmitMember={onSubmitMember}
                  onDeleteMember={onDeleteMember}
                  onResetMemberForm={() => setMemberFormState(createInitialMemberFormState())}
                />
              )}

              {activeTab === "holidays" && (
                <HolidaysSection
                  isWideDesktopLayout={isWideDesktopLayout}
                  holidayFormState={holidayFormState}
                  setHolidayFormState={setHolidayFormState}
                  filteredPublicHolidays={filteredPublicHolidays}
                  holidayListSearchKeyword={holidayListSearchKeyword}
                  setHolidayListSearchKeyword={setHolidayListSearchKeyword}
                  onSubmitHoliday={onSubmitHoliday}
                  onDeleteHoliday={onDeleteHoliday}
                  onResetHolidayForm={() => setHolidayFormState(createInitialHolidayFormState())}
                />
              )}

              {activeTab === "countries" && (
                <CountriesSection
                  isWideDesktopLayout={isWideDesktopLayout}
                  countryFormState={countryFormState}
                  setCountryFormState={setCountryFormState}
                  filteredCountries={filteredCountries}
                  countryListSearchKeyword={countryListSearchKeyword}
                  setCountryListSearchKeyword={setCountryListSearchKeyword}
                  onSubmitCountry={onSubmitCountry}
                  onDeleteCountry={onDeleteCountry}
                  onLoadCountry={onLoadCountry}
                  onResetCountryForm={() => setCountryFormState(createInitialCountryFormState())}
                />
              )}
            </View>
          )}
    </View>
  )
}
