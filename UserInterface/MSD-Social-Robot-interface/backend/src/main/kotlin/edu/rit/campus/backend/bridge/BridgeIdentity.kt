package edu.rit.campus.backend.bridge

import edu.rit.campus.core.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

@Serializable
data class BridgeSettings(val serverId: String, val accessToken: String, val adapterToken: String, val dataDirectory: String, val port: Int) {
    override fun toString() = "BridgeSettings(serverId=$serverId, credentials=REDACTED)"
}

private fun privateMode(path: Path, directory: Boolean = false) {
    try { Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(if(directory) "rwx------" else "rw-------")) }
    catch (_: UnsupportedOperationException) { /* On Windows use the account's private directory ACL. */ }
}
private fun randomToken(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

/** Create a unique identity on the actual server. Re-running never overwrites existing credentials. */
fun createBridgeIdentity(directory: Path, host: String, port: Int, dataDirectory: Path): RobotPairing {
    require(port in 1..65535)
    require(host.length <= 253 && host.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?"))) { "Use an IPv4 address or DNS hostname" }
    val ip = host.matches(Regex("[0-9]+(?:\\.[0-9]+){3}"))
    if(ip) require(host.split('.').all { (it.toIntOrNull() ?: -1) in 0..255 })
    Files.createDirectories(directory); privateMode(directory,true)
    Files.list(directory).use { require(!it.findAny().isPresent) { "Identity directory must be empty; existing pairings are never overwritten" } }
    val password = randomToken()
    val passwordFile = directory.resolve("keystore-password.txt")
    Files.writeString(passwordFile,password); privateMode(passwordFile)
    val keytool = Path.of(System.getProperty("java.home"),"bin","keytool").toString()
    val store = directory.resolve("identity.p12")
    val log = directory.resolve("setup.log")
    fun run(vararg arguments: String) {
        val process = ProcessBuilder(listOf(keytool)+arguments).redirectErrorStream(true).redirectOutput(log.toFile()).start()
        check(process.waitFor(30,TimeUnit.SECONDS).also { if(!it) process.destroyForcibly() }) { "Certificate setup timed out" }
        check(process.exitValue()==0) { "Certificate setup failed; inspect the local setup log" }
    }
    val sans = linkedSetOf("dns:localhost","ip:127.0.0.1","ip:10.0.2.2",if(ip) "ip:$host" else "dns:$host").joinToString(",")
    run("-genkeypair","-alias","robot","-keyalg","RSA","-keysize","2048","-validity","365","-dname","CN=RIT campus robot",
        "-ext","SAN=$sans","-ext","BC=ca:false","-ext","EKU=serverAuth","-storetype","PKCS12","-keystore",store.toString(),"-storepass:file",passwordFile.toString(),"-noprompt")
    privateMode(store)
    val certificate = directory.resolve("certificate.pem")
    run("-exportcert","-rfc","-alias","robot","-keystore",store.toString(),"-storepass:file",passwordFile.toString(),"-file",certificate.toString())
    privateMode(certificate)
    val settings = BridgeSettings(UUID.randomUUID().toString(),randomToken(),randomToken(),dataDirectory.toAbsolutePath().toString(),port)
    val pairing = RobotPairing(serverId=settings.serverId,baseUrl="https://$host:$port",certificatePem=Files.readString(certificate),accessToken=settings.accessToken)
    validatePairing(pairing)
    val config = directory.resolve("server.json")
    Files.writeString(config,offlineJson.encodeToString(settings)); privateMode(config)
    val tablet = directory.resolve("tablet-connection.json")
    Files.writeString(tablet,offlineJson.encodeToString(pairing)); privateMode(tablet)
    Files.deleteIfExists(log)
    return pairing
}

fun serverTls(directory: Path): SSLContext {
    val password = Files.readString(directory.resolve("keystore-password.txt")).trim().toCharArray()
    try {
        val keys = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(directory.resolve("identity.p12")).use { load(it,password) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys,password) }
        return SSLContext.getInstance("TLS").apply { init(managers.keyManagers,null,SecureRandom()) }
    } finally { password.fill('\u0000') }
}
