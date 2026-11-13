package com.nyamnyam.core.network.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class NutritionChatReaderTest {
    private val citation =
        """
        {"evidenceId":"ev","documentId":"doc","version":"v1",
        "title":"자료","sourceUrl":"https://example.org","quote":"원문"}
        """.trimIndent().replace("\n", "")

    private fun answer(
        seq: Int = 1,
        id: String = "id",
    ) = "event: answer\ndata: {\"messageId\":\"$id\",\"seq\":$seq,\"text\":\"검증한 설명\",\"citations\":[$citation]}\n\n"

    private fun done(count: Int = 1) =
        "event: done\ndata: {\"messageId\":\"id\",\"status\":\"answered\",\"claimCount\":$count,\"clarification\":\"\",\"pipelineVersion\":\"v1\"}\n\n"

    private fun reader(value: String) = NutritionChatReader(ByteArrayInputStream(value.toByteArray()))

    @Test fun koreanByteBoundariesAndTerminal() {
        val bytes = (answer() + done()).toByteArray()
        val fragmented =
            object : InputStream() {
                var pos = 0

                override fun read(): Int = if (pos == bytes.size) -1 else bytes[pos++].toInt() and 255
            }
        val reader = NutritionChatReader(fragmented)
        assertEquals("검증한 설명", reader.next()!!.data.text)
        assertEquals("done", reader.next()!!.event)
        assertNull(reader.next())
    }

    @Test fun zeroAndMultipleCitations() {
        for (entries in listOf("", citation, "$citation,$citation,$citation")) {
            val r = reader(answer().replace("[$citation]", "[$entries]") + done())
            assertEquals("answer", r.next()!!.event)
            assertEquals("done", r.next()!!.event)
        }
        val four = List(4) { citation }.joinToString(",")
        assertThrows(IOException::class.java) { reader(answer().replace("[$citation]", "[$four]")).next() }
    }

    @Test fun clarificationAndError() {
        val insufficient =
            reader(
                "event: done\ndata: {\"messageId\":\"id\",\"status\":\"insufficient_evidence\",\"claimCount\":0,\"clarification\":\"먹은 양을 알려 주세요\",\"pipelineVersion\":\"v1\"}\n\n",
            )
        assertEquals("먹은 양을 알려 주세요", insufficient.next()!!.data.clarification)
        val error = reader("event: error\ndata: {\"messageId\":\"id\",\"code\":\"CHAT_TIMEOUT\",\"message\":\"시간 초과\",\"lastSeq\":0}\n\n")
        assertEquals("error", error.next()!!.event)
    }

    @Test fun sequenceIdentityEarlyEofAndTrailingDataFail() {
        for (raw in listOf(
            answer() + answer(),
            answer().replace("event: answer", "event: claim"),
            answer(2),
            answer() + answer(2, "other"),
            answer(),
            answer() + done(2),
            answer() + done() + done(),
        )) {
            val r = reader(raw)
            assertThrows(IOException::class.java) { while (r.next() != null) Unit }
        }
    }

    @Test fun unsupportedEventAndMalformedUtf8Fail() {
        assertThrows(IOException::class.java) { reader("event: surprise\ndata: {\"messageId\":\"id\"}\n\n").next() }
        assertThrows(IOException::class.java) { NutritionChatReader(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28, 10))).next() }
        assertThrows(IOException::class.java) { reader("data: " + "a".repeat(65_537) + "\n\n").next() }
    }
}
