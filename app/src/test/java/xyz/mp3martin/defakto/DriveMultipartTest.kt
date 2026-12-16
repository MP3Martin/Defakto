package xyz.mp3martin.defakto

import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.remote.DriveClient

class DriveMultipartTest {

    private val client = DriveClient(tokenProvider = { "test-token" })

    @Test
    fun `upload request uses upload endpoint and multipart related content type`() {
        val metadata = """{"name":"defakto.db","parents":["root-id"]}"""
        val bytes = "SQLITE-BYTES".toByteArray()
        val request = client.buildUploadRequest(
            token = "test-token",
            fileId = null,
            metadataJson = metadata,
            mimeType = "application/x-sqlite3",
            bytes = bytes,
        )
        assertEquals("POST", request.method)
        assertEquals("www.googleapis.com", request.url.host)
        assertEquals("/upload/drive/v3/files", request.url.encodedPath)
        assertEquals("multipart", request.url.queryParameter("uploadType"))
        val fields = request.url.queryParameter("fields").orEmpty()
        assertTrue(fields.contains("md5Checksum"))
        assertTrue(fields.contains("appProperties"))
        assertNull(request.header("Content-Type"))

        val contentType = request.body?.contentType()
        assertNotNull(contentType)
        assertEquals("multipart", contentType!!.type)
        assertEquals("related", contentType.subtype)
        assertTrue(contentType.toString().startsWith("multipart/related; boundary="))
        val boundary = contentType.parameter("boundary")
        assertNotNull(boundary)

        val buffer = Buffer()
        request.body!!.writeTo(buffer)
        val body = buffer.readUtf8()
        assertTrue(body.contains("--$boundary\r\n"))
        assertTrue(body.contains("Content-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\n"))
        assertTrue(body.contains("Content-Type: application/x-sqlite3\r\n\r\nSQLITE-BYTES\r\n--$boundary--\r\n"))
    }

    @Test
    fun `update request uses upload patch endpoint with valid multipart boundary`() {
        val metadata = """{"name":"20260001.pdf","mimeType":"application/pdf"}"""
        val request = client.buildUploadRequest(
            token = "test-token",
            fileId = "pdf-file-1",
            metadataJson = metadata,
            mimeType = "application/pdf",
            bytes = byteArrayOf(1, 2, 3),
        )
        assertEquals("PATCH", request.method)
        assertEquals("/upload/drive/v3/files/pdf-file-1", request.url.encodedPath)
        assertEquals("multipart", request.url.queryParameter("uploadType"))
        assertNull(request.header("Content-Type"))
        val contentType = request.body!!.contentType()!!
        assertEquals("multipart/related; boundary=${contentType.parameter("boundary")}", contentType.toString())
        val boundary = contentType.parameter("boundary")!!
        val buffer = Buffer()
        request.body!!.writeTo(buffer)
        val raw = buffer.readByteArray()
        val prefix = "--$boundary\r\n".toByteArray()
        assertTrue(raw.copyOfRange(0, prefix.size).contentEquals(prefix))
        val suffix = "\r\n--$boundary--\r\n".toByteArray()
        assertTrue(raw.copyOfRange(raw.size - suffix.size, raw.size).contentEquals(suffix))
    }
}
