package com.thisara.arduel

import java.io.Closeable
import java.io.InputStream
import java.net.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

const val TCP_PORT = 47811
const val UDP_PORT = 47812
private const val ASK = "ARDUEL1?"
private const val ANSWER = "ARDUEL1! "

fun cleanName(s: String) = s.filter { !it.isISOControl() }.trim().take(14).ifEmpty { "Player" }

/** One open line to the other phone: text lines over TCP, with a heartbeat so a lost phone is noticed. */
class Link(private val socket: Socket, private val myName: String,
           private val onReady: (String) -> Unit, private val onLine: (String) -> Unit, private val onLost: () -> Unit) : Closeable {
    private val out = Executors.newSingleThreadExecutor()
    private val done = AtomicBoolean()

    fun open() {
        socket.tcpNoDelay = true; socket.soTimeout = 6000
        send("HELLO $myName")
        thread(name = "link-in") {
            try {
                val input = socket.getInputStream().buffered(); var ready = false
                while (true) {
                    val l = readLine(input) ?: break
                    if (l.startsWith("HELLO ")) { if (!ready) { ready = true; onReady(cleanName(l.substring(6))) } }
                    else if (l == "BYE") break
                    else if (l != "PING" && ready) onLine(l)
                }
            } catch (_: Exception) {}
            end(true)
        }
        thread(name = "link-beat") { while (!done.get()) { send("PING"); Thread.sleep(1500) } }
    }

    private fun readLine(i: InputStream): String? {
        val b = java.io.ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return null
            if (c == '\n'.code) return b.toString("UTF-8")
            if (b.size() > 200) throw java.io.IOException("line too long")
            b.write(c)
        }
    }

    fun send(s: String) {
        if (done.get()) return
        try { out.execute { try { socket.getOutputStream().write((s + "\n").toByteArray()) } catch (_: Exception) { end(true) } } }
        catch (_: java.util.concurrent.RejectedExecutionException) {}
    }

    private fun end(tell: Boolean) {
        if (!done.compareAndSet(false, true)) return
        try { socket.close() } catch (_: Exception) {}
        out.shutdown()
        if (tell) onLost()
    }

    override fun close() {
        if (done.get()) return
        send("BYE")
        try { out.execute { end(false) } } catch (_: Exception) {}
    }
}

/** Waits for the other phone: answers "who is there?" broadcasts and accepts one connection. */
class Host(private val name: String, private val onSocket: (Socket) -> Unit) : Closeable {
    private val tcp = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(TCP_PORT)) }
    private val udp = try { DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(UDP_PORT)) } } catch (e: Exception) { tcp.close(); throw e }

    fun open() {
        thread(name = "host-tcp") { try { val s = tcp.accept(); onSocket(s) } catch (_: Exception) {}; close() }
        thread(name = "host-udp") {
            val p = DatagramPacket(ByteArray(64), 64)
            try {
                while (true) {
                    p.length = 64; udp.receive(p)
                    if (String(p.data, 0, p.length) != ASK) continue
                    val a = (ANSWER + name).toByteArray()
                    try { udp.send(DatagramPacket(a, a.size, p.socketAddress)) } catch (_: java.io.IOException) {}
                }
            } catch (_: Exception) {}
        }
    }
    override fun close() { try { tcp.close() } catch (_: Exception) {}; udp.close() }
}

data class Found(val address: InetAddress, val name: String, val route: Route)

/** A way out of this phone. Wi-Fi without internet is not the default network, so it has to be picked on purpose. */
interface Route {
    fun prepare(s: DatagramSocket) {}
    fun socket(): Socket = Socket()
    fun targets(): List<InetAddress>
    object Default : Route {
        override fun targets(): List<InetAddress> = try {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) { emptyList() }
    }
}

class Finder(private val routes: () -> List<Route>, private val onFound: (Found) -> Unit) : Closeable {
    private val done = AtomicBoolean()
    fun open() = thread(name = "finder") {
        while (!done.get()) {
            for (r in routes()) try {
                DatagramSocket().use { s ->
                    r.prepare(s); s.broadcast = true; s.soTimeout = 350
                    val q = ASK.toByteArray()
                    for (t in r.targets()) try { s.send(DatagramPacket(q, q.size, t, UDP_PORT)) } catch (_: Exception) {}
                    val p = DatagramPacket(ByteArray(200), 200)
                    while (!done.get()) {
                        p.length = 200; s.receive(p)
                        val a = String(p.data, 0, p.length)
                        if (a.startsWith(ANSWER) && !done.get()) onFound(Found(p.address, cleanName(a.substring(ANSWER.length)), r))
                    }
                }
            } catch (_: Exception) {}
            Thread.sleep(250)
        }
    }
    override fun close() = done.set(true)
}

/** Blocking. Tries each route in turn. */
fun dial(address: InetAddress, routes: List<Route>): Socket {
    var last: Exception? = null
    for (r in routes) {
        val s = r.socket()
        try { s.connect(InetSocketAddress(address, TCP_PORT), 3000); return s } catch (e: Exception) { last = e; try { s.close() } catch (_: Exception) {} }
    }
    throw last ?: java.io.IOException("no network")
}
