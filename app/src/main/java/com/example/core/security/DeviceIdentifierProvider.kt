package com.example.core.security

import android.os.Build
import com.example.BuildConfig
import com.example.domain.model.DeviceMetadata

/**
 * Coleta transparente e estritamente limitada de identificação do aparelho Android.
 * NÃO coleta IMEI, IMSI, MAC, número de série protegido, contatos, mensagens ou arquivos.
 */
class DeviceIdentifierProvider(
    private val sessionStore: SecureSessionStore
) {
    suspend fun collectMetadata(): DeviceMetadata {
        val uuid = sessionStore.getOrCreateInstallationUuid()
        return DeviceMetadata(
            installationUuid = uuid,
            manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() },
            model = Build.MODEL.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            apiLevel = Build.VERSION.SDK_INT,
            appVersion = BuildConfig.VERSION_NAME
        )
    }
}
