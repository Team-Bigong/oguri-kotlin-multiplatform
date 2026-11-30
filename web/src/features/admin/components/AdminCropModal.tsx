import React from "react"
import { Text, View } from "react-native"
import {
  htmlCropBaseImageStyle,
  htmlCropOutsideBottomStyle,
  htmlCropOutsideLeftStyle,
  htmlCropOutsideRightStyle,
  htmlCropOutsideTopStyle,
  htmlCropResizeHandleStyle,
  htmlCropStageStyle,
  htmlPrimaryCropAreaStyle,
  htmlReferenceGuideStyle,
  htmlSecondaryCropGuideStyle,
  styles
} from "../styles/adminStyles"
import { CropArea, CropImageRenderMetrics, CropQueueItem, CropSessionState } from "../types/adminLocalTypes"
import { ActionButton } from "./ActionButton"

type AdminCropModalProps = {
  cropSessionState: CropSessionState
  cropSessionItem: CropQueueItem
  cropImageRenderMetrics: CropImageRenderMetrics
  primaryGuideRectInCropArea: CropArea | null
  secondaryGuideRectInCropArea: CropArea | null
  onBeginMoveCropArea: (event: React.MouseEvent<HTMLDivElement>) => void
  onBeginResizeCropArea: (event: React.MouseEvent<HTMLDivElement>) => void
  onResetCropArea: () => void
  onClose: () => void
  onApply: () => void
}

export const AdminCropModal = ({
  cropSessionState,
  cropSessionItem,
  cropImageRenderMetrics,
  primaryGuideRectInCropArea,
  secondaryGuideRectInCropArea,
  onBeginMoveCropArea,
  onBeginResizeCropArea,
  onResetCropArea,
  onClose,
  onApply
}: AdminCropModalProps): React.JSX.Element => {
  return (
    <View style={styles.cropModalBackdrop}>
      <View style={styles.cropModalCard}>
        <Text style={styles.cropModalTitle}>
          {cropSessionState.targetType === "destination" ? "장소 사진 자르기" : "체험 썸네일 자르기"}
        </Text>
        <Text style={styles.helperText}>
          {cropSessionState.currentIndex + 1} / {cropSessionState.queueItems.length} · 사각형 안에 있는 부분만 저장해요.
        </Text>
        <div
          style={{
            ...htmlCropStageStyle,
            width: cropImageRenderMetrics.displayWidth,
            height: cropImageRenderMetrics.displayHeight
          }}
        >
          <img
            src={cropSessionItem.previewUrl}
            alt="자르기 미리 보기"
            draggable={false}
            style={htmlCropBaseImageStyle}
          />
          <div
            style={{
              ...htmlCropOutsideTopStyle,
              height: cropSessionState.cropArea.y * cropImageRenderMetrics.displayScale
            }}
          />
          <div
            style={{
              ...htmlCropOutsideBottomStyle,
              top: (cropSessionState.cropArea.y + cropSessionState.cropArea.height) * cropImageRenderMetrics.displayScale
            }}
          />
          <div
            style={{
              ...htmlCropOutsideLeftStyle,
              top: cropSessionState.cropArea.y * cropImageRenderMetrics.displayScale,
              height: cropSessionState.cropArea.height * cropImageRenderMetrics.displayScale,
              width: cropSessionState.cropArea.x * cropImageRenderMetrics.displayScale
            }}
          />
          <div
            style={{
              ...htmlCropOutsideRightStyle,
              top: cropSessionState.cropArea.y * cropImageRenderMetrics.displayScale,
              left: (cropSessionState.cropArea.x + cropSessionState.cropArea.width) * cropImageRenderMetrics.displayScale,
              height: cropSessionState.cropArea.height * cropImageRenderMetrics.displayScale
            }}
          />
          <div
            style={{
              ...htmlPrimaryCropAreaStyle,
              left: cropSessionState.cropArea.x * cropImageRenderMetrics.displayScale,
              top: cropSessionState.cropArea.y * cropImageRenderMetrics.displayScale,
              width: cropSessionState.cropArea.width * cropImageRenderMetrics.displayScale,
              height: cropSessionState.cropArea.height * cropImageRenderMetrics.displayScale
            }}
            onMouseDown={onBeginMoveCropArea}
          >
            {secondaryGuideRectInCropArea != null && (
              <div
                style={{
                  ...htmlSecondaryCropGuideStyle,
                  left: secondaryGuideRectInCropArea.x,
                  top: secondaryGuideRectInCropArea.y,
                  width: secondaryGuideRectInCropArea.width,
                  height: secondaryGuideRectInCropArea.height
                }}
              />
            )}
            {primaryGuideRectInCropArea != null && (
              <div
                style={{
                  ...htmlReferenceGuideStyle,
                  left: primaryGuideRectInCropArea.x,
                  top: primaryGuideRectInCropArea.y,
                  width: primaryGuideRectInCropArea.width,
                  height: primaryGuideRectInCropArea.height
                }}
              />
            )}
            <div
              style={htmlCropResizeHandleStyle}
              onMouseDown={onBeginResizeCropArea}
            />
          </div>
        </div>
        <Text style={styles.helperText}>
          기준선은 권장 비율이에요. 사각형을 옮기거나 원하는 비율로 크기를 조절할 수도 있어요.
        </Text>
        <View style={styles.rowButtonContainer}>
          <ActionButton label="자르기 영역 초기화" variant="secondary" onPress={onResetCropArea} />
        </View>
        <View style={styles.rowButtonContainer}>
          <ActionButton label="취소" variant="secondary" onPress={onClose} />
          <ActionButton label={cropSessionState.isProcessing ? "이미지 처리 중" : "자른 이미지 올리기"} onPress={onApply} />
        </View>
      </View>
    </View>
  )
}
