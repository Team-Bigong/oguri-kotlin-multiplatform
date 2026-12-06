import React, { useCallback, useEffect, useMemo, useRef, useState } from "react"
import { adminErrorText } from "../../../lib/apiClient"
import { cropAndCompressImage, DESTINATION_IMAGE_SPEC, DESTINATION_PREVIEW_SPEC, EXPERIENCE_THUMBNAIL_SPEC } from "../../../lib/imageProcessing"
import { deleteImageFromFirebaseStorageByUrl, uploadDestinationImagePair, uploadImageToFirebaseStorage } from "../../../lib/firebase"
import {
  CropDragState,
  CropSessionState,
  CropTargetType,
  DestinationFormState,
  UploadStage
} from "../types/adminLocalTypes"
import {
  CROP_MINIMUM_SIZE_PX,
  EXPERIENCE_IMAGE_ASPECT_RATIO,
  PLACE_IMAGE_PRIMARY_ASPECT_RATIO,
  PLACE_IMAGE_SECONDARY_ASPECT_RATIO,
  clampGuideRectWithinCropArea,
  createCropQueueItems,
  createGuideRect,
  createInitialCropArea,
  parseExperienceSequenceNumberFromThumbnailUrl,
  validateStoragePathSegment
} from "../utils/adminHelpers"

type UseDestinationImageCropParams = {
  destinationFormState: DestinationFormState
  setDestinationFormState: React.Dispatch<React.SetStateAction<DestinationFormState>>
  windowWidth: number
  windowHeight: number
  setErrorMessage: React.Dispatch<React.SetStateAction<string>>
  setNoticeMessage: React.Dispatch<React.SetStateAction<string>>
}

type UseDestinationImageCropResult = {
  activeUploadTaskCount: number
  currentUploadStage: UploadStage | null
  uploadingDestinationImageCount: number
  uploadingExperienceIndexes: number[]
  cropSessionState: CropSessionState | null
  cropSessionItem: CropSessionState["queueItems"][number] | null
  cropImageRenderMetrics: {
    displayScale: number
    displayWidth: number
    displayHeight: number
  } | null
  primaryGuideRectInCropArea: {
    x: number
    y: number
    width: number
    height: number
  } | null
  secondaryGuideRectInCropArea: {
    x: number
    y: number
    width: number
    height: number
  } | null
  openCropSession: (
    targetType: CropTargetType,
    files: File[],
    options: {
      applyMode: "append" | "replace"
      destinationImageIndex: number | null
      experienceIndex: number | null
    }
  ) => Promise<void>
  beginMoveCropArea: (event: React.MouseEvent<HTMLDivElement>) => void
  beginResizeCropArea: (event: React.MouseEvent<HTMLDivElement>) => void
  resetCurrentCropArea: () => void
  closeCurrentCropSession: () => void
  applyCurrentCrop: () => Promise<void>
}

