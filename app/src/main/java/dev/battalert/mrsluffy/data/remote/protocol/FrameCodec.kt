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

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

class ProtocolException(message: String) : IOException(message)

/** Length-prefixed frames with a hard size cap so a peer cannot make us allocate unbounded memory. */
object FrameCodec {
    /** @return the frame, or null on clean end-of-stream between frames. */
    fun read(input: DataInputStream, maxBytes: Int = Protocol.MAX_FRAME_BYTES): String? {
        val length = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }
        if (length <= 0 || length > maxBytes) throw ProtocolException("Invalid frame length $length")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return bytes.decodeToString()
    }

    fun write(output: DataOutputStream, frame: String, maxBytes: Int = Protocol.MAX_FRAME_BYTES) {
        val bytes = frame.encodeToByteArray()
        if (bytes.size > maxBytes) throw ProtocolException("Frame too large: ${bytes.size}")
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }
}
