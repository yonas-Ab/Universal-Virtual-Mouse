package com.example.core.camera

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import com.example.VirtualMouseApp
import com.example.core.accessibility.AccessibilityBridge
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Foreground Service (foregroundServiceType="camera") owning the CameraX lifecycle,
 * floating camera preview window, and zero-allocation YCbCr hand-tracking analysis loop.
 */
class CameraTrackingService : Service(), LifecycleOwner {

  private val lifecycleRegistry = LifecycleRegistry(this)
  override val lifecycle: Lifecycle
    get() = lifecycleRegistry

  private var cameraExecutor: ExecutorService? = null
  private var cameraProvider: ProcessCameraProvider? = null
  private var overlayController: FloatingCameraOverlayController? = null

  private val tracker = YCbCrHandTracker()
  private var lastAnalyzedTimestampMs = 0L

  private var currentConfig = HandTrackingConfig()
  private var isMinimized = false
  private var calibrationFramesRemaining = 0

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    lifecycleRegistry.currentState = Lifecycle.State.CREATED
    createNotificationChannel()
    cameraExecutor = Executors.newSingleThreadExecutor()

    val app = application as? VirtualMouseApp
    val adapter = app?.container?.handTrackingAdapter

    overlayController =
      FloatingCameraOverlayController(
        context = this,
        onToggleMinimize = { minimized ->
          isMinimized = minimized
          overlayController?.setMinimized(minimized)
          adapter?.setMinimized(minimized)
          rebindCameraUseCases()
        },
        onFlipCamera = {
          app?.container?.flipCameraLensFromOverlay()
        },
        onRequestCalibrate = {
          triggerCalibration()
        },
        onStopCamera = {
          stopCameraAndSelf()
        },
        onResizeWidthDp = { widthDp ->
          app?.container?.updateCameraPreviewWidthDp(widthDp)
        },
      )
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as? VirtualMouseApp
    val adapter = app?.container?.handTrackingAdapter

