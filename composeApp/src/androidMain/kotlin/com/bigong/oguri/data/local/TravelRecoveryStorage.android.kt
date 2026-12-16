package com.bigong.oguri.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.bigong.oguri.core.platform.OguriPlatformContextHolder
import java.io.File
import java.io.FileNotFoundException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private class AndroidTravelRecoveryStorage(private val fileName: String) : TravelRecoveryStorage {
    private val keyAlias: String = "oguri-$fileName"

    private companion object {
        const val NONCE_SIZE: Int = 12
        const val TAG_BITS: Int = 128
        const val CIPHER: String = "AES/GCM/NoPadding"
    }

    @Synchronized
    override fun <Result> access(block: (String?, (String?) -> Unit) -> Result): Result {
        val context = requireNotNull(OguriPlatformContextHolder.applicationContext)
        val file = AtomicFile(File(context.noBackupFilesDir, fileName))
        val stored =
            try {
                file.readFully().let { bytes ->
                    require(bytes.size > NONCE_SIZE)
                    val cipher = Cipher.getInstance(CIPHER)
                    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes.copyOf(NONCE_SIZE)))
                    cipher.doFinal(bytes, NONCE_SIZE, bytes.size - NONCE_SIZE).decodeToString()
                }
            } catch (_: FileNotFoundException) {
                null
            } catch (_: GeneralSecurityException) {
                file.delete()
                null
            } catch (_: IllegalArgumentException) {
                file.delete()
                null
            }

        return block(stored) { value ->
            if (value == null) {
                file.delete()
            } else {
                val cipher = Cipher.getInstance(CIPHER)
                cipher.init(Cipher.ENCRYPT_MODE, key())
                val output = file.startWrite()
                try {
                    output.write(cipher.iv)
                    output.write(cipher.doFinal(value.encodeToByteArray()))
                    file.finishWrite(output)
                } catch (failure: Exception) {
                    file.failWrite(output)
                    throw failure
                }
            }
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        return KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec
                        .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
            }.generateKey()
    }
}

private val planRecoveryStorage = AndroidTravelRecoveryStorage("travel-recovery")
private val ledgerRecoveryStorage = AndroidTravelRecoveryStorage("travel-ledger-recovery")

internal actual fun travelRecoveryStorage(file: TravelRecoveryFile): TravelRecoveryStorage =
    when (file) {
        TravelRecoveryFile.PLAN -> planRecoveryStorage
        TravelRecoveryFile.LEDGER -> ledgerRecoveryStorage
    }
