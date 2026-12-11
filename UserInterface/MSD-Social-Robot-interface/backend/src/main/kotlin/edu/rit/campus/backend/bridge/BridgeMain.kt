package edu.rit.campus.backend.bridge

import edu.rit.campus.core.offlineJson
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import kotlin.system.exitProcess

fun main(args:Array<String>) {
    try {
        require(args.isNotEmpty() && args[0] in setOf("setup","serve")) { "Use setup or serve" }
        val rest=args.drop(1)
        require(rest.size%2==0)
        val pairs=rest.chunked(2)
        require(pairs.map { it[0] }.distinct().size==pairs.size)
        val options=pairs.associate { it[0] to it[1] }
        require(options.keys.all { it in setOf("--directory","--host","--port","--data","--bind") })
        val directory=Path.of(options["--directory"] ?: ".local/robot-bridge").toAbsolutePath()
        if(args[0]=="setup") {
            createBridgeIdentity(directory,options["--host"] ?: "localhost",options["--port"]?.toInt() ?: 8443,Path.of(options["--data"] ?: "data/generated"))
            println("Robot identity created in $directory")
            println("Import tablet-connection.json through tablet Admin. It contains a private pairing credential; keep it with the project team.")
        } else {
            require(options["--host"]==null && options["--port"]==null && options["--data"]==null) { "Server identity/configuration comes from its setup directory" }
            val settings=offlineJson.decodeFromString<BridgeSettings>(Files.readString(directory.resolve("server.json")))
            val host=options["--bind"] ?: "127.0.0.1"
            val server=CampusBridgeServer(settings,serverTls(directory),host).start()
            val stopped=CountDownLatch(1)
            Runtime.getRuntime().addShutdownHook(Thread { server.close();stopped.countDown() })
            println("Campus bridge listening on HTTPS port ${server.port} (bind $host). AGX is not connected.")
            stopped.await()
        }
    } catch(_:Exception) {
        // Never include parser/argument dumps that might contain pairing credentials.
        System.err.println("Robot bridge could not start. Check its command options, Java installation and private identity/configuration files.")
        exitProcess(1)
    }
}
