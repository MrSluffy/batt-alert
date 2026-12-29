/*
 * Copyright 2026 John Andrew Camu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.battalert.mrsluffy.data.remote.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {

    @Test fun `envelope round trips with type discriminator`() {
        val env = Envelope(
            messageId = "m1",
            sourceDeviceId = "A",
            destinationDeviceId = "B",
            sentAtMs = 5,
            body = BatteryEventBody("e1", "CHARGING_STARTED", 42, "CHARGING", "s1", null, 4, notify = true),
        )
        val text = Protocol.json.encodeToString(Envelope.serializer(), env)
        assertTrue(text.contains("\"type\":\"BATTERY_EVENT\""))
        assertEquals(env, Protocol.json.decodeFromString(Envelope.serializer(), text))
    }

    @Test fun `unknown fields from newer peers are ignored`() {
        val text = """{"type":"ACK","messageId":"m","result":"ACCEPTED","displayed":true,"future":1}"""
        val reply = Protocol.json.decodeFromString(Reply.serializer(), text)
        assertEquals(Ack("m", AckResult.ACCEPTED, displayed = true), reply)
    }

    @Test fun `frames round trip and EOF yields null`() {
        val out = ByteArrayOutputStream()
        FrameCodec.write(DataOutputStream(out), "hello")
        val input = DataInputStream(ByteArrayInputStream(out.toByteArray()))
        assertEquals("hello", FrameCodec.read(input))
        assertNull(FrameCodec.read(input))
    }

    @Test(expected = ProtocolException::class)
    fun `oversized frame length is rejected before allocation`() {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).writeInt(Int.MAX_VALUE)
        FrameCodec.read(DataInputStream(ByteArrayInputStream(out.toByteArray())))
    }
}
