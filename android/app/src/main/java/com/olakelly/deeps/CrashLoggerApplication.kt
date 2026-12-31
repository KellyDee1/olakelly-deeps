
package com.olakelly.deeps

import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.PrintWriter
import java.io.StringWriter

class CrashLoggerApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "olakelly-crash-log.txt")
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(
                            MediaStore.MediaColumns.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS
                        )
                    }
                }

                val uri = contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    values
                )

                uri?.let {
                    contentResolver.openOutputStream(it)?.use { stream ->
                        stream.write(writer.toString().toByteArray())
                    }
                }
            } catch (_: Exception) {
            }

            previousHandler?.uncaughtException(thread, error)
        }
    }
}
