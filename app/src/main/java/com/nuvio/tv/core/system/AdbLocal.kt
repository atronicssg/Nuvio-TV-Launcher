package com.nuvio.tv.core.system

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.math.BigInteger
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * Talks to this device's own network-debugging port (127.0.0.1:5555) so the app can run a shell
 * command, such as `dumpsys meminfo`, with shell rights and without a PC. The TV shows "Allow
 * network debugging?" the first time; choose "Always allow".
 *
 * Adapted from AdbLocal.java in KC900/vesper-home (MIT licence, (c) its authors): the wire
 * protocol and key format are theirs, ported to Kotlin with a different key label.
 */
object AdbLocal {
    private const val CNXN = 0x4e584e43
    private const val AUTH = 0x48545541
    private const val OPEN = 0x4e45504f
    private const val OKAY = 0x59414b4f
    private const val CLSE = 0x45534c43
    private const val WRTE = 0x45545257
    private val SHA1_PREFIX = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    )

    enum class State { IDLE, WAITING, OK, OFF, DENIED }

    /** Result of the last attempt, for the panel's message. */
    @Volatile
    var state: State = State.IDLE
        private set

    /** Runs [command] in the shell; null when the port is closed, access was refused or it timed out. */
    @Synchronized
    fun exec(context: Context, command: String): String? {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress("127.0.0.1", 5555), 1500)
            socket.soTimeout = 10_000
            val input = DataInputStream(socket.getInputStream())
            val out = socket.getOutputStream()
            val keys = keyPair(context)
            send(out, CNXN, 0x01000001, 256 * 1024, "host::\u0000".toByteArray(Charsets.US_ASCII))
            var sentSignature = false
            var sentKey = false
            while (true) {
                val m = read(input)
                if (m.cmd == CNXN) break
                if (m.cmd != AUTH || m.arg0 != 1) continue
                if (!sentSignature) {
                    val sig = Signature.getInstance("NONEwithRSA")
                    sig.initSign(keys.private)
                    sig.update(SHA1_PREFIX)
                    sig.update(m.data)
                    send(out, AUTH, 2, 0, sig.sign())
                    sentSignature = true
                } else if (!sentKey) {
                    state = State.WAITING
                    send(out, AUTH, 3, 0, (publicKey(keys.public as RSAPublicKey) + " nuvio@at\u0000").toByteArray(Charsets.US_ASCII))
                    sentKey = true
                    socket.soTimeout = 60_000 // waiting for "Always allow" on screen
                } else {
                    state = State.DENIED
                    return null
                }
            }
            socket.soTimeout = 60_000
            send(out, OPEN, 1, 0, "shell:$command\u0000".toByteArray(Charsets.UTF_8))
            val buffer = ByteArrayOutputStream()
            var remote = 0
            while (true) {
                val m = read(input)
                when (m.cmd) {
                    OKAY -> remote = m.arg0
                    WRTE -> {
                        buffer.write(m.data)
                        send(out, OKAY, 1, m.arg0, ByteArray(0))
                    }
                    CLSE -> {
                        send(out, CLSE, 1, remote, ByteArray(0))
                        state = State.OK
                        return buffer.toString("UTF-8")
                    }
                }
            }
        } catch (_: ConnectException) {
            state = State.OFF
            return null
        } catch (_: Throwable) {
            if (state != State.WAITING) state = State.OFF
            return null
        } finally {
            runCatching { socket.close() }
        }
    }

    private class Msg(val cmd: Int, val arg0: Int, val data: ByteArray)

    private fun send(out: java.io.OutputStream, cmd: Int, a0: Int, a1: Int, data: ByteArray) {
        val b = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0
        for (x in data) sum += x.toInt() and 0xff
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(data.size).putInt(sum).putInt(cmd.inv()).put(data)
        out.write(b.array())
        out.flush()
    }

    private fun read(input: DataInputStream): Msg {
        val h = ByteArray(24)
        input.readFully(h)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = b.int
        val arg0 = b.int
        b.int // arg1
        val len = b.int
        require(len in 0..(1 shl 20)) { "bad length" }
        val data = ByteArray(len)
        input.readFully(data)
        return Msg(cmd, arg0, data)
    }

    private fun keyPair(context: Context): KeyPair {
        val pri = File(context.filesDir, "adbkey")
        val pub = File(context.filesDir, "adbkey.pub")
        val factory = KeyFactory.getInstance("RSA")
        if (pri.exists() && pub.exists()) {
            return KeyPair(
                factory.generatePublic(X509EncodedKeySpec(pub.readBytes())),
                factory.generatePrivate(PKCS8EncodedKeySpec(pri.readBytes()))
            )
        }
        val generator = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val pair = generator.generateKeyPair()
        pri.writeBytes(pair.private.encoded)
        pub.writeBytes(pair.public.encoded)
        return pair
    }

    /** Android's adb public key format: words, n0inv, modulus (LE), rr (LE), exponent; base64. */
    private fun publicKey(key: RSAPublicKey): String {
        val n = key.modulus
        val words = 64
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = n.mod(r32).modInverse(r32).negate().mod(r32)
        val rr = BigInteger.ONE.shiftLeft(words * 32 * 2).mod(n)
        val b = ByteBuffer.allocate(4 + 4 + words * 4 + words * 4 + 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(words).putInt(n0inv.toInt())
        putLittleEndian(b, n, words)
        putLittleEndian(b, rr, words)
        b.putInt(key.publicExponent.toInt())
        return Base64.encodeToString(b.array(), Base64.NO_WRAP)
    }

    private fun putLittleEndian(b: ByteBuffer, v: BigInteger, words: Int) {
        val mask = BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE)
        for (i in 0 until words) b.putInt(v.shiftRight(i * 32).and(mask).toInt())
    }
}
