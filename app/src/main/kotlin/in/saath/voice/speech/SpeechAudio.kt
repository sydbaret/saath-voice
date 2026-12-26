package `in`.saath.voice.speech

import android.content.Context
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** One private directory and explicit ownership from creation through upload/playback. */
object SpeechAudio {
    private const val DIRECTORY = "speech"
    private const val MAX_SWEEP = 256
    private val fileName = Regex("""saath_(input|tts|bulbul)_\d+\.wav""")
    // Use the same lock in JVM static methods and the instance cleanup routine.
    private val active = mutableSetOf<File>()

    @JvmStatic
    fun create(context: Context, prefix: String): File = synchronized(active) {
        require(prefix == "saath_input_" || prefix == "saath_tts_" || prefix == "saath_bulbul_")
        val directory = File(context.cacheDir, DIRECTORY)
        if (!directory.isDirectory && !directory.mkdir()) throw IOException("Cannot create speech cache")
        if (Files.isSymbolicLink(directory.toPath())) throw IOException("Invalid speech cache")
        File.createTempFile(prefix, ".wav", directory).also(active::add)
    }

    @JvmStatic
    fun owns(context: Context, file: File): Boolean = synchronized(active) {
        file.parentFile == File(context.cacheDir, DIRECTORY) && file in active &&
            Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)
    }

    @JvmStatic
    fun delete(context: Context, file: File) {
        if (file.parentFile == File(context.cacheDir, DIRECTORY)) discard(file)
    }

    /** A failed deletion relinquishes ownership and remains eligible for the next sweep. */
    @JvmStatic
    fun discard(file: File): Unit = synchronized(active) {
        if (active.remove(file) && !file.delete() && file.exists()) {
            android.util.Log.w("SpeechAudio", "Temporary audio cleanup deferred until startup")
        }
    }

    /** Run on IO at startup. Include legacy cache-root names, but never follow links or delete other assets. */
    fun cleanup(context: Context) {
        val cache = context.cacheDir
        for (directory in listOf(File(cache, DIRECTORY), cache)) {
            if (!Files.isDirectory(directory.toPath(), NOFOLLOW_LINKS)) continue
            try {
                Files.newDirectoryStream(directory.toPath()).use { files ->
                    for (path in files.asSequence().take(MAX_SWEEP)) {
                        if (!fileName.matches(path.fileName.toString())) continue
                        synchronized(active) {
                            if (path.toFile() !in active && Files.isRegularFile(path, NOFOLLOW_LINKS)) {
                                Files.deleteIfExists(path)
                            }
                        }
                    }
                }
            } catch (_: java.nio.file.DirectoryIteratorException) {
                // The directory changed during enumeration. Retry on next launch.
            } catch (_: IOException) {
                // Temporary storage may be unavailable. Try again at the next startup.
            }
        }
    }
}
