package com.aaroui.videodownloader

import java.io.File

/** Every engine job has a private, writable CWD and private temporary files. */
object EngineWorkspace {
    fun temp(directory: File) = File(directory, ".tmp")
    fun home(directory: File) = File(directory, ".home")

    fun configure(builder: ProcessBuilder, directory: File): ProcessBuilder {
        val root = directory.absoluteFile
        for (folder in listOf(root, temp(root), home(root))) {
            if ((!folder.isDirectory && !folder.mkdirs()) || !folder.canWrite())
                throw IllegalStateException("Unable to create engine working directory")
        }
        builder.directory(root)
        builder.environment().apply {
            this["TMPDIR"] = temp(root).absolutePath
            this["TMP"] = temp(root).absolutePath
            this["TEMP"] = temp(root).absolutePath
            this["HOME"] = home(root).absolutePath
            this["XDG_CACHE_HOME"] = temp(root).absolutePath
            this["XDG_CONFIG_HOME"] = home(root).absolutePath
        }
        return builder
    }
}
