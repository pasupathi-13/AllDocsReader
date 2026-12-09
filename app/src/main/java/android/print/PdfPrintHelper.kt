package android.print

import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Android Print Framework Bridge.
 * Placed in package `android.print` to access package-private constructors
 * of PrintDocumentAdapter.LayoutResultCallback and WriteResultCallback.
 * Catches Throwable so any ART ClassLoader verification error safely triggers fallback.
 */
object PdfPrintHelper {

    interface Callback {
        fun onSuccess()
        fun onFailure()
    }

    fun printAdapterToFile(
        adapter: PrintDocumentAdapter,
        attributes: PrintAttributes,
        outputFile: File,
        callback: Callback
    ) {
        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) {
                outputFile.delete()
            }
            outputFile.createNewFile()

            adapter.onLayout(
                null,
                attributes,
                CancellationSignal(),
                object : PrintDocumentAdapter.LayoutResultCallback() {
                    override fun onLayoutFinished(info: PrintDocumentInfo?, changed: Boolean) {
                        try {
                            val pfd = ParcelFileDescriptor.open(
                                outputFile,
                                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
                            )
                            adapter.onWrite(
                                arrayOf(PageRange.ALL_PAGES),
                                pfd,
                                CancellationSignal(),
                                object : PrintDocumentAdapter.WriteResultCallback() {
                                    override fun onWriteFinished(pages: Array<out PageRange>?) {
                                        try { pfd.close() } catch (_: Throwable) {}
                                        if (outputFile.exists() && outputFile.length() > 0) {
                                            callback.onSuccess()
                                        } else {
                                            callback.onFailure()
                                        }
                                    }

                                    override fun onWriteFailed(error: CharSequence?) {
                                        try { pfd.close() } catch (_: Throwable) {}
                                        callback.onFailure()
                                    }

                                    override fun onWriteCancelled() {
                                        try { pfd.close() } catch (_: Throwable) {}
                                        callback.onFailure()
                                    }
                                }
                            )
                        } catch (t: Throwable) {
                            t.printStackTrace()
                            callback.onFailure()
                        }
                    }

                    override fun onLayoutFailed(error: CharSequence?) {
                        callback.onFailure()
                    }

                    override fun onLayoutCancelled() {
                        callback.onFailure()
                    }
                },
                null
            )
        } catch (t: Throwable) {
            t.printStackTrace()
            callback.onFailure()
        }
    }
}
