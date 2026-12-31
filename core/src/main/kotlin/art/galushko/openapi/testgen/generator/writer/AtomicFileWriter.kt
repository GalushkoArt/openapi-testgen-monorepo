package art.galushko.openapi.testgen.generator.writer

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Writes files atomically: content is first written to a temporary sibling file which is then
 * moved into place with [StandardCopyOption.ATOMIC_MOVE], so readers never observe partially
 * written output. Write failures propagate to the caller; the temporary file is always cleaned up.
 */
public object AtomicFileWriter {
    private val instanceToken: String = java.lang.Long.toUnsignedString(
        UUID.randomUUID().mostSignificantBits,
        Character.MAX_RADIX,
    )
    private val tempCounter = AtomicLong(0L)

    /**
     * Writes to [outFile] by invoking [writeContent] against an exclusively reserved temporary sibling
     * file and atomically moving the result into place. Missing parent directories are created.
     *
     * @param outFile target file; must have a parent directory
     * @param writeContent callback that writes the content to the provided temporary file
     * @throws IllegalArgumentException if [outFile] has no parent directory
     * @throws java.io.IOException if writing or moving fails
     */
    public fun write(outFile: File, writeContent: (File) -> Unit) {
        val parentDir = requireNotNull(outFile.parentFile) {
            "Output file must have a parent directory: $outFile"
        }
        if (!parentDir.exists()) {
            parentDir.mkdirs()
        }
        val tmpPath = reserveTempFile(parentDir.toPath())
        var moved = false
        try {
            writeContent(tmpPath.toFile())
            Files.move(
                tmpPath,
                outFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            moved = true
        } finally {
            if (!moved) {
                runCatching { Files.deleteIfExists(tmpPath) }
            }
        }
    }

    private fun reserveTempFile(parentDir: Path): Path {
        while (true) {
            val candidate = parentDir.resolve(".tg-$instanceToken-${tempCounter.incrementAndGet()}.tmp")
            try {
                return Files.createFile(candidate)
            } catch (_: FileAlreadyExistsException) {
                // Retry with the next sequence number if a sibling already exists
            }
        }
    }
}
