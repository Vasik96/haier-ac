package com.vasik96.compose.haierac.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class MqttTest {

    private fun publish(topic: String, payload: String, qos: Int = 0): ByteArray {
        val body = Buffer()
        val t = topic.encodeToByteArray()
        body.writeShort(t.size).write(t)
        if (qos > 0) body.writeShort(7)
        body.write(payload.encodeToByteArray())
        val out = Buffer().writeByte(0x30 or (qos shl 1))
        var remaining = body.size.toInt()
        do {
            var digit = remaining % 128
            remaining /= 128
            if (remaining > 0) digit = digit or 0x80
            out.writeByte(digit)
        } while (remaining > 0)
        return out.apply { writeAll(body) }.readByteArray()
    }

    @Test
    fun connectPacketIsMqtt311() {
        val bytes = MqttCodec.connect("u/m1", 30)
        val expected = byteArrayOf(
            0x10, 16, 0, 4, 'M'.code.toByte(), 'Q'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(),
            4, 0x02, 0, 30, 0, 4, 'u'.code.toByte(), '/'.code.toByte(), 'm'.code.toByte(), '1'.code.toByte(),
        )
        assertArrayEquals(expected, bytes)
    }

    @Test
    fun drainSplitsAndKeepsPartialPackets() {
        val packet = publish("a/b", "x".repeat(200)) // remaining length needs two bytes
        val buffer = Buffer().write(byteArrayOf(0x20, 2, 0, 0)).write(packet, 0, 50)
        val first = MqttCodec.drain(buffer)
        assertEquals(listOf(MqttCodec.CONNACK), first.map { it.type })
        buffer.write(packet, 50, packet.size - 50)
        val second = MqttCodec.drain(buffer)
        assertEquals(1, second.size)
        val (message, id) = MqttCodec.parsePublish(second.single())
        assertEquals("a/b", message.topic)
        assertEquals(200, message.payload.size)
        assertEquals(null, id)
        assertEquals(0L, buffer.size)
    }

    @Test
    fun qos1PublishHasPacketId() {
        val packet = MqttCodec.drain(Buffer().write(publish("t", "{}", qos = 1))).single()
        assertEquals(7, MqttCodec.parsePublish(packet).second)
    }

    @Test
    fun sessionConnectsSubscribesAndReceives() = runBlocking {
        val server = MockWebServer()
        server.start()
        val received = LinkedBlockingQueue<ByteArray>()
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val packet = bytes.toByteArray()
                    received.add(packet)
                    when (packet[0].toInt() and 0xF0) {
                        0x10 -> webSocket.send(byteArrayOf(0x20, 2, 0, 0).toByteString())
                        0x80 -> {
                            webSocket.send(byteArrayOf(0x90.toByte(), 3, 0, 1, 0).toByteString())
                            webSocket.send(publish("haier/things/aa/event/appliancestatus/update", """{"ok":1}""").toByteString())
                        }
                    }
                }

                override fun onOpen(webSocket: WebSocket, response: Response) = Unit

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }
            }).build(),
        )
        try {
            var subscribed = false
            val message = withTimeout(5_000) {
                mqttMessages(
                    client = OkHttpClient(),
                    url = server.url("/mqtt").toString(),
                    headers = mapOf("X-Amz-CustomAuthorizer-Name" to "candy-iot-authorizer", "token" to "idt"),
                    clientId = "user/mobile1",
                    topics = listOf("haier/things/aa/event/appliancestatus/update"),
                    onSubscribed = { subscribed = true },
                ).first()
            }
            assertEquals("haier/things/aa/event/appliancestatus/update", message.topic)
            assertEquals("""{"ok":1}""", message.payload.decodeToString())
            assertEquals(true, subscribed)

            val upgrade = server.takeRequest()
            assertEquals("candy-iot-authorizer", upgrade.headers["X-Amz-CustomAuthorizer-Name"])
            assertEquals("idt", upgrade.headers["token"])
            assertEquals("mqtt", upgrade.headers["Sec-WebSocket-Protocol"])
            val connect = received.poll(1, TimeUnit.SECONDS)!!
            assertEquals(0x10, connect[0].toInt())
            val subscribe = received.poll(1, TimeUnit.SECONDS)!!
            assertEquals(0x82, subscribe[0].toInt() and 0xFF)
        } finally {
            server.close()
        }
    }

    @Test
    fun statusParametersFromListOrMap() {
        val api = HonApi(mobileId = "m")
        assertEquals(
            mapOf("onOffStatus" to "1", "tempSel" to "22"),
            api.parseStatusParameters(
                """{"parameters":[{"parName":"onOffStatus","parNewVal":"1"},{"parName":"tempSel","parNewVal":"22"}]}""",
            ),
        )
        assertEquals(
            mapOf("machMode" to "4"),
            api.parseStatusParameters("""{"payload":{"parameters":{"machMode":{"parNewVal":"4"}}}}"""),
        )
        assertEquals(emptyMap<String, String>(), api.parseStatusParameters("not json"))
    }
}
