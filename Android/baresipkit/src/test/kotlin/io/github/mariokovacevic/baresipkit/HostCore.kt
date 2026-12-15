package io.github.mariokovacevic.baresipkit

import org.junit.Assume.assumeTrue
import java.net.DatagramSocket
import java.net.ServerSocket
import java.util.UUID

object HostCore {
    val instanceUuid: UUID = UUID.fromString("00000000-0000-4000-8000-00000000b5c1")

    /**
     * A port that is free for UDP and for TCP. The engine listens on both, so a port that only
     * UDP had free sometimes failed the start with "Address already in use".
     */
    fun freePort(): Int {
        repeat(50) {
            val port = DatagramSocket(0).use { it.localPort }
            val tcpFree = runCatching { ServerSocket(port).use { } }.isSuccess
            if (tcpFree) return port
        }
        error("no port that is free for both UDP and TCP")
    }

    fun require() {
        assumeTrue(System.getProperty("baresipkit.hostCore") == "true")
    }

    fun configuration(): BaresipConfiguration =
        BaresipConfiguration(instanceUuid) {
            modules = listOf("g711", "l16", "auconv", "auresamp", "ausine", "aufile", "fakevideo")
            audio {
                sourceModule = "ausine"
                playerModule = "aufile"
                playerDevice = "/dev/null"
            }
            extraConfiguration = "sip_listen\t\t0.0.0.0:0"
        }
}
