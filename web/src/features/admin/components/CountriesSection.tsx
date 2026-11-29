import React from "react"
import { Text, View } from "react-native"
import { Country } from "../../../types/admin"
import { styles } from "../styles/adminStyles"
import { CountryFormState } from "../types/adminLocalTypes"
import { AdminManagementWorkspace } from "./AdminManagementWorkspace"
import { ActionButton } from "./ActionButton"
import { LabelInput } from "./LabelInput"

type CountriesSectionProps = {
  totalCount: number
  selectedItem?: Country
  countryFormState: CountryFormState
  setCountryFormState: React.Dispatch<React.SetStateAction<CountryFormState>>
  filteredCountries: Country[]
  countryListSearchKeyword: string
  setCountryListSearchKeyword: React.Dispatch<React.SetStateAction<string>>
  onSubmitCountry: () => void
  onResetCountryForm: () => void
  onLoadCountry: (country: Country) => void
  onDeleteCountry: (countryId: number) => void
}

export const CountriesSection = ({
  totalCount,
  selectedItem,
  countryFormState,
  setCountryFormState,
  filteredCountries,
  countryListSearchKeyword,
  setCountryListSearchKeyword,
  onSubmitCountry,
  onResetCountryForm,
  onLoadCountry,
  onDeleteCountry
}: CountriesSectionProps): React.JSX.Element => {
  return (
    <AdminManagementWorkspace entity="국가" searchLabel="국가명·통화 코드 검색" search={countryListSearchKeyword}
      onSearch={setCountryListSearchKeyword} items={filteredCountries} totalCount={totalCount}
      selectedItem={selectedItem} onReset={onResetCountryForm} onDelete={onDeleteCountry}
        title={country => country.name}
        detail={country => [country.currencyCode, country.bigMacIndex != null && `빅맥지수 ${country.bigMacIndex}`].filter(Boolean).join(" · ")}
        onSelect={onLoadCountry}>
        <View style={styles.editorFields}>
          <Text style={styles.helperText}>빅맥지수는 국가 기준으로 관리되며 장소 상세의 상대 물가 계산에 사용됩니다.</Text>
          <LabelInput
            label="국가명"
            value={countryFormState.name}
            onChangeText={(value) => setCountryFormState((previousState) => ({ ...previousState, name: value }))}
          />
          <LabelInput
            label="통화 코드 (예: USD)"
            value={countryFormState.currencyCode}
            onChangeText={(value) => setCountryFormState((previousState) => ({ ...previousState, currencyCode: value.toUpperCase() }))}
          />
          <LabelInput
            label="빅맥지수"
            value={countryFormState.bigMacIndex}
            keyboardType="numeric"
            onChangeText={(value) => setCountryFormState((previousState) => ({ ...previousState, bigMacIndex: value }))}
          />

          <View style={styles.rowButtonContainer}>
            <ActionButton label={countryFormState.selectedId == null ? "나라 생성" : "나라 수정"} onPress={onSubmitCountry} />
            <ActionButton label="폼 초기화" variant="secondary" onPress={onResetCountryForm} />
          </View>
        </View>
    </AdminManagementWorkspace>
  )
}
