package id.duldigital.dulcamproai
import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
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

class MainActivity : ComponentActivity() {
 private lateinit var preview: PreviewView
 private lateinit var status: TextView
 private lateinit var action: Button
 private var photo: ImageCapture? = null
 private var video: VideoCapture<Recorder>? = null
 private var recording: Recording? = null
 private var isVideo = true
 private var lens = CameraSelector.LENS_FACING_BACK
 private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (ok()) startCamera() }
 private fun ok() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); ui(); if(ok()) startCamera() else permissions.launch(arrayOf(Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO)) }
 private fun ui() {
  val root=FrameLayout(this).apply { setBackgroundColor(0xFF08090D.toInt()) }
  preview=PreviewView(this).apply { implementationMode=PreviewView.ImplementationMode.PERFORMANCE; scaleType=PreviewView.ScaleType.FILL_CENTER }
  root.addView(preview,FrameLayout.LayoutParams(-1,-1))
  val top=LinearLayout(this).apply { orientation=1; gravity=Gravity.CENTER; setPadding(12,24,12,12); setBackgroundColor(0x66000000) }
  top.addView(TextView(this).apply { text="DulCam Pro AI"; textSize=23f; setTextColor(-1) })
  status=TextView(this).apply { text="AI: iPhone Style • Camera Ready"; textSize=11f; setTextColor(0xFFE0E0E0.toInt()) }; top.addView(status)
  root.addView(top,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
  val panel=LinearLayout(this).apply { orientation=1; gravity=Gravity.CENTER; setPadding(12,12,12,28); setBackgroundColor(0xDD08090D.toInt()) }
  val modes=LinearLayout(this).apply { gravity=Gravity.CENTER }
  modes.addView(Button(this).apply { text="FOTO"; setOnClickListener { isVideo=false; action.text="AMBIL FOTO" } })
  modes.addView(Button(this).apply { text="VIDEO"; setOnClickListener { isVideo=true; action.text="REKAM VIDEO" } }); panel.addView(modes)
  val row=LinearLayout(this).apply { gravity=Gravity.CENTER }
  row.addView(Button(this).apply { text="BALIK KAMERA"; setOnClickListener { lens=if(lens==CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK; startCamera() } })
  action=Button(this).apply { text="REKAM VIDEO"; setOnClickListener { if(isVideo) record() else takePhoto() } }; row.addView(action); panel.addView(row)
  root.addView(panel,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM)); setContentView(root)
 }
 private fun startCamera() {
  val future=ProcessCameraProvider.getInstance(this)
  future.addListener({ val provider=future.get(); val selector=CameraSelector.Builder().requireLensFacing(lens).build()
   val p=Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
   photo=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
   val rec=Recorder.Builder().setQualitySelector(QualitySelector.fromOrderedList(listOf(Quality.UHD,Quality.FHD,Quality.HD,Quality.SD),FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build()
   video=VideoCapture.withOutput(rec)
   try { provider.unbindAll(); provider.bindToLifecycle(this,selector,p,photo,video); status.text="AI: iPhone Style • Preview aktif" } catch(e:Exception) { status.text="Kamera tidak didukung" }
  },ContextCompat.getMainExecutor(this))
 }
 private fun filename(ext:String)= "DulCam_"+SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(System.currentTimeMillis())+ext
 private fun takePhoto() {
  val c=photo?:return
  val v=ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME,filename(".jpg")); put(MediaStore.MediaColumns.MIME_TYPE,"image/jpeg"); if(Build.VERSION.SDK_INT>=29) put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/DulCamProAI") }
  c.takePicture(ImageCapture.OutputFileOptions.Builder(contentResolver,MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v).build(),ContextCompat.getMainExecutor(this),object:ImageCapture.OnImageSavedCallback {
   override fun onImageSaved(r:ImageCapture.OutputFileResults) { Toast.makeText(this@MainActivity,"Foto tersimpan",Toast.LENGTH_SHORT).show() }
   override fun onError(e:ImageCaptureException) { Toast.makeText(this@MainActivity,"Gagal mengambil foto",Toast.LENGTH_SHORT).show() }
  })
 }
 private fun record() {
  val c=video?:return
  if(recording!=null) { recording?.stop(); recording=null; action.text="REKAM VIDEO"; return }
  val v=ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME,filename(".mp4")); put(MediaStore.MediaColumns.MIME_TYPE,"video/mp4"); if(Build.VERSION.SDK_INT>=29) put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/DulCamProAI") }
  val out=MediaStoreOutputOptions.Builder(contentResolver,MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(v).build()
  var pending=c.output.prepareRecording(this,out)
  if(ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) pending=pending.withAudioEnabled()
  recording=pending.start(ContextCompat.getMainExecutor(this)) { e -> when(e) {
   is VideoRecordEvent.Start -> { action.text="STOP"; status.text="Sedang merekam" }
   is VideoRecordEvent.Finalize -> { recording=null; action.text="REKAM VIDEO"; status.text=if(e.hasError()) "Rekaman gagal" else "Video tersimpan di galeri" }
  } }
 }
}
