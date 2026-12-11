package com.jhaiian.lucky.engine

import android.content.Context
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Base64

object StreamCertificates {
    private const val DIRECTORY = "network"
    private const val FILE_NAME = "trusted-ca.pem"
    private val SUPPORTED_KEYS = setOf("RSA", "EC")

    private val lock = Any()

    @Volatile
    private var cached: String? = null

    fun bundle(context: Context): String? {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            val built = runCatching { write(context.applicationContext) }.getOrNull()
            cached = built
            return built
        }
    }

    private fun write(context: Context): String? {
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        val encoder = Base64.getMimeEncoder(64, "\n".toByteArray(Charsets.US_ASCII))
        val text = StringBuilder()
        for (alias in store.aliases()) {
            val certificate = runCatching { store.getCertificate(alias) as? X509Certificate }.getOrNull() ?: continue
            if (certificate.publicKey?.algorithm !in SUPPORTED_KEYS) continue
            val encoded = runCatching { certificate.encoded }.getOrNull() ?: continue
            text.append("-----BEGIN CERTIFICATE-----\n")
                .append(encoder.encodeToString(encoded))
                .append("\n-----END CERTIFICATE-----\n")
        }
        if (text.isEmpty()) return null
        val directory = File(context.noBackupFilesDir, DIRECTORY).apply { mkdirs() }
        val target = File(directory, FILE_NAME)
        val staging = File(directory, "$FILE_NAME.tmp")
        staging.writeText(text.toString(), Charsets.US_ASCII)
        if (!staging.renameTo(target)) {
            staging.copyTo(target, overwrite = true)
            staging.delete()
        }
        return target.absolutePath
    }
}
