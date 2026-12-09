package com.pa.pdfreader.engine.scanner

import android.app.Activity
import android.content.Context
import androidx.activity.result.IntentSenderRequest
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

class DocumentScannerEngine(private val activity: Activity) {

    private val scanner: GmsDocumentScanner

    init {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(50)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()

        scanner = GmsDocumentScanning.getClient(options)
    }

    /**
     * Initiates the Google ML Kit Document Scanner flow.
     * Features: Auto-edge detection, perspective warp, shadow removal, clean B&W/color filters.
     */
    fun startScan(
        onScannerReady: (IntentSenderRequest) -> Unit,
        onError: (Exception) -> Unit
    ) {
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                val request = IntentSenderRequest.Builder(intentSender).build()
                onScannerReady(request)
            }
            .addOnFailureListener { e ->
                onError(e)
            }
    }

    /**
     * Parses the result after returning from the scanner intent.
     */
    fun parseResult(resultCode: Int, data: android.content.Intent?): GmsDocumentScanningResult? {
        return if (resultCode == Activity.RESULT_OK && data != null) {
            GmsDocumentScanningResult.fromActivityResultIntent(data)
        } else {
            null
        }
    }
}
