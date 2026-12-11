package com.vasik96.compose.haierac.data

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.IOException

/** A message received on a subscribed topic. */
class MqttMessage(val topic: String, val payload: ByteArray)

class MqttException(message: String) : IOException(message)

/**
 * The few MQTT 3.1.1 packets needed to listen to AWS IoT: connect, subscribe, receive, keep alive.
 * QoS 0 subscriptions; QoS 1 messages are acknowledged anyway.
 */
internal object MqttCodec {
    const val CONNACK = 2
    const val PUBLISH = 3
    const val PUBACK = 4
    const val SUBACK = 9
    const val PINGRESP = 13

    fun connect(clientId: String, keepAliveSeconds: Int): ByteArray = packet(0x10) {
        writeString("MQTT")
        writeByte(4) // protocol level 3.1.1
        writeByte(0x02) // clean session
        writeShort(keepAliveSeconds)
        writeString(clientId)
    }

    fun subscribe(packetId: Int, topics: List<String>): ByteArray = packet(0x82) {
        writeShort(packetId)
        topics.forEach { writeString(it); writeByte(0) }
    }

    fun puback(packetId: Int): ByteArray = packet(0x40) { writeShort(packetId) }

    val pingreq: ByteArray = byteArrayOf(0xC0.toByte(), 0)

    /** One decoded packet: its type, the flags of the first byte, and the rest. */
    class Packet(val type: Int, val flags: Int, val body: ByteArray)

    /**
     * Takes every complete packet from the start of [buffer], leaving a partial one there
     * (a WebSocket frame may carry several packets or a part of one).
     */
    fun drain(buffer: Buffer): List<Packet> {
        val packets = mutableListOf<Packet>()
        while (true) {
            val peek = buffer.peek()
            if (peek.exhausted()) break
            val first = peek.readByte().toInt() and 0xFF
            var length = 0
            var multiplier = 1
            var headerSize = 1
            var complete = false
            while (!peek.exhausted()) {
                val digit = peek.readByte().toInt() and 0xFF
                headerSize++
                length += (digit and 0x7F) * multiplier
                if (digit and 0x80 == 0) { complete = true; break }
                multiplier *= 128
                if (headerSize > 5) throw MqttException("Malformed packet length")
            }
            if (!complete || buffer.size < headerSize + length) break
            buffer.skip(headerSize.toLong())
            packets += Packet(first shr 4, first and 0x0F, buffer.readByteArray(length.toLong()))
        }
        return packets
    }

    fun parsePublish(packet: Packet): Pair<MqttMessage, Int?> {
        val body = Buffer().write(packet.body)
        val topicLength = body.readShort().toInt() and 0xFFFF
        val topic = body.readUtf8(topicLength.toLong())
        val qos = (packet.flags shr 1) and 0x03
        val packetId = if (qos > 0) body.readShort().toInt() and 0xFFFF else null
        return MqttMessage(topic, body.readByteArray()) to packetId
    }

    private fun packet(header: Int, write: Buffer.() -> Unit): ByteArray {
        val body = Buffer().apply(write)
        val out = Buffer().writeByte(header)
        var remaining = body.size
        do {
            var digit = (remaining % 128).toInt()
            remaining /= 128
            if (remaining > 0) digit = digit or 0x80
            out.writeByte(digit)
        } while (remaining > 0)
        out.writeAll(body)
        return out.readByteArray()
    }

    private fun Buffer.writeString(value: String) {
        val bytes = value.encodeToByteArray()
        writeShort(bytes.size)
        write(bytes)
    }
}

/**
 * Connects to an MQTT broker over a WebSocket, subscribes to [topics] and emits the messages.
 * The flow ends with an exception when the connection drops; collect it again to reconnect.
 * Cancelling the collector closes the connection.
 */
fun mqttMessages(
    client: OkHttpClient,
    url: String,
    headers: Map<String, String>,
    clientId: String,
    topics: List<String>,
    keepAliveSeconds: Int = 30,
    onSubscribed: () -> Unit = {},
): Flow<MqttMessage> = callbackFlow {
    val request = Request.Builder().url(url).apply {
        header("Sec-WebSocket-Protocol", "mqtt")
        headers.forEach { (name, value) -> header(name, value) }
    }.build()
    val buffer = Buffer()

    val socket = client.newWebSocket(request, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(MqttCodec.connect(clientId, keepAliveSeconds).toByteString())
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            try {
                buffer.write(bytes)
                for (packet in MqttCodec.drain(buffer)) {
                    when (packet.type) {
                        MqttCodec.CONNACK -> {
                            val code = packet.body.getOrNull(1)?.toInt() ?: -1
                            if (code != 0) throw MqttException("Connection refused (code $code)")
                            webSocket.send(MqttCodec.subscribe(1, topics).toByteString())
                        }
                        MqttCodec.SUBACK -> {
                            // Return codes follow the packet id; 0x80 means the broker refused the topic.
                            val refused = packet.body.drop(2).count { it == 0x80.toByte() }
                            if (refused == topics.size) throw MqttException("Subscription refused")
                            onSubscribed()
                        }
                        MqttCodec.PUBLISH -> {
                            val (message, packetId) = MqttCodec.parsePublish(packet)
                            if (packetId != null) webSocket.send(MqttCodec.puback(packetId).toByteString())
                            trySend(message)
                        }
                    }
                }
            } catch (e: Exception) {
                webSocket.cancel()
                close(e)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            close(MqttException("Closed by the broker ($code $reason)"))
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            close(MqttException("Connection failed: ${response?.code ?: t.message}"))
        }
    })

    val keepAlive = launch {
        while (true) {
            delay(keepAliveSeconds * 1000L)
            socket.send(MqttCodec.pingreq.toByteString())
        }
    }

    awaitClose {
        keepAlive.cancel()
        socket.close(1000, null)
    }
}
