import React from "react"
import { useWindowDimensions } from "react-native"
import { AdminCropModal } from "./components/AdminCropModal"
import { AdminDashboardView } from "./components/AdminDashboardView"
import { AdminLoginView } from "./components/AdminLoginView"
import { useAdminDataManagement } from "./hooks/useAdminDataManagement"
import { useDestinationImageFormActions } from "./hooks/useDestinationImageFormActions"
import { useDestinationImageCrop } from "./hooks/useDestinationImageCrop"
import { AdminShell } from "./AdminShell"
import { AnalyticsPage } from "./analytics/AnalyticsPage"
import { dateBefore } from "./analytics/analyticsModel"
import { adminPath, interceptAdminLink, managePage, useAdminRoute } from "./adminRoute"
import type { AdminTab } from "./types/adminLocalTypes"

export const AdminApp = (): React.JSX.Element => {
  const { width: windowWidth, height: windowHeight } = useWindowDimensions()
  const route = useAdminRoute()
  const managementTab = managePage(route.page) ? route.page as AdminTab : null
  const [analyticsRefresh, setAnalyticsRefresh] = React.useState(0)

  const {
    isAuthenticated,
    loginUsername,
    loginPassword,
    rememberMe,
    sessionLoading,
    loginLoading,
    logoutLoading,
    logoutError,
    loading,
    noticeMessage,
    errorMessage,
    countries,
    destinations,
    members,
    publicHolidays,
    destinationListSearchKeyword,
    memberListSearchKeyword,
    holidayListSearchKeyword,
    countryListSearchKeyword,
    destinationFormState,
    memberFormState,
    holidayFormState,
    countryFormState,
    storageCountryOptions,
    selectedStorageCountryOption,
    filteredDestinations,
    filteredMembers,
    filteredPublicHolidays,
    filteredCountries,
    setLoginUsername,
    setLoginPassword,
    setRememberMe,
    setDestinationListSearchKeyword,
    setMemberListSearchKeyword,
    setHolidayListSearchKeyword,
    setCountryListSearchKeyword,
    setDestinationFormState,
    setMemberFormState,
    setHolidayFormState,
    setCountryFormState,
    setNoticeMessage,
    setErrorMessage,
    loadAll,
    submitAdminLogin,
    submitAdminLogout,
    submitDestination,
    deleteDestination,
    submitMember,
    deleteMember,
    submitHoliday,
    deleteHoliday,
    submitCountry,
    deleteCountry,
    resetDestinationFormWithCleanup,
    loadDestinationToForm,
    loadCountryToForm
  } = useAdminDataManagement(managementTab)

  React.useEffect(() => {
    if (!isAuthenticated) return
    let lastDay = dateBefore(0)
    const refreshOnNewDay = () => {
      if (document.visibilityState !== "visible") return
      const today = dateBefore(0)
      if (today === lastDay) return
      lastDay = today
      setAnalyticsRefresh(value => value + 1)
    }
    window.addEventListener("focus", refreshOnNewDay)
    window.addEventListener("pageshow", refreshOnNewDay)
    document.addEventListener("visibilitychange", refreshOnNewDay)
    return () => {
      window.removeEventListener("focus", refreshOnNewDay)
      window.removeEventListener("pageshow", refreshOnNewDay)
      document.removeEventListener("visibilitychange", refreshOnNewDay)
    }
  }, [isAuthenticated])

  const {
    activeUploadTaskCount,
    currentUploadStage,
    uploadingDestinationImageCount,
    uploadingExperienceIndexes,
    cropSessionState,
    cropSessionItem,
    cropImageRenderMetrics,
    primaryGuideRectInCropArea,
    secondaryGuideRectInCropArea,
    openCropSession,
    beginMoveCropArea,
    beginResizeCropArea,
    resetCurrentCropArea,
    closeCurrentCropSession,
    applyCurrentCrop
  } = useDestinationImageCrop({
    destinationFormState,
    setDestinationFormState,
    windowWidth,
    windowHeight,
    setErrorMessage,
    setNoticeMessage
  })

  const {
    handleImageFileSelection,
    handleExperienceThumbnailFileSelection,
    handleRemoveDestinationImage,
    addExperienceItem,
    moveExperienceItem,
    removeExperienceItem
  } = useDestinationImageFormActions({
    destinationFormState,
    setDestinationFormState,
    setErrorMessage,
    openCropSession
  })

  const isUploadingImages = activeUploadTaskCount > 0

  if (!isAuthenticated) {
    return (
      <AdminLoginView
        loginUsername={loginUsername}
        loginPassword={loginPassword}
        rememberMe={rememberMe}
        sessionLoading={sessionLoading}
        loginLoading={loginLoading}
        errorMessage={errorMessage}
        onChangeUsername={setLoginUsername}
        onChangePassword={setLoginPassword}
        onChangeRememberMe={setRememberMe}
        onSubmit={() => {
          void submitAdminLogin()
        }}
      />
    )
  }

  return (
    <AdminShell page={route.page} href={route.href} logoutLoading={logoutLoading} logoutError={logoutError}
      onLogout={() => { void submitAdminLogout() }}
      onRefresh={() => managementTab ? void loadAll() : setAnalyticsRefresh(value => value + 1)}>
      {managementTab ? <div className="admin-manage">
      {managementTab === "members" && <a href={route.href(adminPath("users"))} onClick={interceptAdminLink}>사용자 분석</a>}
      <AdminDashboardView
        activeTab={managementTab}
        loading={loading}
        noticeMessage={noticeMessage}
        errorMessage={errorMessage}
        isUploadingImages={isUploadingImages}
        currentUploadStage={currentUploadStage}
        countries={countries}
        destinations={destinations}
        members={members}
        publicHolidays={publicHolidays}
        storageCountryOptions={storageCountryOptions}
        selectedStorageCountryOption={selectedStorageCountryOption}
        destinationFormState={destinationFormState}
        setDestinationFormState={setDestinationFormState}
        uploadingDestinationImageCount={uploadingDestinationImageCount}
        uploadingExperienceIndexes={uploadingExperienceIndexes}
        memberFormState={memberFormState}
        setMemberFormState={setMemberFormState}
        holidayFormState={holidayFormState}
        setHolidayFormState={setHolidayFormState}
        destinationListSearchKeyword={destinationListSearchKeyword}
        setDestinationListSearchKeyword={setDestinationListSearchKeyword}
        filteredDestinations={filteredDestinations}
        memberListSearchKeyword={memberListSearchKeyword}
        setMemberListSearchKeyword={setMemberListSearchKeyword}
        filteredMembers={filteredMembers}
        holidayListSearchKeyword={holidayListSearchKeyword}
        setHolidayListSearchKeyword={setHolidayListSearchKeyword}
        filteredPublicHolidays={filteredPublicHolidays}
        countryFormState={countryFormState}
        setCountryFormState={setCountryFormState}
        countryListSearchKeyword={countryListSearchKeyword}
        setCountryListSearchKeyword={setCountryListSearchKeyword}
        filteredCountries={filteredCountries}
        handleImageFileSelection={handleImageFileSelection}
        handleRemoveDestinationImage={handleRemoveDestinationImage}
        addExperienceItem={addExperienceItem}
        moveExperienceItem={moveExperienceItem}
        removeExperienceItem={removeExperienceItem}
        handleExperienceThumbnailFileSelection={handleExperienceThumbnailFileSelection}
        onSubmitDestination={() => {
          void submitDestination()
        }}
        onResetDestinationForm={resetDestinationFormWithCleanup}
        onLoadDestination={loadDestinationToForm}
        onDeleteDestination={deleteDestination}
        onSubmitMember={() => {
          void submitMember()
        }}
        onDeleteMember={deleteMember}
        onSubmitHoliday={() => {
          void submitHoliday()
        }}
        onDeleteHoliday={deleteHoliday}
        onSubmitCountry={() => {
          void submitCountry()
        }}
        onDeleteCountry={deleteCountry}
        onLoadCountry={loadCountryToForm}
      />
      </div> : <AnalyticsPage page={route.page} href={route.href} query={route.query} reportId={route.reportId} refresh={analyticsRefresh} />}

      {cropSessionState != null && cropSessionItem != null && cropImageRenderMetrics != null && (
        <AdminCropModal
          cropSessionState={cropSessionState}
          cropSessionItem={cropSessionItem}
          cropImageRenderMetrics={cropImageRenderMetrics}
          primaryGuideRectInCropArea={primaryGuideRectInCropArea}
          secondaryGuideRectInCropArea={secondaryGuideRectInCropArea}
          onBeginMoveCropArea={beginMoveCropArea}
          onBeginResizeCropArea={beginResizeCropArea}
          onResetCropArea={resetCurrentCropArea}
          onClose={closeCurrentCropSession}
          onApply={() => {
            if (!cropSessionState.isProcessing) {
              void applyCurrentCrop()
            }
          }}
        />
      )}
    </AdminShell>
  )
}
