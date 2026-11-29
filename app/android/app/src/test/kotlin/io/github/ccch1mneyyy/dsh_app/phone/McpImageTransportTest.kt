package io.github.ccch1mneyyy.dsh_app.phone

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class McpImageTransportTest {
    @Test fun screenImageSurvivesActualMcpJsonRpcEncodingByteForByte() {
        val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0, 127, 128.toByte(), 0xff.toByte(), 0xd9.toByte())
        val server = McpServer(emptyList(), { name, _, _ ->
            assertEquals("screen", name)
            ToolOutput("图片", image = jpeg, imageMime = "image/jpeg")
        })
        val reply = server.handle(Json.write(mapOf("jsonrpc" to "2.0", "id" to 14,
            "method" to "tools/call", "params" to mapOf("name" to "screen", "arguments" to mapOf("image" to true)))))!!
        val envelope = Json.parse(reply) as Map<*, *>
        assertEquals(14L, envelope["id"])
        val result = envelope["result"] as Map<*, *>
        assertEquals(false, result["isError"])
        val content = result["content"] as List<*>
        assertEquals(2, content.size)
        val image = content[1] as Map<*, *>
        assertEquals("image", image["type"])
        assertEquals("image/jpeg", image["mimeType"])
        assertArrayEquals(jpeg, Base64.getDecoder().decode(image["data"] as String))
        assertFalse((image["data"] as String).contains('\n'))
    }

    @Test fun rejectedCaptureProducesTextWithoutAnImageBlock() {
        val result = McpServer.toolResult(ToolOutput("截图拒绝"))
        assertEquals(1, (result["content"] as List<*>).size)
    }
}
