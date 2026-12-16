package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.snapshotDatabase
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class DatabaseTest {

    @Test
    fun `snapshot produces readable valid sqlite copy while writes are active`() {
        Class.forName("org.sqlite.JDBC")
        val dir = Files.createTempDirectory("defakto-snapshot-test").toFile()
        try {
            val source = File(dir, "source.db")
            val dest = File(dir, "snapshot.db")
            DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    st.execute("PRAGMA journal_mode=WAL")
                    st.execute("CREATE TABLE entries (id INTEGER PRIMARY KEY, value TEXT NOT NULL)")
                    st.execute("INSERT INTO entries (value) VALUES ('initial')")
                }
            }
            val stop = AtomicBoolean(false)
            val writerStarted = CountDownLatch(1)
            val writerError = AtomicReference<Throwable?>(null)
            val writer = thread(name = "sqlite-writer") {
                try {
                    DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}").use { conn ->
                        conn.createStatement().use { st -> st.execute("PRAGMA busy_timeout=5000") }
                        writerStarted.countDown()
                        var i = 0
                        while (!stop.get()) {
                            conn.autoCommit = false
                            conn.prepareStatement("INSERT INTO entries (value) VALUES (?)").use { ps ->
                                ps.setString(1, "row-${i++}")
                                ps.executeUpdate()
                            }
                            conn.commit()
                            conn.autoCommit = true
                            Thread.sleep(2)
                        }
                    }
                } catch (t: Throwable) {
                    writerError.set(t)
                    writerStarted.countDown()
                }
            }
            assertTrue(writerStarted.await(5, TimeUnit.SECONDS))
            Thread.sleep(40)

            val snapshot = snapshotDatabase(
                dest = dest,
                execVacuumInto = { sql ->
                    DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}").use { conn ->
                        conn.createStatement().use { st ->
                            st.execute("PRAGMA busy_timeout=5000")
                            st.execute(sql)
                        }
                    }
                },
                runFallback = { block -> block() },
                sourceFile = { source },
            )
            stop.set(true)
            writer.join(5_000)
            assertNull(writerError.get())
            assertTrue(snapshot.exists())
            assertTrue(snapshot.length() > 0L)

            DriverManager.getConnection("jdbc:sqlite:${snapshot.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    st.executeQuery("PRAGMA integrity_check").use { rs ->
                        assertTrue(rs.next())
                        assertEquals("ok", rs.getString(1))
                    }
                    st.executeQuery("SELECT COUNT(*) FROM entries").use { rs ->
                        assertTrue(rs.next())
                        assertTrue(rs.getInt(1) >= 1)
                    }
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `snapshot deletes existing destination and falls back when vacuum into is unsupported`() {
        Class.forName("org.sqlite.JDBC")
        val dir = Files.createTempDirectory("defakto-snapshot-fallback").toFile()
        try {
            val source = File(dir, "source.db")
            val dest = File(dir, "snapshot.db")
            DriverManager.getConnection("jdbc:sqlite:${source.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    st.execute("CREATE TABLE entries (id INTEGER PRIMARY KEY, value TEXT NOT NULL)")
                    st.execute("INSERT INTO entries (value) VALUES ('fallback')")
                }
            }
            dest.writeText("stale junk")
            snapshotDatabase(
                dest = dest,
                execVacuumInto = { throw UnsupportedOperationException("VACUUM INTO unsupported") },
                runFallback = { block -> block() },
                sourceFile = { source },
            )
            assertTrue(dest.exists())
            assertTrue(dest.length() > 0L)
            DriverManager.getConnection("jdbc:sqlite:${dest.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    st.executeQuery("PRAGMA integrity_check").use { rs ->
                        assertTrue(rs.next())
                        assertEquals("ok", rs.getString(1))
                    }
                    st.executeQuery("SELECT value FROM entries").use { rs ->
                        assertTrue(rs.next())
                        assertEquals("fallback", rs.getString(1))
                    }
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
