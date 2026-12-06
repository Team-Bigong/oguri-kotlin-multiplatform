import { initializeApp, getApps } from "firebase/app"
import { deleteObject, getBlob, getDownloadURL, getStorage, ref, uploadBytes } from "firebase/storage"
import { webEnvironment } from "../config/env"

const firebaseApplication = getApps()[0] ?? initializeApp({
  apiKey: webEnvironment.firebaseApiKey,
  authDomain: webEnvironment.firebaseAuthDomain,
  projectId: webEnvironment.firebaseProjectId,
  storageBucket: webEnvironment.firebaseStorageBucket,
  messagingSenderId: webEnvironment.firebaseMessagingSenderId,
  appId: webEnvironment.firebaseAppId,
  measurementId: webEnvironment.firebaseMeasurementId || undefined
})

const firebaseStorage = getStorage(firebaseApplication)

export const uploadImageToFirebaseStorage = async (binary: Blob, objectPath: string): Promise<string> => {
  const storageReference = ref(firebaseStorage, objectPath)
  await uploadBytes(storageReference, binary, { contentType: binary.type })
  try {
    return await getDownloadURL(storageReference)
  } catch (error) {
    await deleteObject(storageReference).catch(() => undefined)
    throw error
  }
}

export const uploadDestinationImagePair = async (
  original: Blob,
  preview: Blob,
  directory: string
): Promise<{ imageUrl: string; previewUrl: string }> => {
  const imageUrl = await uploadImageToFirebaseStorage(original, `${directory}/original.jpg`)
  try {
    const previewUrl = await uploadImageToFirebaseStorage(preview, `${directory}/preview.jpg`)
    return { imageUrl, previewUrl }
  } catch (error) {
    await deleteImageFromFirebaseStorageByUrl(imageUrl).catch(() => undefined)
    throw error
  }
}

const extractObjectPathFromFirebaseStorageUrl = (imageUrl: string): string => {
  const parsedUrl = new URL(imageUrl)
  const encodedObjectPath = parsedUrl.pathname.split("/o/")[1] ?? ""
  const decodedObjectPath = decodeURIComponent(encodedObjectPath)

  if (decodedObjectPath.length === 0) {
    throw new Error("Firebase 이미지 경로를 확인할 수 없습니다.")
  }

  return decodedObjectPath
}

export const getImageBlobFromFirebaseStorageByUrl = async (imageUrl: string): Promise<Blob> => {
  const objectPath = extractObjectPathFromFirebaseStorageUrl(imageUrl)
  const storageReference = ref(firebaseStorage, objectPath)
  return getBlob(storageReference)
}

export const deleteImageFromFirebaseStorageByUrl = async (imageUrl: string): Promise<void> => {
  const objectPath = extractObjectPathFromFirebaseStorageUrl(imageUrl)
  const storageReference = ref(firebaseStorage, objectPath)
  await deleteObject(storageReference)
}
