package com.nyamnyam.core.network.chat

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.PersonalChatEvent
import kotlinx.serialization.decodeFromString
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Bounded SSE framing and terminal validation, independent of sockets and Compose. */
internal class NutritionChatReader(
    private val input: InputStream,
) {
    private var messageId: String? = null
    private var count = 0
    private var terminal = false

    fun next(): NutritionChatFrame? {
        if (terminal) return null
        val frame = readFrame() ?: throw IOException("chat ended before terminal")
        val data = frame.data
        checkFrame(data.messageId.isNotBlank() && data.messageId.length <= 64)
        if (messageId == null) messageId = data.messageId
        checkFrame(data.messageId == messageId)
        when (frame.event) {
            "answer" -> {
                val citations = data.citations ?: throw IOException("missing citations")
                checkFrame(count == 0 && data.seq == 1 && !data.text.isNullOrBlank() && citations.size <= 3)
                checkFrame(
                    citations.all {
                        it.evidenceId.isNotBlank() &&
                            it.documentId.isNotBlank() &&
                            it.version.isNotBlank() &&
                            it.title.isNotBlank() &&
                            it.quote.isNotBlank() &&
                            it.sourceUrl.isNotBlank()
                    },
                )
                count++
            }
            "done" -> {
                checkFrame(data.claimCount == count && !data.pipelineVersion.isNullOrBlank())
                when (data.status?.value) {
                    "answered" -> checkFrame(count > 0 && data.clarification == "")
                    "insufficient_evidence", "out_of_scope" -> checkFrame(count == 0 && !data.clarification.isNullOrBlank())
                    else -> throw IOException("invalid chat status")
                }
                finish()
            }
            "error" -> {
                checkFrame(data.lastSeq == count && !data.code.isNullOrBlank() && !data.message.isNullOrBlank())
                finish()
            }
            else -> throw IOException("unsupported chat event")
        }
        return frame
    }

    private fun finish() {
        // A terminal event does not count as success until the response actually ends.
        checkFrame(readFrame() == null)
        terminal = true
    }

    private fun readFrame(): NutritionChatFrame? {
        var event: String? = null
        val parts = mutableListOf<String>()
        var size = 0
        while (true) {
            val line =
                line() ?: run {
                    checkFrame(event == null && parts.isEmpty())
                    return null
                }
            size += line.length
            checkFrame(size <= 262_144)
            when {
                line.isEmpty() -> {
                    if (event == null && parts.isEmpty()) continue
                    checkFrame(event != null && parts.isNotEmpty())
                    return NutritionChatFrame(
                        requireNotNull(event),
                        NetworkJson.decodeFromString<PersonalChatEvent>(parts.joinToString("\n")),
                    )
                }
                line.startsWith(":") -> Unit
                line.startsWith("event:") -> {
                    checkFrame(event == null)
                    event = line.substring(6).removePrefix(" ")
                }
                line.startsWith("data:") -> parts.add(line.substring(5).removePrefix(" "))
                else -> throw IOException("unexpected chat field")
            }
        }
    }

    private fun line(): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value == -1) {
                checkFrame(bytes.size() == 0)
                return null
            }
            if (value == 10) break
            bytes.write(value)
            checkFrame(bytes.size() <= 65_536)
        }
        return Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes.toByteArray()))
            .toString()
            .removeSuffix("\r")
    }

    private fun checkFrame(value: Boolean) {
        if (!value) throw IOException("invalid chat stream")
    }
}
