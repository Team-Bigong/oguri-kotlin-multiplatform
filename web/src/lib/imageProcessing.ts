export const DESTINATION_IMAGE_SPEC = { maxWidth: 1280, maxHeight: 1280, maxBytes: 800 * 1024, minimumWidth: 480 }
export const DESTINATION_PREVIEW_SPEC = { maxWidth: 640, maxHeight: 640, maxBytes: 100 * 1024, minimumWidth: 160 }
export const EXPERIENCE_THUMBNAIL_SPEC = { maxWidth: 640, maxHeight: 640, maxBytes: 100 * 1024, minimumWidth: 160 }

const MINIMUM_IMAGE_QUALITY = 0.45
const MAXIMUM_IMAGE_QUALITY = 0.92
const IMAGE_QUALITY_SEARCH_ITERATION_COUNT = 7
const IMAGE_WIDTH_DECREMENT_RATIO = 0.9

const loadImageElement = async (file: Blob): Promise<HTMLImageElement> => {
  const objectUrl = URL.createObjectURL(file)
  try {
    const imageElement = new Image()
    imageElement.src = objectUrl
    await imageElement.decode()
    return imageElement
  } finally {
    URL.revokeObjectURL(objectUrl)
  }
}

const toBlob = async (canvas: HTMLCanvasElement, quality: number): Promise<Blob> => {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (binary) => {
        if (binary == null) {
          reject(new Error("이미지 인코딩에 실패했습니다."))
          return
        }
        resolve(binary)
      },
      "image/jpeg",
      quality
    )
  })
}

const compressByTargetSize = async (canvasElement: HTMLCanvasElement, maxBytes: number): Promise<Blob> => {
  const bestQualityBlob = await toBlob(canvasElement, MAXIMUM_IMAGE_QUALITY)
  if (bestQualityBlob.size <= maxBytes) {
    return bestQualityBlob
  }

  const minimumQualityBlob = await toBlob(canvasElement, MINIMUM_IMAGE_QUALITY)
  if (minimumQualityBlob.size > maxBytes) {
    return minimumQualityBlob
  }

  let minimumQuality = MINIMUM_IMAGE_QUALITY
  let maximumQuality = MAXIMUM_IMAGE_QUALITY
  let selectedBlob = minimumQualityBlob

  for (let iteration = 0; iteration < IMAGE_QUALITY_SEARCH_ITERATION_COUNT; iteration += 1) {
    const quality = (minimumQuality + maximumQuality) / 2
    const binary = await toBlob(canvasElement, quality)

    if (binary.size > maxBytes) {
      maximumQuality = quality
    } else {
      minimumQuality = quality
      selectedBlob = binary
    }
  }

  return selectedBlob
}

type CropArea = {
  sourceX: number
  sourceY: number
  sourceWidth: number
  sourceHeight: number
}

export const cropAndCompressImage = async (
  file: Blob,
  spec: typeof DESTINATION_IMAGE_SPEC,
  crop?: CropArea
): Promise<Blob> => {
  const image = await loadImageElement(file)
  const sourceX = Math.min(Math.max(0, crop?.sourceX ?? 0), image.naturalWidth - 1)
  const sourceY = Math.min(Math.max(0, crop?.sourceY ?? 0), image.naturalHeight - 1)
  const sourceWidth = Math.min(Math.max(1, crop?.sourceWidth ?? image.naturalWidth), image.naturalWidth - sourceX)
  const sourceHeight = Math.min(Math.max(1, crop?.sourceHeight ?? image.naturalHeight), image.naturalHeight - sourceY)
  const scale = Math.min(1, spec.maxWidth / sourceWidth, spec.maxHeight / sourceHeight)
  const canvas = document.createElement("canvas")
  const context = canvas.getContext("2d")
  if (context == null) {
    throw new Error("이미지 크기를 조정할 수 없습니다.")
  }

  const render = (width: number): Promise<Blob> => {
    canvas.width = width
    canvas.height = Math.max(1, Math.round(width * sourceHeight / sourceWidth))
    context.imageSmoothingQuality = "high"
    context.drawImage(image, sourceX, sourceY, sourceWidth, sourceHeight, 0, 0, canvas.width, canvas.height)
    return compressByTargetSize(canvas, spec.maxBytes)
  }

  let width = Math.max(1, Math.floor(sourceWidth * scale))
  let binary = await render(width)
  while (binary.size > spec.maxBytes && width > spec.minimumWidth) {
    width = Math.max(spec.minimumWidth, Math.floor(width * IMAGE_WIDTH_DECREMENT_RATIO))
    binary = await render(width)
  }
  if (binary.size > spec.maxBytes) {
    throw new Error(`사진을 ${spec.maxBytes / 1024} KiB 이하로 압축할 수 없습니다.`)
  }
  return binary
}
