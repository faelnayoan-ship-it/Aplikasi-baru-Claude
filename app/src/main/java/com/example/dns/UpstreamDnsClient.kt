package com.example.dns

import com.example.vpn.PacketParsers
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Sends DNS queries to upstream resolvers over UDP port 53 (with TCP port 53 fallback
 * when truncated or on UDP failure). Uses [protectSocket] to bypass VPN TUN and prevent DNS loops.
 */
class UpstreamDnsClient(
    private val protectUdpSocket: (DatagramSocket) -> Boolean,
    private val protectTcpSocket: (Socket) -> Boolean
) {

    sealed class Result {
        data class Success(val responseBytes: ByteArray, val serverUsed: String, val latencyMs: Long) : Result()
        data class Failure(val errorMessage: String) : Result()
    }

    fun resolve(
        queryBytes: ByteArray,
        upstreamServers: List<String>,
        timeoutMs: Int,
        virtualDnsIps: Set<String> = setOf("10.111.222.1", "fd00:111:222::1")
    ): Result {
        val candidates = upstreamServers
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in virtualDnsIps }
            .distinct()
            .ifEmpty { listOf("1.1.1.1", "9.9.9.9") }

        var lastError = "No upstream DNS servers reachable"
        for (server in candidates) {
            val start = System.currentTimeMillis()
            val udpRes = queryUdp(queryBytes, server, timeoutMs)
            if (udpRes != null) {
                val parsed = DnsPacket.parse(udpRes)
                if (parsed != null && parsed.isTruncated) {
                    val tcpRes = queryTcp(queryBytes, server, timeoutMs)
                    if (tcpRes != null) {
                        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                        return Result.Success(tcpRes, server, elapsed)
                    }
                }
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                return Result.Success(udpRes, server, elapsed)
            }
            val tcpRes = queryTcp(queryBytes, server, timeoutMs)
            if (tcpRes != null) {
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                return Result.Success(tcpRes, server, elapsed)
            }
            lastError = "Timeout or unreachable upstream DNS: $server"
        }
        return Result.Failure(lastError)
    }

    private fun queryUdp(query: ByteArray, serverIp: String, timeoutMs: Int): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protectUdpSocket(socket)) {
                return null
            }
            socket.soTimeout = timeoutMs.coerceIn(500, 15000)
            val addr = InetAddress.getByName(serverIp)
            val sendPacket = DatagramPacket(query, query.size, addr, 53)
            socket.send(sendPacket)

            val recvBuf = ByteArray(4096)
            val recvPacket = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(recvPacket)
            if (recvPacket.length >= 12) {
                recvBuf.copyOf(recvPacket.length)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun queryTcp(query: ByteArray, serverIp: String, timeoutMs: Int): ByteArray? {
        var socket: Socket? = null
        return try {
            socket = Socket()
            if (!protectTcpSocket(socket)) {
                return null
            }
            val clampedTimeout = timeoutMs.coerceIn(500, 15000)
            socket.soTimeout = clampedTimeout
            socket.connect(InetSocketAddress(InetAddress.getByName(serverIp), 53), clampedTimeout)
            val out = DataOutputStream(socket.getOutputStream())
            val lenPrefix = ByteArray(2)
            PacketParsers.writeUInt16(lenPrefix, 0, query.size)
            out.write(lenPrefix)
            out.write(query)
            out.flush()

            val input = DataInputStream(socket.getInputStream())
            val respLen = input.readUnsignedShort()
            if (respLen < 12 || respLen > 65535) return null
            val resp = ByteArray(respLen)
            input.readFully(resp)
            resp
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }
}
