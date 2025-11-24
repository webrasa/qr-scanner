package com.example.qr_scanner

import android.annotation.SuppressLint
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

class QrCodeAnalyzer(
    private val onQrCodeScanned: (String) -> Unit
) : ImageAnalysis.Analyzer {

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            // 1. Create InputImage object
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

            // 2. Configure the scanner to look for QR codes only (optional, speeds it up)
            val options = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()

            // 3. Get the scanner instance
            val scanner = BarcodeScanning.getClient(options)

            // 4. Process the image
            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    for (barcode in barcodes) {
                        // Handle the detected QR code
                        barcode.rawValue?.let { qrCodeValue ->
                            onQrCodeScanned(qrCodeValue)
                        }
                    }
                }
                .addOnFailureListener {
                    // Handle failures if necessary
                }
                .addOnCompleteListener {
                    // 5. CRITICAL: Close the image proxy so the camera can send the next frame
                    imageProxy.close()
                }
        } else {
            // Close if image is null
            imageProxy.close()
        }
    }
}