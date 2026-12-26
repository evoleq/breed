package org.evoleq.breed.bridge

import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/** Only this process's private key and the other role's public leaf are mounted. */
internal class BridgeIdentity private constructor(
    val local: X509Certificate,
    val peer: X509Certificate,
    val tls: SSLContext
) {
    companion object {
        fun load(directory: Path): BridgeIdentity {
            val pin = Files.newInputStream(directory.resolve("peer.pem")).use {
                CertificateFactory.getInstance("X.509").generateCertificates(it).single() as X509Certificate
            }
            val trusted = KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setCertificateEntry("peer", pin)
            }
            val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            trust.init(trusted)

            val source = KeyStore.getInstance("PKCS12")
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            val password = Files.readString(directory.resolve("password")).trimEnd('\r', '\n').toCharArray()
            try {
                require(password.isNotEmpty())
                Files.newInputStream(directory.resolve("identity.p12")).use { source.load(it, password) }
                keys.init(source, password)
            } finally {
                password.fill('\u0000')
            }
            val alias = source.aliases().toList().single()
            require(source.isKeyEntry(alias))
            val local = source.getCertificate(alias) as X509Certificate
            val tls = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, trust.trustManagers, null) }
            return BridgeIdentity(local, pin, tls)
        }
    }
}
