package io.github.eliaxzen.cofre.vault

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Atomic file (same semantics as androidx AtomicFile, but pure java.nio so JVM tests run): temp + fsync + rename. */
class VaultStore(
    dir: File,
    name: String = "vault.cofre",
) {
    private val file = File(dir, name)
    private val tmp = File(dir, "$name.tmp")

    fun exists(): Boolean = file.isFile

    fun read(): ByteArray = file.readBytes()

    fun write(bytes: ByteArray) {
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            if (tmp.isFile) tmp.delete()
            throw e
        }
    }

    fun delete() {
        file.delete()
        tmp.delete()
    }
}
