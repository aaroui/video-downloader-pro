package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EngineWorkspaceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun writableIsolatedDirectories() {
        val job = File(folder.root, "download-job")
        val builder = EngineWorkspace.configure(ProcessBuilder("unused"), job)
        assertEquals(job.absoluteFile, builder.directory())
        assertTrue(job.isDirectory)
        assertTrue(EngineWorkspace.temp(job).canWrite())
        assertEquals(EngineWorkspace.temp(job).absolutePath, builder.environment()["TMPDIR"])
        assertEquals(EngineWorkspace.temp(job).absolutePath, builder.environment()["TMP"])
        assertEquals(EngineWorkspace.temp(job).absolutePath, builder.environment()["TEMP"])
        assertEquals(EngineWorkspace.home(job).absolutePath, builder.environment()["HOME"])
    }

    @Test fun realProcessCanWriteRelativeAndTemporaryFiles() {
        assumeTrue(File("/bin/sh").canExecute())
        val job = File(folder.root, "actual-job")
        val script = "printf test > relative.tmp; printf temp > \"\$TMPDIR/temp.tmp\""
        val builder = EngineWorkspace.configure(ProcessBuilder("/bin/sh", "-c", script), job)
        val result = builder.start()
        assertEquals(0, result.waitFor())
        assertEquals("test", File(job, "relative.tmp").readText())
        assertEquals("temp", File(EngineWorkspace.temp(job), "temp.tmp").readText())
    }
}
