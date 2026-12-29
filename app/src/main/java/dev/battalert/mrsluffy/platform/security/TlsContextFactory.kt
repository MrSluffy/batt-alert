/*
 * Copyright 2026 John Andrew Camu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.battalert.mrsluffy.platform.security

import java.net.Socket
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager

/**
 * TLS 1.3 with mutual authentication. Trust is key pinning, not PKI:
 * - Client side pins the server's expected key fingerprint (from pairing or the paired-device table).
 * - Server side requires a client certificate but accepts any key at the TLS layer; the
 *   application layer then authorizes the authenticated fingerprint (paired device or a valid
 *   one-time pairing token). TLS guarantees the peer holds the private key for that fingerprint.
 */
@Singleton
class TlsContextFactory @Inject constructor(private val identity: IdentityKeyManager) {

    fun serverContext(): SSLContext = SSLContext.getInstance("TLS").apply {
        init(arrayOf(IdentityKeyManagerAdapter(identity)), arrayOf(AnyClientKeyTrustManager), null)
    }

    fun clientContext(expectedServerFingerprint: String): SSLContext = SSLContext.getInstance("TLS").apply {
        init(arrayOf(IdentityKeyManagerAdapter(identity)), arrayOf(PinnedServerTrustManager(expectedServerFingerprint)), null)
    }

    companion object {
        val PROTOCOLS = arrayOf("TLSv1.3")

        fun peerFingerprint(socket: SSLSocket): String {
            val cert = socket.session.peerCertificates.firstOrNull() as? X509Certificate
                ?: throw CertificateException("No peer certificate")
            return IdentityKeyManager.fingerprintOf(cert)
        }
    }
}

private class IdentityKeyManagerAdapter(private val identity: IdentityKeyManager) : X509ExtendedKeyManager() {
    private val alias = IdentityKeyManager.ALIAS
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = alias
    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = alias
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) =
        alias.takeIf { keyType == null || keyType.startsWith("EC") }
    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) =
        alias.takeIf { keyType == null || keyType.startsWith("EC") }
    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(identity.certificate())
    override fun getPrivateKey(alias: String?): PrivateKey = identity.privateKeyEntry().privateKey
}

private object AnyClientKeyTrustManager : X509ExtendedTrustManager() {
    private fun requireChain(chain: Array<out X509Certificate>?) {
        if (chain.isNullOrEmpty()) throw CertificateException("Client certificate required")
    }
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = requireChain(chain)
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = requireChain(chain)
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = requireChain(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("Server role only")
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) =
        throw CertificateException("Server role only")
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) =
        throw CertificateException("Server role only")
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

private class PinnedServerTrustManager(expectedFingerprint: String) : X509ExtendedTrustManager() {
    private val expected = expectedFingerprint.lowercase().toByteArray()

    private fun verify(chain: Array<out X509Certificate>?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("No server certificate")
        val actual = IdentityKeyManager.fingerprintOf(leaf).toByteArray()
        if (!MessageDigest.isEqual(expected, actual)) throw CertificateException("Server key does not match paired device")
    }
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = verify(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = verify(chain)
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("Client role only")
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) =
        throw CertificateException("Client role only")
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) =
        throw CertificateException("Client role only")
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
