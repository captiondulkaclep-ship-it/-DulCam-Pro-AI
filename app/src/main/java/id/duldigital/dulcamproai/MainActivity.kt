package id.duldigital.dulcamproai

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executor

class MainActivity : ComponentActivity() {
    private lateinit var preview: PreviewView
    private lateinit var status: TextView
    private lateinit var shutter: Button
    private lateinit var filterWash: TextView
    private lateinit var zoomLabel: TextView
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var camera: Camera? = null
    private var lens = CameraSelector.LENS_FACING_BACK
    private var videoMode = false
    private var torchOn = false
    private var hdrOn = true
    private var trackingOn = false
    private var quality = Quality.FHD
    private var zoom = 1f
    private var filterIndex = 0
    private val filters = listOf("NATURAL", "CINEMATIC", "WARM", "COOL", "TEAL", "MONO")
    private val filterColors = intArrayOf(Color.TRANSPARENT, 0x16000000, 0x18FF9B45, 0x182A8FFF, 0x1830A99A, 0x26000000)
    private val cameraExecutor: Executor by lazy { ContextCompat.getMainExecutor(this) }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasCameraPermission()) startCamera() else {
            status.text = "Izin kamera diperlukan"
            Toast.makeText(this, "Aktifkan izin kamera untuk menggunakan DulCam", Toast.LENGTH_LONG).show()
        }
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        buildInterface()
        if (hasCameraPermission()) startCamera()
        else permissionRequest.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildInterface() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))

        filterWash = TextView(this).apply { setBackgroundColor(Color.TRANSPARENT); isClickable = false }
        root.addView(filterWash, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                orientation = android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM
                colors = intArrayOf(0xB8000000.toInt(), 0x00000000)
            }
        }
        val topRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val brand = TextView(this).apply {
            text = "DULCAM  PRO"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        }
        topRow.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        topRow.addView(topButton("⚡") { toggleTorch() })
        topRow.addView(topButton("HDR") { hdrOn = !hdrOn; status.text = if (hdrOn) "HDR Otomatis • perangkat mendukung" else "HDR Otomatis nonaktif" })
        topRow.addView(topButton("⚙") { showSettings() })
        top.addView(topRow)
        status = TextView(this).apply {
            text = "AI AUTO  •  SIAP MEMOTRET"
            textSize = 10f
            letterSpacing = .12f
            setTextColor(0xFFE4E4E4.toInt())
            setPadding(0, dp(5), 0, 0)
        }
        top.addView(status)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        preview.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) focusAt(event.x, event.y)
            true
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(22))
            background = android.graphics.drawable.GradientDrawable().apply {
                orientation = android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP
                colors = intArrayOf(0xF508090D.toInt(), 0x00000000)
            }
        }
        val zoomRow = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(10)) }
        zoomLabel = TextView(this).apply { text = "1.0×"; textSize = 13f; setTextColor(Color.WHITE); setPadding(dp(10), 0, dp(10), 0) }
        zoomRow.addView(zoomLabel)
        val zoomBar = SeekBar(this).apply {
            max = 100
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    val info = camera?.cameraInfo ?: return
                    val range = info.zoomState.value?.maxZoomRatio ?: 1f
                    zoom = 1f + (range - 1f) * value / 100f
                    camera?.cameraControl?.setZoomRatio(zoom)
                    zoomLabel.text = String.format(Locale.US, "%.1f×", zoom)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        zoomRow.addView(zoomBar, LinearLayout.LayoutParams(0, dp(34), 1f))
        bottom.addView(zoomRow)

        val filterRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        filters.forEachIndexed { index, name ->
            val b = TextView(this).apply {
                text = name
                textSize = 10f
                setTextColor(if (index == filterIndex) 0xFFFFD36A.toInt() else Color.WHITE)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                setOnClickListener {
                    filterIndex = index
                    filterWash.setBackgroundColor(filterColors[index])
                    status.text = "FILTER $name • TAP LAYAR UNTUK FOKUS"
                    for (i in 0 until filterRow.childCount) (filterRow.getChildAt(i) as TextView).setTextColor(if (i == index) 0xFFFFD36A.toInt() else Color.WHITE)
                }
            }
            filterRow.addView(b)
        }
        bottom.addView(filterRow)

        val modeRow = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(12)) }
        modeRow.addView(modeButton("FOTO") { setMode(false) })
        modeRow.addView(modeButton("VIDEO") { setMode(true) })
        bottom.addView(modeRow)

        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        controls.addView(roundButton("▣") { openGallery() }, LinearLayout.LayoutParams(dp(54), dp(54)))
        shutter = Button(this).apply {
            text = "●"
            textSize = 30f
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xFFFAFAFA.toInt())
                setStroke(dp(5), 0xFFFFD36A.toInt())
            }
            setOnClickListener { if (videoMode) toggleRecording() else capturePhoto() }
        }
        controls.addView(shutter, LinearLayout.LayoutParams(dp(76), dp(76)).apply { setMargins(dp(30), 0, dp(30), 0) })
        controls.addView(roundButton("↻") { switchCamera() }, LinearLayout.LayoutParams(dp(54), dp(54)))
        bottom.addView(controls)
        val hint = TextView(this).apply {
            text = "DULCAM AI  •  AUTO ADAPTIVE"
            textSize = 9f
            letterSpacing = .16f
            setTextColor(0xFFBDBDBD.toInt())
            setPadding(0, dp(10), 0, 0)
        }
        bottom.addView(hint)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
    }

    private fun topButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setPadding(dp(10), dp(8), dp(10), dp(8)); setOnClickListener { action() }
    }
    private fun roundButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 23f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x66000000) }
        setOnClickListener { action() }
    }
    private fun modeButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 12f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setPadding(dp(18), dp(8), dp(18), dp(8)); setOnClickListener { action() }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val selector = CameraSelector.Builder().requireLensFacing(lens).build()
                val previewUseCase = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                imageCapture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.fromOrderedList(
                        listOf(quality, Quality.FHD, Quality.HD, Quality.SD).distinct(),
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                    )).build()
                videoCapture = VideoCapture.withOutput(recorder)
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, previewUseCase, imageCapture, videoCapture)
                camera?.cameraControl?.setZoomRatio(1f)
                status.text = "AI AUTO • KAMERA AKTIF • TAP UNTUK FOKUS"
                torchOn = false
            } catch (e: Exception) {
                status.text = "Kamera tidak tersedia pada mode ini"
                Toast.makeText(this, "Tidak dapat membuka kamera: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }, cameraExecutor)
    }

    private fun focusAt(x: Float, y: Float) {
        val point = preview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, java.util.concurrent.TimeUnit.SECONDS).build()
        camera?.cameraControl?.startFocusAndMetering(action)
        status.text = if (trackingOn) "FOKUS TERKUNCI • TARGET DIPILIH MANUAL" else "AUTOFOCUS • EXPOSURE METERING"
    }

    private fun toggleTorch() {
        val c = camera ?: return
        if (!c.cameraInfo.hasFlashUnit()) {
            Toast.makeText(this, "Flash tidak tersedia pada kamera ini", Toast.LENGTH_SHORT).show()
            return
        }
        torchOn = !torchOn
        c.cameraControl.enableTorch(torchOn)
        status.text = if (torchOn) "FLASH MENYALA" else "FLASH MATI"
    }

    private fun switchCamera() {
        lens = if (lens == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        startCamera()
    }

    private fun setMode(video: Boolean) {
        videoMode = video
        shutter.text = if (video) "●" else "●"
        status.text = if (video) "VIDEO • ${quality.toString()} • SIAP REKAM" else "FOTO • KUALITAS MAKSIMAL"
    }

    private fun capturePhoto() {
        val capture = imageCapture ?: return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(".jpg"))
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DulCamProAI")
        }
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build(),
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    Toast.makeText(this@MainActivity, "Foto tersimpan di Pictures/DulCamProAI", Toast.LENGTH_SHORT).show()
                }
                override fun onError(error: ImageCaptureException) {
                    Toast.makeText(this@MainActivity, "Gagal mengambil foto", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun toggleRecording() {
        val capture = videoCapture ?: return
        if (recording != null) {
            recording?.stop()
            shutter.text = "●"
            status.text = "MENYIMPAN VIDEO..."
            return
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(".mp4"))
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/DulCamProAI")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        var pending = capture.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        recording = pending.start(cameraExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> { shutter.text = "■"; status.text = "SEDANG MEREKAM" }
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    shutter.text = "●"
                    status.text = if (event.hasError()) "REKAMAN GAGAL" else "VIDEO TERSIMPAN"
                    if (!event.hasError()) Toast.makeText(this, "Video tersimpan di galeri", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun fileName(ext: String) = "DulCam_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis()) + ext

    private fun openGallery() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { startActivity(intent) } catch (_: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://media/external/images/media")))
        }
    }

    private fun showSettings() {
        val options = arrayOf("Video 4K / UHD (jika didukung)", "Video 1080p / FHD", "Video 720p / HD", "Kunci fokus saat disentuh: ${if (trackingOn) "ON" else "OFF"}")
        AlertDialog.Builder(this)
            .setTitle("Pengaturan DulCam Pro AI")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> quality = Quality.UHD
                    1 -> quality = Quality.FHD
                    2 -> quality = Quality.HD
                    3 -> trackingOn = !trackingOn
                }
                if (which < 3) startCamera()
                status.text = when (which) {
                    3 -> if (trackingOn) "FOKUS MANUAL LOCK AKTIF" else "AUTOFOCUS OTOMATIS"
                    else -> "KUALITAS VIDEO: ${quality.toString()} • ADAPTIF"
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
