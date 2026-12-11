package edu.rit.campus.core

import kotlinx.serialization.Serializable
import java.net.URI
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID

/** Import through the authenticated Admin flow. This file contains a credential; never log it. */
@Serializable
data class RobotPairing(
    val schemaVersion: Int = 1,
    val serverId: String,
    val name: String = "RIT social robot",
    val baseUrl: String,
    val certificatePem: String,
    val accessToken: String,
) {
    override fun toString() = "RobotPairing(serverId=$serverId, credentials=REDACTED)"
}

fun validatePairing(pairing: RobotPairing): X509Certificate {
    require(pairing.schemaVersion == 1)
    require(UUID.fromString(pairing.serverId).toString() == pairing.serverId)
    require(pairing.name.length in 1..80 && pairing.name.none(Char::isISOControl))
    require(pairing.accessToken.matches(Regex("[A-Za-z0-9_-]{43}"))) { "Invalid pairing credential" }
    val uri = URI(pairing.baseUrl)
    require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
        uri.port in -1..65535 && uri.port != 0 && uri.rawQuery == null && uri.rawFragment == null && uri.path in listOf("", "/")) {
        "A complete HTTPS server address is required"
    }
    require(pairing.certificatePem.length in 100..16_384)
    val certificates = CertificateFactory.getInstance("X.509").generateCertificates(pairing.certificatePem.byteInputStream())
    require(certificates.size == 1) { "Pair exactly one robot certificate" }
    return (certificates.single() as X509Certificate).also { it.checkValidity() }
}

@Serializable
data class BridgeHealth(val apiVersion: Int = 2, val serverId: String, val status: String = "ready", val agxAvailable: Boolean = false)

@Serializable
data class RefreshProgress(
    val id: String = "",
    val phase: String = "idle", // idle, running, ready, partial, failed
    val message: String = "No update requested",
    val startedAt: String? = null,
    val completedAt: String? = null,
)

@Serializable data class BridgeError(val code: String, val message: String)
