package com.example.qr_scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var cameraExecutor: ExecutorService
    private lateinit var previewView: PreviewView
    private lateinit var tvResult: TextView

    // UI Elements for the Success Dialog
    private lateinit var layoutSuccess: ConstraintLayout
    private lateinit var btnScanAgain: Button
    private lateinit var btnExit: Button

    // Networking
    private val client = OkHttpClient()
    private var isProcessing = false

    // Camera Provider (Needed to stop the camera)
    private var cameraProvider: ProcessCameraProvider? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize Views
        previewView = findViewById(R.id.previewView)
        tvResult = findViewById(R.id.tvResult)
        layoutSuccess = findViewById(R.id.layoutSuccess)
        btnScanAgain = findViewById(R.id.btnScanAgain)
        btnExit = findViewById(R.id.btnExit)

        cameraExecutor = Executors.newSingleThreadExecutor()

        // Setup Button Listeners
        btnScanAgain.setOnClickListener {
            resetScanner()
        }

        btnExit.setOnClickListener {
            finishAffinity() // Closes the app completely
        }

        checkCameraPermission()
    }

    private fun resetScanner() {
        // Hide success screen
        layoutSuccess.visibility = View.GONE
        tvResult.text = "Skeniram..."
        tvResult.setTextColor(android.graphics.Color.BLACK)

        // Reset flag
        isProcessing = false

        // Restart Camera
        startCamera()
    }

    private fun stopCamera() {
        runOnUiThread {
            cameraProvider?.unbindAll()
        }
    }

    private fun checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) startCamera() else Toast.makeText(this, "Nemate dozvolu", Toast.LENGTH_SHORT).show()
        }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val resolutionSelector = androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                .setResolutionStrategy(
                    androidx.camera.core.resolutionselector.ResolutionStrategy(
                        android.util.Size(1280, 720), // Target HD
                        androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            val imageAnalyzer = ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector) // <--- APPLY THE FIX HERE
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor, QrCodeAnalyzer { qrCodeValue ->
                        if (!isProcessing) {
                            handleScannedCode(qrCodeValue)
                        }
                    })
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider?.unbindAll()

                // Bind use cases to camera and GET THE CAMERA OBJECT
                val camera = cameraProvider?.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalyzer
                )

                // Enable Pinch-to-Zoom ---
                val scaleGestureDetector = android.view.ScaleGestureDetector(this,
                    object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                            val currentZoomRatio = camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f
                            val delta = detector.scaleFactor
                            camera?.cameraControl?.setZoomRatio(currentZoomRatio * delta)
                            return true
                        }
                    }
                )

                // Attach the gesture detector to the PreviewView
