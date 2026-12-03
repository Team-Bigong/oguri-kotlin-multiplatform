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
  onResetDestinationForm: () => Promise<void>
  onLoadDestination: (destination: Destination) => Promise<void>
  onDeleteDestination: (destinationId: number) => Promise<void>
  onSubmitMember: () => void
  onDeleteMember: (memberId: string) => Promise<void>
  onSubmitHoliday: () => void
  onDeleteHoliday: (holidayId: number) => Promise<void>
  onSubmitCountry: () => void
  onDeleteCountry: (countryId: number) => Promise<void>
  onLoadCountry: (country: Country) => void
}

export const AdminDashboardView = ({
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
  return (
    <View style={styles.mainPanel}>
          {noticeMessage.length > 0 && <Text accessibilityLiveRegion="polite" style={styles.noticeText}>{noticeMessage}</Text>}
          {errorMessage.length > 0 && <Text accessibilityRole="alert" style={styles.errorText}>{errorMessage}</Text>}
          {isUploadingImages && (
            <View style={styles.uploadStatusCard}>
              <ActivityIndicator color="#2a6bd8" />
              <View style={styles.uploadStatusTextContainer}>
                <Text style={styles.uploadStatusTitle}>이미지를 올리는 중</Text>
                <Text style={styles.uploadStatusDescription}>
                  {currentUploadStage === "preparing" ? "이미지를 자르고 압축하고 있어요." : "Firebase에 이미지를 올리고 있어요."} 다른 항목은 계속 입력할 수 있어요.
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
                  totalCount={destinations.length}
                  selectedItem={destinations.find(item => item.id === destinationFormState.selectedId)}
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
                  totalCount={members.length}
                  selectedItem={members.find(item => item.id === memberFormState.selectedId)}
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
                  totalCount={publicHolidays.length}
                  selectedItem={publicHolidays.find(item => item.id === holidayFormState.selectedId)}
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
                  totalCount={countries.length}
                  selectedItem={countries.find(item => item.id === countryFormState.selectedId)}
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
