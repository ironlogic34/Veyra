package com.ironlogic.veyra.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Saves the sound of a video as its own file. The audio is copied as it is (no re-encoding), so
 * it is quick and loses nothing. Call it off the main thread.
 */
object AudioExtractor {
    /** [where] says where the file ended up; [problem] is set instead when it could not be made. */
    class Result(val where: String? = null, val problem: String? = null)

    /** How one kind of audio is stored. [muxer] null = the frames are written one after another. */
    private class Target(val extension: String, val mime: String, val muxer: Int?)

    private fun targetFor(mime: String): Target? = when (mime) {
        "audio/mp4a-latm", "audio/3gpp", "audio/amr-wb" ->
            Target("m4a", "audio/mp4", MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        "audio/mpeg" -> Target("mp3", "audio/mpeg", null)
        "audio/vorbis" -> Target("webm", "audio/webm", MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
        "audio/opus" -> if (Build.VERSION.SDK_INT >= 29) {
            Target("ogg", "audio/ogg", MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
        } else {
            null
        }
        else -> null
    }

    fun extract(context: Context, source: Uri, title: String, onProgress: (Int) -> Unit): Result {
        val extractor = MediaExtractor()
        var temp: File? = null
        try {
            extractor.setDataSource(context, source, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    format = candidate
                    break
                }
            }
            val audio = format ?: return Result(problem = "This video has no sound")
            val mime = audio.getString(MediaFormat.KEY_MIME).orEmpty()
            val target = targetFor(mime)
                ?: return Result(problem = "This kind of audio (${mime.removePrefix("audio/")}) cannot be copied out yet")
            extractor.selectTrack(track)

            val file = File.createTempFile("extract", ".${target.extension}", context.cacheDir)
            temp = file
            copy(extractor, audio, target, file, onProgress)
            if (file.length() == 0L) return Result(problem = "No sound could be read from this video")
            return publish(context, file, safeName(title), target)
        } catch (e: Exception) {
            return Result(problem = "Could not save the audio: ${e.localizedMessage ?: e.javaClass.simpleName}")
        } finally {
            extractor.release()
            temp?.delete()
        }
    }

    private fun copy(
        extractor: MediaExtractor,
        format: MediaFormat,
        target: Target,
        file: File,
        onProgress: (Int) -> Unit,
    ) {
        val wanted = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        } else {
            0
        }
        val buffer = ByteBuffer.allocate(maxOf(wanted, 1 shl 20))
        val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        var reported = -1

        fun report() {
            if (duration <= 0L) return
            val percent = (extractor.sampleTime * 100 / duration).toInt().coerceIn(0, 100)
            if (percent != reported) {
                reported = percent
                onProgress(percent)
            }
        }

        val kind = target.muxer
        if (kind == null) {
            FileOutputStream(file).use { out ->
                val bytes = ByteArray(buffer.capacity())
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    buffer.position(0)
                    buffer.limit(size)
                    buffer.get(bytes, 0, size)
                    out.write(bytes, 0, size)
                    report()
                    extractor.advance()
                }
            }
            return
        }

        val muxer = MediaMuxer(file.absolutePath, kind)
        var started = false
        try {
            val out = muxer.addTrack(format)
            muxer.start()
            started = true
            val info = MediaCodec.BufferInfo()
            var first = -1L
            var last = 0L
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val time = extractor.sampleTime
                if (first < 0L) first = time
                last = maxOf(last, time - first)
                val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, last, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(out, buffer, info)
                report()
                extractor.advance()
            }
        } finally {
            if (started) runCatching { muxer.stop() }
            muxer.release()
        }
    }

    /** Moves the finished file somewhere music apps (and the Music tab) can see it. */
    private fun publish(context: Context, file: File, name: String, target: Target): Result {
        val fileName = "$name.${target.extension}"
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, target.mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Veyra")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return Result(problem = "Could not create the audio file")
            try {
                val out = resolver.openOutputStream(uri) ?: error("no output")
                out.use { stream -> file.inputStream().use { it.copyTo(stream) } }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return Result(where = "Music/Veyra/$fileName")
        }
        // Android 8 and 9: writing to the shared Music folder needs an extra permission, so the
        // file stays in Veyra's own folder.
        val folder = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        file.copyTo(File(folder, fileName), overwrite = true)
        return Result(where = "Veyra's own music folder: $fileName")
    }

    private fun safeName(title: String): String =
        title.substringBeforeLast('.', title)
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .trim()
            .take(80)
            .ifEmpty { "Audio" }
}