//                previewView.setOnTouchListener { _, event ->
//                    scaleGestureDetector.onTouchEvent(event)
//                    return@setOnTouchListener true
//                }
                previewView.setOnTouchListener { view, event ->
                    // 1. Handle Zoom
                    scaleGestureDetector.onTouchEvent(event)

                    // 2. Handle Tap-to-Focus (only on single tap up)
                    if (event.action == android.view.MotionEvent.ACTION_UP) {
                        val factory = previewView.meteringPointFactory
                        val point = factory.createPoint(event.x, event.y)
                        val action = androidx.camera.core.FocusMeteringAction.Builder(point).build()
                        camera?.cameraControl?.startFocusAndMetering(action)
                    }

                    return@setOnTouchListener true
                }
            } catch (exc: Exception) {
                exc.printStackTrace()
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun handleScannedCode(qrCodeValue: String) {
        val targetPrefix = "https://suf.purs.gov.rs/v/"

        if (qrCodeValue.startsWith(targetPrefix)) {
            isProcessing = true // Lock scanning

            runOnUiThread {
                tvResult.text = "Račun je validan! Šaljem..."
                tvResult.setTextColor(android.graphics.Color.BLUE)
            }

            if (isInternetAvailable()) {
                sendToApi(qrCodeValue)
            } else {

                saveReceiptOffline(qrCodeValue)
                runOnUiThread {
                    showOfflineSuccessDialog()
                }

//                runOnUiThread {
//                    tvResult.text = "Nema internet konekcije!"
//                    tvResult.setTextColor(android.graphics.Color.RED)
//                    // Unlock after delay
//                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ isProcessing = false }, 2000)
//                }
            }
        }
    }

    private fun sendToApi(scannedUrl: String) {
        // ... (Your existing API URL and Request setup remains the same) ...
        // Make sure you have your val apiUrl = ... and val request = ... here

        // --- UPDATE WITH YOUR LOCAL IP ---
        // Note: If testing with Ngrok, put that URL here.
        val apiUrl = "https://qaljxhrilkkraunzy62vris4li0vnjuq.lambda-url.eu-central-1.on.aws/"

        val jsonBody = """{"receiptUrl": "$scannedUrl"}"""
        val requestBody = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(apiUrl).post(requestBody).build()

        client.newCall(request).enqueue(object : Callback {

            // CASE 1: Network Failure (No Internet, Server Down, Timeout)
            override fun onFailure(call: Call, e: IOException) {
                // Save to memory
                saveReceiptOffline(scannedUrl)

                runOnUiThread {
                    showOfflineSuccessDialog()

                    // TODO: Add logic for sending receipts from local memory
//                    val sharedPref = getSharedPreferences("OfflineReceipts", Context.MODE_PRIVATE)
//                    val allEntries = sharedPref.all // Returns a Map of all keys and values
//
//                    for ((timestamp, url) in allEntries) {
//                        // Logic to send 'url' to API...
//                        // If successful, remove it: sharedPref.edit().remove(timestamp).apply()
//                    }
                    // TODO: Delete after sending
                    // getSharedPreferences("OfflineReceipts", Context.MODE_PRIVATE).edit().clear().apply()
                    // Toast.makeText(this, "Memorija obrisana!", Toast.LENGTH_SHORT).show()
                }
            }

            // CASE 2: Server Response
            override fun onResponse(call: Call, response: Response) {
                if (response.isSuccessful) {
                    // 200 OK - Uploaded successfully
                    runOnUiThread {
                        stopCamera()
                        showOnlineSuccessDialog()
                    }
                } else {
                    // Server reached, but returned 404, 500, etc.
                    // usually we also want to save these to retry later
                    saveReceiptOffline(scannedUrl)

                    runOnUiThread {
                        showOfflineSuccessDialog()
                    }
                }
            }
        })
    }

    private fun isInternetAvailable(): Boolean {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    private fun saveReceiptOffline(url: String) {
        // 1. Get the storage file named "OfflineReceipts"
        val sharedPref = getSharedPreferences("OfflineReceipts", Context.MODE_PRIVATE)

        // 2. Prepare the editor
        val editor = sharedPref.edit()

        // 3. Save the data: Key = Timestamp, Value = URL
        // We use the timestamp to ensure every receipt is unique and sorted by time
        val timestamp = System.currentTimeMillis().toString()
        editor.putString(timestamp, url)

        // 4. Save immediately
        editor.apply()
    }

    private fun showOnlineSuccessDialog() {
        stopCamera()

        // Configure UI for Online Success
        val tvTitle = findViewById<TextView>(R.id.tvSuccessTitle)
        tvTitle.text = "✅ Uspešno poslato!"
        tvTitle.setTextColor(android.graphics.Color.parseColor("#4CAF50")) // Green

        layoutSuccess.visibility = View.VISIBLE
    }

    private fun showOfflineSuccessDialog() {
        stopCamera()

        // Configure UI for Offline Backup
        val tvTitle = findViewById<TextView>(R.id.tvSuccessTitle)
        tvTitle.text = "💾 Sačuvano na uređaju!"
        tvTitle.setTextColor(android.graphics.Color.parseColor("#FF9800")) // Orange

        // Optional: Update the message to explain
        val tvMessage = findViewById<TextView>(R.id.tvSuccessMessage)
        tvMessage.text = "Konekcija nije uspela, ali je račun sačuvan na uređaju.\nDa li želite da dodate novi račun?"

        layoutSuccess.visibility = View.VISIBLE
    }
}