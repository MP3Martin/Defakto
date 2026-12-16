package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.remote.parseDriveErrorInfo

class DriveErrorParsingTest {

    @Test
    fun `detects disabled Drive API from details`() {
        val body = """
            {
              "error": {
                "code": 403,
                "message": "Google Drive API has not been used in project 123456789 before or it is disabled.",
                "status": "PERMISSION_DENIED",
                "details": [
                  { "@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "SERVICE_DISABLED" }
                ]
              }
            }
        """.trimIndent()
        val info = parseDriveErrorInfo(body)
        assertTrue(info.driveApiDisabled)
        assertEquals("SERVICE_DISABLED", info.reason)
        assertEquals("PERMISSION_DENIED", info.status)
        assertTrue(info.apiMessage!!.contains("Google Drive API"))
    }

    @Test
    fun `detects accessNotConfigured reason`() {
        val body = """{"error":{"code":403,"message":"Forbidden","errors":[{"reason":"accessNotConfigured"}]}}"""
        val info = parseDriveErrorInfo(body)
        assertTrue(info.driveApiDisabled)
        assertEquals("accessNotConfigured", info.reason)
    }

    @Test
    fun `detects disabled Drive API from message only`() {
        val body = """{"error":{"code":403,"message":"Google Drive API has not been used in project 999 before or it is disabled."}}"""
        val info = parseDriveErrorInfo(body)
        assertTrue(info.driveApiDisabled)
        assertEquals(null, info.reason)
    }

    @Test
    fun `parses unauthorized error`() {
        val body = """{"error":{"code":401,"message":"Request had invalid authentication credentials.","status":"UNAUTHENTICATED"}}"""
        val info = parseDriveErrorInfo(body)
        assertFalse(info.driveApiDisabled)
        assertEquals("Request had invalid authentication credentials.", info.apiMessage)
        assertEquals("UNAUTHENTICATED", info.status)
    }

    @Test
    fun `handles non json body safely`() {
        val info = parseDriveErrorInfo("<html>oops</html>")
        assertEquals(null, info.apiMessage)
        assertFalse(info.driveApiDisabled)
    }
}
