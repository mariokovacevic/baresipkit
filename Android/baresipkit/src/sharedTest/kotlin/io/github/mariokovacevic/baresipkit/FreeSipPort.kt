package io.github.mariokovacevic.baresipkit

import java.net.DatagramSocket
import java.net.ServerSocket

internal fun freeSipPort(): Int {
    repeat(50) {
        val port = DatagramSocket(0).use { it.localPort }
        val tcpFree = runCatching { ServerSocket(port).use { } }.isSuccess
        if (tcpFree) return port
    }
    error("no port that is free for both UDP and TCP")
}