export const useDestinationImageCrop = ({
  destinationFormState,
  setDestinationFormState,
  windowWidth,
  windowHeight,
  setErrorMessage,
  setNoticeMessage
}: UseDestinationImageCropParams): UseDestinationImageCropResult => {
  const [activeUploadTaskCount, setActiveUploadTaskCount] = useState<number>(0)
  const [currentUploadStage, setCurrentUploadStage] = useState<UploadStage | null>(null)
  const [uploadingDestinationImageCount, setUploadingDestinationImageCount] = useState<number>(0)
  const [uploadingExperienceIndexes, setUploadingExperienceIndexes] = useState<number[]>([])
  const [cropSessionState, setCropSessionState] = useState<CropSessionState | null>(null)

  const cropSessionRef = useRef<CropSessionState | null>(null)
  const cropDragState = useRef<CropDragState>({
    mode: null,
    pointerStartX: 0,
    pointerStartY: 0,
    cropAreaAtStart: null
  })

  const cropSessionItem = cropSessionState == null ? null : cropSessionState.queueItems[cropSessionState.currentIndex]

  const cropImageRenderMetrics = useMemo(() => {
    if (cropSessionItem == null) {
      return null
    }
    const containerMaximumWidth = Math.min(Math.max(360, windowWidth * 0.72), 860)
    const containerMaximumHeight = Math.min(Math.max(260, windowHeight * 0.62), 560)
    const fitScale = Math.min(
      containerMaximumWidth / cropSessionItem.naturalWidth,
      containerMaximumHeight / cropSessionItem.naturalHeight
    )
    const displayScale = Number.isFinite(fitScale) && fitScale > 0 ? fitScale : 1
    return {
      displayScale,
      displayWidth: cropSessionItem.naturalWidth * displayScale,
      displayHeight: cropSessionItem.naturalHeight * displayScale
    }
  }, [cropSessionItem, windowHeight, windowWidth])

  const primaryGuideRectInCropArea = useMemo(() => {
    if (cropImageRenderMetrics == null || cropSessionState == null) {
      return null
    }
    const cropDisplayWidth = cropSessionState.cropArea.width * cropImageRenderMetrics.displayScale
    const cropDisplayHeight = cropSessionState.cropArea.height * cropImageRenderMetrics.displayScale
    const aspectRatio = cropSessionState.targetType === "experience"
      ? EXPERIENCE_IMAGE_ASPECT_RATIO
      : PLACE_IMAGE_PRIMARY_ASPECT_RATIO
    const guideRect = createGuideRect(
      cropDisplayWidth,
      cropDisplayHeight,
      aspectRatio
    )
    return clampGuideRectWithinCropArea(guideRect, cropDisplayWidth, cropDisplayHeight)
  }, [cropImageRenderMetrics, cropSessionState])

  const secondaryGuideRectInCropArea = useMemo(() => {
    if (cropImageRenderMetrics == null || cropSessionState?.targetType !== "destination") {
      return null
    }
    const cropDisplayWidth = cropSessionState.cropArea.width * cropImageRenderMetrics.displayScale
    const cropDisplayHeight = cropSessionState.cropArea.height * cropImageRenderMetrics.displayScale
    const guideRect = createGuideRect(
      cropDisplayWidth,
      cropDisplayHeight,
      PLACE_IMAGE_SECONDARY_ASPECT_RATIO
    )
    return clampGuideRectWithinCropArea(guideRect, cropDisplayWidth, cropDisplayHeight)
  }, [cropImageRenderMetrics, cropSessionState])

  useEffect(() => {
    cropSessionRef.current = cropSessionState
  }, [cropSessionState])

  useEffect(() => {
    return () => {
      const activeCropSession = cropSessionRef.current
      if (activeCropSession == null) {
        return
      }
      activeCropSession.queueItems.forEach((queueItem) => {
        URL.revokeObjectURL(queueItem.previewUrl)
      })
    }
  }, [])

  const closeCropSession = useCallback((session: CropSessionState | null): void => {
    if (session == null) {
      setCropSessionState(null)
      return
    }
    session.queueItems.forEach((queueItem) => {
      URL.revokeObjectURL(queueItem.previewUrl)
    })
    setCropSessionState(null)
    cropDragState.current = {
      mode: null,
      pointerStartX: 0,
      pointerStartY: 0,
      cropAreaAtStart: null
    }
  }, [])

  const closeCurrentCropSession = useCallback((): void => {
    closeCropSession(cropSessionState)
  }, [closeCropSession, cropSessionState])

  const beginUploadTask = useCallback((stage: UploadStage): void => {
    setCurrentUploadStage(stage)
    setActiveUploadTaskCount((previousCount) => previousCount + 1)
  }, [])

  const endUploadTask = useCallback((): void => {
    setActiveUploadTaskCount((previousCount) => Math.max(0, previousCount - 1))
    setCurrentUploadStage(null)
  }, [])

  const openCropSession = useCallback(async (
    targetType: CropTargetType,
    files: File[],
    options: {
      applyMode: "append" | "replace"
      destinationImageIndex: number | null
      experienceIndex: number | null
    }
  ): Promise<void> => {
    if (files.length === 0) {
      return
    }

    setErrorMessage("")
    setNoticeMessage("")

    try {
      const queueItems = await createCropQueueItems(files)
      const currentQueueItem = queueItems[0]
      if (currentQueueItem == null) {
        return
      }
      setCropSessionState({
        targetType,
        applyMode: options.applyMode,
        queueItems,
        currentIndex: 0,
        destinationImageIndex: options.destinationImageIndex,
        experienceIndex: options.experienceIndex,
        cropArea: createInitialCropArea(currentQueueItem),
        isProcessing: false
      })
    } catch (error) {
      setErrorMessage(adminErrorText(error, "이미지를 열지 못했어요. 파일을 다시 선택해 주세요."))
    }
  }, [setErrorMessage, setNoticeMessage])

  const uploadCroppedDestinationImage = useCallback(async (
    original: Blob,
    preview: Blob,
    replaceIndex: number | null
  ): Promise<void> => {
    const country = validateStoragePathSegment(destinationFormState.storageCountrySlug, "사진 저장 경로 (국가)")
    const city = validateStoragePathSegment(destinationFormState.storageCitySlug, "사진 저장 경로 (도시)")
    const directory = `places/${country}/${city}/photos/${crypto.randomUUID()}`
    const uploaded = await uploadDestinationImagePair(original, preview, directory)

    setDestinationFormState((previousState) => {
      const images = replaceIndex == null
        ? [...previousState.images, {
            ...uploaded,
            isThumbnail: !previousState.images.some((image) => image.isThumbnail),
            sortOrder: previousState.images.length + 1
          }]
        : previousState.images.map((image, index) => index === replaceIndex ? { ...image, ...uploaded } : image)
      return {
        ...previousState,
        images,
        newlyUploadedImageUrls: [...previousState.newlyUploadedImageUrls, uploaded.imageUrl, uploaded.previewUrl]
      }
    })
  }, [destinationFormState.storageCitySlug, destinationFormState.storageCountrySlug, setDestinationFormState])

  const uploadCroppedExperienceThumbnail = useCallback(async (
    experienceIndex: number,
    binary: Blob
  ): Promise<void> => {
    const countryPathSegment = validateStoragePathSegment(destinationFormState.storageCountrySlug, "사진 저장 경로 (국가)")
    const cityPathSegment = validateStoragePathSegment(destinationFormState.storageCitySlug, "사진 저장 경로 (도시)")

    const currentMaximumExperienceSequenceNumber = destinationFormState.experiences.reduce(
      (maximumSequenceNumber, experience) => {
        const parsedSequenceNumber = parseExperienceSequenceNumberFromThumbnailUrl(experience.thumbnailUrl)
        return parsedSequenceNumber == null
          ? maximumSequenceNumber
          : Math.max(maximumSequenceNumber, parsedSequenceNumber)
      },
      0
    )

    const currentThumbnailUrl = destinationFormState.experiences[experienceIndex]?.thumbnailUrl ?? ""
    const experienceSequenceNumber = currentMaximumExperienceSequenceNumber + 1
    const objectPath = `places/${countryPathSegment}/${cityPathSegment}/experiences/${experienceSequenceNumber}.jpg`
    const uploadedThumbnailUrl = await uploadImageToFirebaseStorage(binary, objectPath)

    if (currentThumbnailUrl.length > 0 && destinationFormState.newlyUploadedExperienceThumbnailUrls.includes(currentThumbnailUrl)) {
      await deleteImageFromFirebaseStorageByUrl(currentThumbnailUrl)
    }

    setDestinationFormState((previousState) => {
      const nextExperienceItems = previousState.experiences.map((experience, targetIndex) => {
        if (targetIndex !== experienceIndex) {
          return experience
        }
        return {
          ...experience,
          thumbnailUrl: uploadedThumbnailUrl
        }
      })

      return {
        ...previousState,
        experiences: nextExperienceItems,
        newlyUploadedExperienceThumbnailUrls: [
          ...previousState.newlyUploadedExperienceThumbnailUrls.filter((thumbnailUrl) => thumbnailUrl !== currentThumbnailUrl),
          uploadedThumbnailUrl
        ]
      }
    })
  }, [destinationFormState.experiences, destinationFormState.newlyUploadedExperienceThumbnailUrls, destinationFormState.storageCitySlug, destinationFormState.storageCountrySlug, setDestinationFormState])

  const applyCurrentCrop = useCallback(async (): Promise<void> => {
    if (cropSessionState == null || cropSessionItem == null) {
      return
    }
    if (cropSessionState.isProcessing) {
      return
    }

    setCropSessionState((previousSession) => previousSession == null ? null : { ...previousSession, isProcessing: true })
    beginUploadTask("preparing")

    try {
      const crop = {
        sourceX: cropSessionState.cropArea.x,
        sourceY: cropSessionState.cropArea.y,
        sourceWidth: cropSessionState.cropArea.width,
        sourceHeight: cropSessionState.cropArea.height
      }

      if (cropSessionState.targetType === "destination") {
        const replaceIndex = cropSessionState.destinationImageIndex
        if (cropSessionState.applyMode === "replace" && replaceIndex == null) {
          throw new Error("편집할 장소 사진을 찾지 못했어요. 사진을 다시 선택해 주세요.")
        }
        const original = await cropAndCompressImage(cropSessionItem.file, DESTINATION_IMAGE_SPEC, crop)
        const preview = await cropAndCompressImage(cropSessionItem.file, DESTINATION_PREVIEW_SPEC, crop)
        setCurrentUploadStage("uploading")
        setUploadingDestinationImageCount((previousCount) => previousCount + 1)
        await uploadCroppedDestinationImage(original, preview, replaceIndex)
        setUploadingDestinationImageCount((previousCount) => Math.max(0, previousCount - 1))
      } else {
        const croppedBinary = await cropAndCompressImage(cropSessionItem.file, EXPERIENCE_THUMBNAIL_SPEC, crop)
        setCurrentUploadStage("uploading")
        const experienceIndex = cropSessionState.experienceIndex
        if (experienceIndex == null) {
          throw new Error("썸네일을 올릴 체험을 찾지 못했어요. 체험 목록을 확인해 주세요.")
        }
        setUploadingExperienceIndexes((previousIndexes) => {
          if (previousIndexes.includes(experienceIndex)) {
            return previousIndexes
          }
          return [...previousIndexes, experienceIndex]
        })
        await uploadCroppedExperienceThumbnail(experienceIndex, croppedBinary)
        setUploadingExperienceIndexes((previousIndexes) => previousIndexes.filter((index) => index !== experienceIndex))
      }

      const hasNextImage = cropSessionState.currentIndex < cropSessionState.queueItems.length - 1
      if (hasNextImage) {
        setCropSessionState((previousSession) => {
          if (previousSession == null) {
            return null
          }
          const nextIndex = previousSession.currentIndex + 1
          const nextQueueItem = previousSession.queueItems[nextIndex]
          if (nextQueueItem == null) {
            return null
          }
          return {
            ...previousSession,
            currentIndex: nextIndex,
            cropArea: createInitialCropArea(nextQueueItem),
            isProcessing: false
          }
        })
      } else {
        closeCropSession(cropSessionState)
        if (cropSessionState.targetType === "destination") {
          setNoticeMessage("장소 사진을 올렸어요.")
        } else {
          setNoticeMessage("체험 썸네일을 올렸어요.")
        }
      }
    } catch (error) {
      setErrorMessage(adminErrorText(error, "이미지를 올리지 못했어요. 다시 시도해 주세요."))
      setCropSessionState((previousSession) => previousSession == null ? null : { ...previousSession, isProcessing: false })
    } finally {
      endUploadTask()
    }
  }, [beginUploadTask, closeCropSession, cropSessionItem, cropSessionState, endUploadTask, setErrorMessage, setNoticeMessage, uploadCroppedDestinationImage, uploadCroppedExperienceThumbnail])

  const beginMoveCropArea = useCallback((event: React.MouseEvent<HTMLDivElement>): void => {
    if (cropSessionState == null) {
      return
    }
    event.preventDefault()
    cropDragState.current = {
      mode: "move",
      pointerStartX: event.clientX,
      pointerStartY: event.clientY,
      cropAreaAtStart: cropSessionState.cropArea
    }
  }, [cropSessionState])

  const beginResizeCropArea = useCallback((event: React.MouseEvent<HTMLDivElement>): void => {
    if (cropSessionState == null) {
      return
    }
    event.preventDefault()
    event.stopPropagation()
    cropDragState.current = {
      mode: "resize",
      pointerStartX: event.clientX,
      pointerStartY: event.clientY,
      cropAreaAtStart: cropSessionState.cropArea
    }
  }, [cropSessionState])

  const moveCropAreaByPointerPosition = useCallback((pointerX: number, pointerY: number): void => {
    if (cropSessionState == null || cropSessionItem == null || cropImageRenderMetrics == null) {
      return
    }
    const dragMode = cropDragState.current.mode
    const cropAreaAtStart = cropDragState.current.cropAreaAtStart
    if (dragMode == null || cropAreaAtStart == null) {
      return
    }

    const deltaX = (pointerX - cropDragState.current.pointerStartX) / cropImageRenderMetrics.displayScale
    const deltaY = (pointerY - cropDragState.current.pointerStartY) / cropImageRenderMetrics.displayScale

    setCropSessionState((previousSession) => {
      if (previousSession == null) {
        return null
      }

      if (dragMode === "move") {
        const clampedX = Math.max(0, Math.min(cropSessionItem.naturalWidth - cropAreaAtStart.width, cropAreaAtStart.x + deltaX))
        const clampedY = Math.max(0, Math.min(cropSessionItem.naturalHeight - cropAreaAtStart.height, cropAreaAtStart.y + deltaY))
        return {
          ...previousSession,
          cropArea: {
            ...previousSession.cropArea,
            x: clampedX,
            y: clampedY
          }
        }
      }

      const minimumCropWidth = Math.min(CROP_MINIMUM_SIZE_PX, cropSessionItem.naturalWidth)
      const minimumCropHeight = Math.min(CROP_MINIMUM_SIZE_PX, cropSessionItem.naturalHeight)
      const maximumCropWidth = cropSessionItem.naturalWidth - cropAreaAtStart.x
      const maximumCropHeight = cropSessionItem.naturalHeight - cropAreaAtStart.y
      const nextWidth = Math.max(minimumCropWidth, Math.min(maximumCropWidth, cropAreaAtStart.width + deltaX))
      const nextHeight = Math.max(minimumCropHeight, Math.min(maximumCropHeight, cropAreaAtStart.height + deltaY))

      return {
        ...previousSession,
        cropArea: {
          ...previousSession.cropArea,
          width: nextWidth,
          height: nextHeight
        }
      }
    })
  }, [cropImageRenderMetrics, cropSessionItem, cropSessionState])

  const endCropAreaPointer = useCallback((): void => {
    cropDragState.current = {
      mode: null,
      pointerStartX: 0,
      pointerStartY: 0,
      cropAreaAtStart: null
    }
  }, [])

  useEffect(() => {
    const handleWindowMouseMove = (event: MouseEvent): void => {
      if (cropDragState.current.mode == null) {
        return
      }
      moveCropAreaByPointerPosition(event.clientX, event.clientY)
    }

    const handleWindowMouseUp = (): void => {
      if (cropDragState.current.mode == null) {
        return
      }
      endCropAreaPointer()
    }

    window.addEventListener("mousemove", handleWindowMouseMove)
    window.addEventListener("mouseup", handleWindowMouseUp)
    return () => {
      window.removeEventListener("mousemove", handleWindowMouseMove)
      window.removeEventListener("mouseup", handleWindowMouseUp)
    }
  }, [endCropAreaPointer, moveCropAreaByPointerPosition])

  const resetCurrentCropArea = useCallback((): void => {
    setCropSessionState((previousSession) => {
      if (previousSession == null) {
        return null
      }
      const currentQueueItem = previousSession.queueItems[previousSession.currentIndex]
      if (currentQueueItem == null) {
        return previousSession
      }
      return {
        ...previousSession,
        cropArea: createInitialCropArea(currentQueueItem)
      }
    })
  }, [])

  return {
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
  }
}
