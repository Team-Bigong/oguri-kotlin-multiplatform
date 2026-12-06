import React, { useCallback } from "react"
import { deleteImageFromFirebaseStorageByUrl } from "../../../lib/firebase"
import { CropTargetType, DestinationFormState } from "../types/adminLocalTypes"

type UseDestinationImageFormActionsParams = {
  destinationFormState: DestinationFormState
  setDestinationFormState: React.Dispatch<React.SetStateAction<DestinationFormState>>
  setErrorMessage: React.Dispatch<React.SetStateAction<string>>
  openCropSession: (
    targetType: CropTargetType,
    files: File[],
    options: {
      applyMode: "append" | "replace"
      destinationImageIndex: number | null
      experienceIndex: number | null
    }
  ) => Promise<void>
}

type UseDestinationImageFormActionsResult = {
  handleImageFileSelection: (event: React.ChangeEvent<HTMLInputElement>) => void
  handleExperienceThumbnailFileSelection: (
    experienceIndex: number,
    event: React.ChangeEvent<HTMLInputElement>
  ) => void
  handleRemoveDestinationImage: (destinationImageIndex: number) => void
  addExperienceItem: () => void
  moveExperienceItem: (experienceIndex: number, direction: "up" | "down") => void
  removeExperienceItem: (experienceIndex: number) => void
}

export const useDestinationImageFormActions = ({
  destinationFormState,
  setDestinationFormState,
  setErrorMessage,
  openCropSession
}: UseDestinationImageFormActionsParams): UseDestinationImageFormActionsResult => {
  const handleImageFileSelection = useCallback((event: React.ChangeEvent<HTMLInputElement>) => {
    const fileList = event.target.files
    const selectedFiles = fileList == null ? [] : Array.from(fileList)
    event.target.value = ""
    if (selectedFiles.length === 0) {
      return
    }
    void openCropSession("destination", selectedFiles, {
      applyMode: "append",
      destinationImageIndex: null,
      experienceIndex: null
    })
  }, [openCropSession])

  const handleExperienceThumbnailFileSelection = useCallback((
    experienceIndex: number,
    event: React.ChangeEvent<HTMLInputElement>
  ): void => {
    const selectedFile = event.target.files?.[0]
    event.target.value = ""
    if (selectedFile == null) {
      return
    }
    void openCropSession("experience", [selectedFile], {
      applyMode: "replace",
      destinationImageIndex: null,
      experienceIndex
    })
  }, [openCropSession])

  const addExperienceItem = useCallback(() => {
    setDestinationFormState((previousState) => ({
      ...previousState,
      experiences: [
        ...previousState.experiences,
        {
          title: "",
          description: "",
          thumbnailUrl: "",
          link: "",
          sortOrder: previousState.experiences.length + 1
        }
      ]
    }))
  }, [setDestinationFormState])

  const moveExperienceItem = useCallback((experienceIndex: number, direction: "up" | "down") => {
    setDestinationFormState((previousState) => {
      const targetIndex = direction === "up" ? experienceIndex - 1 : experienceIndex + 1
      if (targetIndex < 0 || targetIndex >= previousState.experiences.length) {
        return previousState
      }

      const nextExperienceItems = [...previousState.experiences]
      const temporaryExperience = nextExperienceItems[experienceIndex]
      nextExperienceItems[experienceIndex] = nextExperienceItems[targetIndex]
      nextExperienceItems[targetIndex] = temporaryExperience

      return {
        ...previousState,
        experiences: nextExperienceItems.map((experience, sequence) => ({
          ...experience,
          sortOrder: sequence + 1
        }))
      }
    })
  }, [setDestinationFormState])

  const removeExperienceItem = useCallback((experienceIndex: number) => {
    void (async () => {
      const targetExperience = destinationFormState.experiences[experienceIndex]
      if (targetExperience == null) {
        return
      }

      const shouldDeleteImmediately = targetExperience.thumbnailUrl.length > 0 &&
        destinationFormState.newlyUploadedExperienceThumbnailUrls.includes(targetExperience.thumbnailUrl)
      if (shouldDeleteImmediately) {
        try {
          await deleteImageFromFirebaseStorageByUrl(targetExperience.thumbnailUrl)
        } catch (error) {
          setErrorMessage("체험 썸네일 삭제 중 오류가 발생했습니다. 다시 시도해주세요.")
          return
        }
      }

      setDestinationFormState((previousState) => ({
        ...previousState,
        experiences: previousState.experiences
          .filter((_, targetIndex) => targetIndex !== experienceIndex)
          .map((experience, sequence) => ({ ...experience, sortOrder: sequence + 1 })),
        newlyUploadedExperienceThumbnailUrls: previousState.newlyUploadedExperienceThumbnailUrls
          .filter((thumbnailUrl) => thumbnailUrl !== targetExperience.thumbnailUrl)
      }))
    })()
  }, [destinationFormState.experiences, destinationFormState.newlyUploadedExperienceThumbnailUrls, setDestinationFormState, setErrorMessage])

  const handleRemoveDestinationImage = useCallback((destinationImageIndex: number): void => {
    setDestinationFormState((previousState) => {
      const remainingImages = previousState.images.filter((_, index) => index !== destinationImageIndex)
      const hasRepresentative = remainingImages.some((image) => image.isThumbnail)
      return {
        ...previousState,
        images: remainingImages.map((image, index) => ({
          ...image,
          sortOrder: index + 1,
          isThumbnail: image.isThumbnail || (!hasRepresentative && index === 0)
        }))
      }
    })
  }, [setDestinationFormState])

  return {
    handleImageFileSelection,
    handleExperienceThumbnailFileSelection,
    handleRemoveDestinationImage,
    addExperienceItem,
    moveExperienceItem,
    removeExperienceItem
  }
}
