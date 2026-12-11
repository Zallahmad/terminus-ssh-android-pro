package com.terminus.ssh.ssh

import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class Socks5Proxy(
    private val session: Session,
    private val localPort: Int,
    private val scope: CoroutineScope
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start() {
        val server = ServerSocket(localPort, 32, InetAddress.getByName("127.0.0.1"))
        serverSocket = server
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) { handleClient(client) }
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private suspend fun handleClient(socket: Socket) {
        var channel: ChannelDirectTCPIP? = null
        try {
            socket.use { s ->
                val inp = DataInputStream(s.getInputStream())
                val out = s.getOutputStream()

                // Greeting
                val ver = inp.readUnsignedByte()
                if (ver != 5) return
                val nMethods = inp.readUnsignedByte()
                val methods = ByteArray(nMethods)
                inp.readFully(methods)
                out.write(byteArrayOf(0x05, 0x00)) // No auth
                out.flush()

                // Request
                val reqVer = inp.readUnsignedByte()
                val cmd = inp.readUnsignedByte()
                inp.readUnsignedByte() // RSV
                val atyp = inp.readUnsignedByte()
                if (reqVer != 5 || cmd != 1) {
                    out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    out.flush()
                    return
                }

                val targetHost = when (atyp) {
                    1 -> {
                        val addr = ByteArray(4)
                        inp.readFully(addr)
                        InetAddress.getByAddress(addr).hostAddress ?: return
                    }
                    3 -> {
                        val len = inp.readUnsignedByte()
                        val domain = ByteArray(len)
                        inp.readFully(domain)
                        String(domain, Charsets.UTF_8)
                    }
                    4 -> {
                        val addr = ByteArray(16)
                        inp.readFully(addr)
                        InetAddress.getByAddress(addr).hostAddress ?: return
                    }
                    else -> return
                }
                val targetPort = inp.readUnsignedShort()

                channel = (session.openChannel("direct-tcpip") as ChannelDirectTCPIP).apply {
                    setHost(targetHost)
                    setPort(targetPort)
                    connect(10_000)
                }

                // Reply OK
                out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()

                val chIn = channel!!.inputStream
                val chOut = channel!!.outputStream

                val pump1 = scope.launch(Dispatchers.IO) { copyStream(inp, chOut) }
                val pump2 = scope.launch(Dispatchers.IO) { copyStream(chIn, out) }
                pump1.join()
                pump2.join()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { channel?.disconnect() }
        }
    }

    private fun copyStream(inp: InputStream, out: OutputStream) {
        val buf = ByteArray(4096)
        try {
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                out.flush()
            }
        } catch (_: Exception) {
        }
    }
}
