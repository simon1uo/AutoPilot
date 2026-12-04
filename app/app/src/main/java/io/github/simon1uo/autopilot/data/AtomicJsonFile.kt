package io.github.simon1uo.autopilot.data

import java.io.File
import java.io.IOException

internal fun File.replaceText(text: String) {
    val temporary = File.createTempFile(name, ".tmp", parentFile)
    try {
        temporary.outputStream().use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        if (!temporary.renameTo(this)) throw IOException("Could not replace $name")
    } finally {
        temporary.delete()
    }
}
