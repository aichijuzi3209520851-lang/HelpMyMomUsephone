package com.lcw.assist.net

import com.lcw.assist.App
import com.lcw.assist.R
import com.lcw.assist.data.Config
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient

/** 协助与版本更新共享证书校验和连接池。地址、请求头及超时仍由各调用方设置。 */
internal val pinnedHttp: OkHttpClient by lazy {
    val pin: ByteArray =
        Config.PIN_SPKI_SHA256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val cf = CertificateFactory.getInstance("X.509")
    val ca = App.app.resources.openRawResource(R.raw.assist_ca).use {
        cf.generateCertificate(it)
    } as X509Certificate
    val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        setCertificateEntry("assist", ca)
    }
    val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
        init(ks)
    }
    val tm = tmf.trustManagers.first { it is X509TrustManager } as X509TrustManager
    val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
    OkHttpClient.Builder()
        .sslSocketFactory(ssl.socketFactory, tm)
        .hostnameVerifier { _, session ->
            val cert = session.peerCertificates.firstOrNull() as? X509Certificate
            cert != null && MessageDigest.getInstance("SHA-256")
                .digest(cert.publicKey.encoded).contentEquals(pin)
        }
        .pingInterval(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
}
