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
            val pin = readCertificate(directory.resolve("peer.pem"))
            val keys = OwnKeys.load(directory)
            return BridgeIdentity(keys.certificate, pin, keys.context(listOf(pin)))
        }
    }
}

internal fun readCertificate(file: Path): X509Certificate = Files.newInputStream(file).use {
    CertificateFactory.getInstance("X.509").generateCertificates(it).single() as X509Certificate
}

/** This process's private key from `identity.p12` and `password`. */
internal class OwnKeys private constructor(val certificate: X509Certificate, private val keys: KeyManagerFactory) {

    /** Trusts exactly the given certificates and no authority. */
    fun context(trusted: List<X509Certificate>): SSLContext {
        val pins = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            trusted.forEachIndexed { index, certificate -> setCertificateEntry("peer-$index", certificate) }
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        trust.init(pins)
        return SSLContext.getInstance("TLS").apply { init(keys.keyManagers, trust.trustManagers, null) }
    }

    companion object {
        fun load(directory: Path): OwnKeys {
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
            return OwnKeys(source.getCertificate(alias) as X509Certificate, keys)
        }
    }
}
