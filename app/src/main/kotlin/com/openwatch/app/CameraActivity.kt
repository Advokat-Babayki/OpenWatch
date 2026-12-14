package com.openwatch.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Camera
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.openwatch.app.OpenWatchApplication
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Minimal phone camera for the watch remote-shutter events (0C/02..04).
 * Uses the platform camera API to avoid adding a camera dependency.
 */
class CameraActivity : ComponentActivity(), SurfaceHolder.Callback {
    companion object {
        const val ACTION_CAPTURE = "com.openwatch.app.CAMERA_CAPTURE"
        const val ACTION_CLOSE = "com.openwatch.app.CAMERA_CLOSE"
        private const val REQUEST_CAMERA = 431

        fun start(context: Context) {
            context.startActivity(
                Intent(context, CameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private var camera: Camera? = null
    private var preview: SurfaceView? = null
    private var status: TextView? = null
    private var capturing = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_CAPTURE -> takePhoto()
                ACTION_CLOSE -> finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        preview = SurfaceView(this).also {
            it.holder.addCallback(this)
            root.addView(it, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            text = getString(R.string.camera_waiting)
            gravity = Gravity.CENTER
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        buttons.addView(Button(this).apply {
            text = getString(R.string.camera_capture)
            setOnClickListener { takePhoto() }
        })
        buttons.addView(Button(this).apply {
            text = getString(R.string.camera_close)
            setOnClickListener { finish() }
        })
        root.addView(buttons, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter().apply {
                addAction(ACTION_CAPTURE)
                addAction(ACTION_CLOSE)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
        } else {
            openCamera()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                openCamera()
            } else {
                status?.text = getString(R.string.camera_permission_required)
            }
        }
    }

    private fun openCamera() {
        if (camera != null) return
        runCatching {
            camera = Camera.open().also {
                it.setPreviewDisplay(preview?.holder)
                it.startPreview()
                status?.text = getString(R.string.camera_ready)
            }
        }.onFailure {
            status?.text = getString(R.string.camera_error, it.message ?: it.javaClass.simpleName)
        }
    }

    @Suppress("DEPRECATION")
    private fun takePhoto() {
        val current = camera ?: return
        if (capturing) return
        capturing = true
        status?.text = getString(R.string.camera_capturing)
        current.takePicture(null, null, Camera.PictureCallback { data, _ ->
            if (data == null) {
                capturing = false
                return@PictureCallback
            }
            runCatching {
                val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir
                dir.mkdirs()
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val file = File(dir, "capture-$stamp.jpg")
                FileOutputStream(file).use { it.write(data) }
                MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
                Toast.makeText(this, getString(R.string.camera_saved, file.name), Toast.LENGTH_SHORT).show()
                runOnUiThread {
                    status?.text = getString(R.string.camera_saved, file.name)
                    capturing = false
                    runCatching { current.startPreview() }
                }
            }.onFailure { error ->
                runOnUiThread {
                    status?.text = getString(R.string.camera_error, error.message ?: "")
                    capturing = false
                    runCatching { current.startPreview() }
                }
            }
        })
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        runCatching {
            camera?.stopPreview()
            camera?.release()
        }
        camera = null
        val app = application as? OpenWatchApplication
        app?.container?.scope?.launch {
            runCatching { app.container.watch.setCameraMode(false) }
        }
        super.onDestroy()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        runCatching {
            camera?.setPreviewDisplay(holder)
            camera?.startPreview()
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        runCatching { camera?.stopPreview() }
    }
}