    when (intent?.action) {
      ACTION_STOP_CAMERA -> {
        stopCameraAndSelf()
        return START_NOT_STICKY
      }
      ACTION_CALIBRATE_HAND -> {
        triggerCalibration()
        return START_STICKY
      }
      ACTION_UPDATE_CONFIG -> {
        currentConfig = app?.container?.latestHandTrackingConfig ?: currentConfig
        overlayController?.updateConfig(currentConfig)
        rebindCameraUseCases()
        return START_STICKY
      }
    }

    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
      adapter?.reportCameraError("Camera permission is required before starting hand tracking.")
      stopSelf()
      return START_NOT_STICKY
    }

    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    lifecycleRegistry.currentState = Lifecycle.State.STARTED
    lifecycleRegistry.currentState = Lifecycle.State.RESUMED

    currentConfig = app?.container?.latestHandTrackingConfig ?: currentConfig
    isMinimized = currentConfig.startMinimized
    tracker.resetTrackingState()
    adapter?.onCameraStarted(isMinimized)

    overlayController?.show(currentConfig, isMinimized) { _ ->
      startCameraProviderBinding()
    }
    return START_STICKY
  }

  override fun onDestroy() {
    lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    runCatching { cameraProvider?.unbindAll() }
    cameraProvider = null
    overlayController?.hide()
    cameraExecutor?.shutdown()
    cameraExecutor = null
    (application as? VirtualMouseApp)?.container?.handTrackingAdapter?.onCameraStopped()
    super.onDestroy()
  }

  private fun triggerCalibration() {
    calibrationFramesRemaining = 8
    (application as? VirtualMouseApp)?.container?.handTrackingAdapter?.setCalibrating(true)
  }

  private fun stopCameraAndSelf() {
    AccessibilityBridge.cancelActiveDrag()
    runCatching { cameraProvider?.unbindAll() }
    overlayController?.hide()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun startCameraProviderBinding() {
    val providerFuture = ProcessCameraProvider.getInstance(this)
    providerFuture.addListener(
      {
        runCatching {
          cameraProvider = providerFuture.get()
          rebindCameraUseCases()
        }.onFailure { err ->
          (application as? VirtualMouseApp)
            ?.container
            ?.handTrackingAdapter
            ?.reportCameraError(err.message ?: "Unable to initialize CameraX provider")
          stopCameraAndSelf()
        }
      },
      ContextCompat.getMainExecutor(this),
    )
  }

  private fun rebindCameraUseCases() {
    val provider = cameraProvider ?: return
    val executor = cameraExecutor ?: return
    if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return

    val lens =
      if (currentConfig.lensFacing == CameraLensFacing.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA
      else CameraSelector.DEFAULT_BACK_CAMERA

    val selector =
      ResolutionSelector.Builder()
        .setResolutionStrategy(
          ResolutionStrategy(
            Size(currentConfig.resolutionPreset.width, currentConfig.resolutionPreset.height),
            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
          )
        )
        .build()

    val analysis =
      ImageAnalysis.Builder()
        .setResolutionSelector(selector)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()

    analysis.setAnalyzer(executor) { imageProxy ->
      processImageProxy(imageProxy)
    }

    val previewView: PreviewView? =
      if (!isMinimized && currentConfig.showFloatingPreview) overlayController?.getPreviewView()
      else null

    runCatching {
      provider.unbindAll()
      if (previewView != null) {
        val preview =
          Preview.Builder()
            .setResolutionSelector(selector)
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }
        provider.bindToLifecycle(this, lens, preview, analysis)
      } else {
        provider.bindToLifecycle(this, lens, analysis)
      }
    }.onFailure { err ->
      (application as? VirtualMouseApp)
        ?.container
        ?.handTrackingAdapter
        ?.reportCameraError(err.message ?: "CameraX bind failed")
    }
  }

  private fun processImageProxy(image: ImageProxy) {
    try {
      val nowMs = SystemClock.uptimeMillis()
      val minIntervalMs = (1000L / currentConfig.targetFps.coerceIn(8, 30)).coerceAtLeast(16L)
      if (nowMs - lastAnalyzedTimestampMs < minIntervalMs) {
        return
      }
      lastAnalyzedTimestampMs = nowMs

      val planes = image.planes
      if (planes.size < 3) return

      val calibrateNow = calibrationFramesRemaining > 0
      val detection =
        tracker.analyzeYuvPlanes(
          srcWidth = image.width,
          srcHeight = image.height,
          rotationDegrees = image.imageInfo.rotationDegrees,
          yBuffer = planes[0].buffer,
          yRowStride = planes[0].rowStride,
          yPixelStride = planes[0].pixelStride,
          uBuffer = planes[1].buffer,
          uRowStride = planes[1].rowStride,
          uPixelStride = planes[1].pixelStride,
          vBuffer = planes[2].buffer,
          vRowStride = planes[2].rowStride,
          vPixelStride = planes[2].pixelStride,
          config = currentConfig,
          calibrateSample = calibrateNow,
          timestampMs = nowMs,
        )

      val container = (application as? VirtualMouseApp)?.container
      val adapter = container?.handTrackingAdapter

      if (calibrateNow) {
        calibrationFramesRemaining--
        detection.calibrationSample?.let { sample ->
          container?.applySkinCalibrationSample(sample)
        }
        if (calibrationFramesRemaining == 0) {
          adapter?.setCalibrating(false)
        }
      }

      val label = adapter?.onDetectionFrame(detection, currentConfig, nowMs) ?: detection.gesture.label
      overlayController?.updateTelemetry(detection, label, calibrationFramesRemaining > 0)
    } finally {
      image.close()
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.camera_notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.camera_notification_channel_desc)
          setShowBadge(false)
        }
      mgr.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        10,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        11,
        Intent(this, CameraTrackingService::class.java).setAction(ACTION_STOP_CAMERA),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_menu_camera)
      .setContentTitle(getString(R.string.camera_notification_title))
      .setContentText("On-device hand tracking running locally (${currentConfig.resolutionPreset.width}×${currentConfig.resolutionPreset.height})")
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openIntent)
      .addAction(
        android.R.drawable.ic_delete,
        getString(R.string.camera_action_stop),
        stopIntent,
      )
      .build()
  }

  companion object {
    const val CHANNEL_ID = "camera_hand_tracking_channel"
    const val NOTIFICATION_ID = 4202
    const val ACTION_START_CAMERA = "com.example.action.START_CAMERA"
    const val ACTION_STOP_CAMERA = "com.example.action.STOP_CAMERA"
    const val ACTION_UPDATE_CONFIG = "com.example.action.UPDATE_CAMERA_CONFIG"
    const val ACTION_CALIBRATE_HAND = "com.example.action.CALIBRATE_HAND"
  }
}
