package com.example.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.camera.CameraLensFacing
import com.example.core.camera.CameraResolutionPreset
import com.example.core.camera.HandGestureAction
import com.example.core.camera.HandTrackingConfig
import com.example.core.model.CoordinateMappingConfig
import com.example.core.model.CursorAppearanceConfig
import com.example.core.model.CursorProfile
import com.example.core.model.CursorStyle
import com.example.core.model.StabilizationConfig
import com.example.core.model.StabilizationPreset
import com.example.core.network.NetworkBindMode
import com.example.core.network.NetworkServerConfig
import java.security.SecureRandom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.virtualMouseDataStore: DataStore<Preferences> by preferencesDataStore(name = "virtual_mouse_settings")

data class PersistedSettings(
  val appearance: CursorAppearanceConfig = CursorAppearanceConfig(),
  val stabilization: StabilizationConfig = StabilizationConfig(),
  val mapping: CoordinateMappingConfig = CoordinateMappingConfig(),
  val profiles: List<CursorProfile> = SettingsRepository.builtInProfiles(),
  val activeProfileId: String = "balanced_default",
  val lowMemoryMode: Boolean = false,
  val watchdogTimeoutMs: Long = 0L,
  val networkConfig: NetworkServerConfig = NetworkServerConfig(),
  val handTrackingConfig: HandTrackingConfig = HandTrackingConfig(),
)

class SettingsRepository(private val context: Context) {

  private object Keys {
    val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    val APPEARANCE_JSON = stringPreferencesKey("appearance_json")
    val STABILIZATION_JSON = stringPreferencesKey("stabilization_json")
    val MAPPING_JSON = stringPreferencesKey("mapping_json")
    val CUSTOM_PROFILES_JSON = stringPreferencesKey("custom_profiles_json")
    val LOW_MEMORY_MODE = booleanPreferencesKey("low_memory_mode")
    val WATCHDOG_TIMEOUT_MS = longPreferencesKey("watchdog_timeout_ms")
    val NETWORK_CONFIG_JSON = stringPreferencesKey("network_config_json")
    val HAND_TRACKING_JSON = stringPreferencesKey("hand_tracking_json")
  }

  val settingsFlow: Flow<PersistedSettings> =
    context.virtualMouseDataStore.data.map { prefs ->
      val appearance = prefs[Keys.APPEARANCE_JSON]?.let(::decodeAppearance) ?: CursorAppearanceConfig()
      val stabilization = prefs[Keys.STABILIZATION_JSON]?.let(::decodeStabilization) ?: StabilizationConfig()
      val mapping = prefs[Keys.MAPPING_JSON]?.let(::decodeMapping) ?: CoordinateMappingConfig()
      val customProfiles = prefs[Keys.CUSTOM_PROFILES_JSON]?.let(::decodeProfiles) ?: emptyList()
      val netConfig = prefs[Keys.NETWORK_CONFIG_JSON]?.let(::decodeNetworkConfig) ?: NetworkServerConfig()
      val handConfig = prefs[Keys.HAND_TRACKING_JSON]?.let(::decodeHandTrackingConfig) ?: HandTrackingConfig()
      PersistedSettings(
        appearance = appearance,
        stabilization = stabilization,
        mapping = mapping,
        profiles = builtInProfiles() + customProfiles,
        activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: "balanced_default",
        lowMemoryMode = prefs[Keys.LOW_MEMORY_MODE] ?: false,
        watchdogTimeoutMs = prefs[Keys.WATCHDOG_TIMEOUT_MS] ?: 0L,
        networkConfig = netConfig,
        handTrackingConfig = handConfig,
      )
    }

  suspend fun ensureAuthTokenInitialized() {
    context.virtualMouseDataStore.edit { prefs ->
      val existing = prefs[Keys.NETWORK_CONFIG_JSON]?.let(::decodeNetworkConfig) ?: NetworkServerConfig()
      if (existing.authToken.isBlank()) {
        val withToken = existing.copy(authToken = generateSecureToken())
        prefs[Keys.NETWORK_CONFIG_JSON] = encodeNetworkConfig(withToken).toString()
      }
    }
  }

  suspend fun saveNetworkConfig(config: NetworkServerConfig) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.NETWORK_CONFIG_JSON] = encodeNetworkConfig(config).toString()
    }
  }

  suspend fun regenerateAuthToken(): String {
    val newToken = generateSecureToken()
    context.virtualMouseDataStore.edit { prefs ->
      val existing = prefs[Keys.NETWORK_CONFIG_JSON]?.let(::decodeNetworkConfig) ?: NetworkServerConfig()
      prefs[Keys.NETWORK_CONFIG_JSON] = encodeNetworkConfig(existing.copy(authToken = newToken)).toString()
    }
    return newToken
  }

  suspend fun saveHandTrackingConfig(config: HandTrackingConfig) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.HAND_TRACKING_JSON] = encodeHandTrackingConfig(config).toString()
    }
  }

  suspend fun saveAppearance(config: CursorAppearanceConfig) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.APPEARANCE_JSON] = encodeAppearance(config).toString()
    }
  }

  suspend fun saveStabilization(config: StabilizationConfig) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.STABILIZATION_JSON] = encodeStabilization(config).toString()
    }
  }

  suspend fun saveMapping(config: CoordinateMappingConfig) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.MAPPING_JSON] = encodeMapping(config).toString()
    }
  }

  suspend fun saveLowMemoryMode(enabled: Boolean) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.LOW_MEMORY_MODE] = enabled
      if (enabled) {
        val currentApp = prefs[Keys.APPEARANCE_JSON]?.let(::decodeAppearance) ?: CursorAppearanceConfig()
        prefs[Keys.APPEARANCE_JSON] =
          encodeAppearance(
            currentApp.copy(showTrail = false, showMovementVector = false, showClickAnimation = false)
          ).toString()
      }
    }
  }

  suspend fun saveWatchdogTimeout(timeoutMs: Long) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.WATCHDOG_TIMEOUT_MS] = timeoutMs.coerceIn(0L, 30_000L)
    }
  }

  suspend fun applyProfile(profile: CursorProfile) {
    context.virtualMouseDataStore.edit { prefs ->
      prefs[Keys.ACTIVE_PROFILE_ID] = profile.id
      prefs[Keys.APPEARANCE_JSON] = encodeAppearance(profile.appearance).toString()
      prefs[Keys.STABILIZATION_JSON] = encodeStabilization(profile.stabilization).toString()
      prefs[Keys.MAPPING_JSON] = encodeMapping(profile.mapping).toString()
    }
  }

  suspend fun saveCustomProfile(profile: CursorProfile) {
    context.virtualMouseDataStore.edit { prefs ->
      val existing = prefs[Keys.CUSTOM_PROFILES_JSON]?.let(::decodeProfiles)?.toMutableList() ?: mutableListOf()
      val idx = existing.indexOfFirst { it.id == profile.id }
      if (idx >= 0) {
        existing[idx] = profile.copy(isBuiltIn = false)
      } else {
        existing.add(profile.copy(isBuiltIn = false))
      }
      prefs[Keys.CUSTOM_PROFILES_JSON] = encodeProfiles(existing).toString()
      prefs[Keys.ACTIVE_PROFILE_ID] = profile.id
    }
  }

  suspend fun deleteCustomProfile(profileId: String) {
    context.virtualMouseDataStore.edit { prefs ->
      val existing = prefs[Keys.CUSTOM_PROFILES_JSON]?.let(::decodeProfiles)?.filterNot { it.id == profileId } ?: emptyList()
      prefs[Keys.CUSTOM_PROFILES_JSON] = encodeProfiles(existing).toString()
      if (prefs[Keys.ACTIVE_PROFILE_ID] == profileId) {
        prefs[Keys.ACTIVE_PROFILE_ID] = "balanced_default"
      }
    }
  }

  fun exportSettingsJson(settings: PersistedSettings): String {
    val root = JSONObject()
    root.put("version", 1)
    root.put("activeProfileId", settings.activeProfileId)
    root.put("lowMemoryMode", settings.lowMemoryMode)
    root.put("watchdogTimeoutMs", settings.watchdogTimeoutMs)
    root.put("appearance", encodeAppearance(settings.appearance))
    root.put("stabilization", encodeStabilization(settings.stabilization))
    root.put("mapping", encodeMapping(settings.mapping))
    root.put("handTracking", encodeHandTrackingConfig(settings.handTrackingConfig))
    root.put("customProfiles", encodeProfiles(settings.profiles.filterNot { it.isBuiltIn }))
    return root.toString(2)
  }

  suspend fun importSettingsJson(jsonString: String): Result<Unit> =
    runCatching {
      val root = JSONObject(jsonString)
      context.virtualMouseDataStore.edit { prefs ->
        root.optJSONObject("appearance")?.let { prefs[Keys.APPEARANCE_JSON] = it.toString() }
        root.optJSONObject("stabilization")?.let { prefs[Keys.STABILIZATION_JSON] = it.toString() }
        root.optJSONObject("mapping")?.let { prefs[Keys.MAPPING_JSON] = it.toString() }
        root.optJSONObject("handTracking")?.let { prefs[Keys.HAND_TRACKING_JSON] = it.toString() }
        root.optJSONArray("customProfiles")?.let { prefs[Keys.CUSTOM_PROFILES_JSON] = it.toString() }
        if (root.has("activeProfileId")) {
          prefs[Keys.ACTIVE_PROFILE_ID] = root.getString("activeProfileId")
        }
        if (root.has("lowMemoryMode")) {
          prefs[Keys.LOW_MEMORY_MODE] = root.getBoolean("lowMemoryMode")
        }
        if (root.has("watchdogTimeoutMs")) {
          prefs[Keys.WATCHDOG_TIMEOUT_MS] = root.getLong("watchdogTimeoutMs")
        }
      }
    }

  private fun encodeAppearance(c: CursorAppearanceConfig): JSONObject =
    JSONObject().apply {
      put("sizeDp", c.sizeDp.toDouble())
      put("opacity", c.opacity.toDouble())
      put("colorArgb", c.colorArgb)
      put("style", c.style.name)
      put("showTrail", c.showTrail)
      put("trailLength", c.trailLength)
      put("showClickAnimation", c.showClickAnimation)
      put("showMovementVector", c.showMovementVector)
      put("visible", c.visible)
      put("showEmergencyPill", c.showEmergencyPill)
    }

  private fun decodeAppearance(raw: String): CursorAppearanceConfig =
    runCatching {
      val o = JSONObject(raw)
      CursorAppearanceConfig(
        sizeDp = o.optDouble("sizeDp", 28.0).toFloat(),
        opacity = o.optDouble("opacity", 0.92).toFloat(),
        colorArgb = o.optLong("colorArgb", 0xFF22D3EE),
        style = runCatching { CursorStyle.valueOf(o.optString("style", "ARROW")) }.getOrDefault(CursorStyle.ARROW),
        showTrail = o.optBoolean("showTrail", true),
        trailLength = o.optInt("trailLength", 10),
        showClickAnimation = o.optBoolean("showClickAnimation", true),
        showMovementVector = o.optBoolean("showMovementVector", false),
        visible = o.optBoolean("visible", true),
        showEmergencyPill = o.optBoolean("showEmergencyPill", true),
      )
    }.getOrDefault(CursorAppearanceConfig())

  private fun encodeStabilization(s: StabilizationConfig): JSONObject =
    JSONObject().apply {
      put("preset", s.preset.name)
      put("sensitivity", s.sensitivity.toDouble())
      put("cursorSpeed", s.cursorSpeed.toDouble())
      put("acceleration", s.acceleration.toDouble())
      put("deceleration", s.deceleration.toDouble())
      put("smoothingStrength", s.smoothingStrength.toDouble())
      put("deadZonePx", s.deadZonePx.toDouble())
      put("tremorRejectionStrength", s.tremorRejectionStrength.toDouble())
      put("predictionStrength", s.predictionStrength.toDouble())
      put("maxSpeedPxPerFrame", s.maxSpeedPxPerFrame.toDouble())
      put("minMovementThresholdPx", s.minMovementThresholdPx.toDouble())
      put("responsiveness", s.responsiveness.toDouble())
      put("minCutoffHz", s.minCutoffHz.toDouble())
      put("beta", s.beta.toDouble())
      put("dCutoffHz", s.dCutoffHz.toDouble())
    }

  private fun decodeStabilization(raw: String): StabilizationConfig =
    runCatching {
      val o = JSONObject(raw)
      StabilizationConfig(
        preset = runCatching { StabilizationPreset.valueOf(o.optString("preset", "BALANCED")) }
          .getOrDefault(StabilizationPreset.BALANCED),
        sensitivity = o.optDouble("sensitivity", 1.0).toFloat(),
        cursorSpeed = o.optDouble("cursorSpeed", 1.0).toFloat(),
        acceleration = o.optDouble("acceleration", 0.35).toFloat(),
        deceleration = o.optDouble("deceleration", 0.25).toFloat(),
        smoothingStrength = o.optDouble("smoothingStrength", 0.45).toFloat(),
        deadZonePx = o.optDouble("deadZonePx", 3.5).toFloat(),
        tremorRejectionStrength = o.optDouble("tremorRejectionStrength", 0.4).toFloat(),
        predictionStrength = o.optDouble("predictionStrength", 0.12).toFloat(),
        maxSpeedPxPerFrame = o.optDouble("maxSpeedPxPerFrame", 90.0).toFloat(),
        minMovementThresholdPx = o.optDouble("minMovementThresholdPx", 1.2).toFloat(),
        responsiveness = o.optDouble("responsiveness", 0.7).toFloat(),
        minCutoffHz = o.optDouble("minCutoffHz", 1.4).toFloat(),
        beta = o.optDouble("beta", 0.04).toFloat(),
        dCutoffHz = o.optDouble("dCutoffHz", 1.0).toFloat(),
      )
    }.getOrDefault(StabilizationConfig())

  private fun encodeMapping(m: CoordinateMappingConfig): JSONObject =
    JSONObject().apply {
      put("invertX", m.invertX)
      put("invertY", m.invertY)
      put("scaleX", m.scaleX.toDouble())
      put("scaleY", m.scaleY.toDouble())
      put("offsetX", m.offsetX.toDouble())
      put("offsetY", m.offsetY.toDouble())
      put("clampToBoundaries", m.clampToBoundaries)
      put("boundaryMarginPx", m.boundaryMarginPx.toDouble())
    }

  private fun decodeMapping(raw: String): CoordinateMappingConfig =
    runCatching {
      val o = JSONObject(raw)
      CoordinateMappingConfig(
        invertX = o.optBoolean("invertX", false),
        invertY = o.optBoolean("invertY", false),
        scaleX = o.optDouble("scaleX", 1.0).toFloat(),
        scaleY = o.optDouble("scaleY", 1.0).toFloat(),
        offsetX = o.optDouble("offsetX", 0.0).toFloat(),
        offsetY = o.optDouble("offsetY", 0.0).toFloat(),
        clampToBoundaries = o.optBoolean("clampToBoundaries", true),
        boundaryMarginPx = o.optDouble("boundaryMarginPx", 6.0).toFloat(),
      )
    }.getOrDefault(CoordinateMappingConfig())

  private fun encodeNetworkConfig(n: NetworkServerConfig): JSONObject =
    JSONObject().apply {
      put("httpWsPort", n.httpWsPort)
      put("udpEnabled", n.udpEnabled)
      put("udpPort", n.udpPort)
      put("bindMode", n.bindMode.name)
      put("authToken", n.authToken)
      put("allowedIpsCsv", n.allowedIpsCsv)
      put("rateLimitPerSec", n.rateLimitPerSec)
      put("autoStartWithEngine", n.autoStartWithEngine)
    }

  private fun decodeNetworkConfig(raw: String): NetworkServerConfig =
    runCatching {
      val o = JSONObject(raw)
      NetworkServerConfig(
        httpWsPort = o.optInt("httpWsPort", 8765).coerceIn(1024, 65535),
        udpEnabled = o.optBoolean("udpEnabled", false),
        udpPort = o.optInt("udpPort", 8766).coerceIn(1024, 65535),
        bindMode = runCatching { NetworkBindMode.valueOf(o.optString("bindMode", "LOCALHOST_ONLY")) }
          .getOrDefault(NetworkBindMode.LOCALHOST_ONLY),
        authToken = o.optString("authToken", ""),
        allowedIpsCsv = o.optString("allowedIpsCsv", ""),
        rateLimitPerSec = o.optInt("rateLimitPerSec", 120).coerceIn(10, 500),
        autoStartWithEngine = o.optBoolean("autoStartWithEngine", false),
      )
    }.getOrDefault(NetworkServerConfig())

  private fun encodeHandTrackingConfig(h: HandTrackingConfig): JSONObject =
    JSONObject().apply {
      put("lensFacing", h.lensFacing.name)
      put("resolutionPreset", h.resolutionPreset.name)
      put("targetFps", h.targetFps)
      put("mirrorX", h.mirrorX)
      put("mirrorY", h.mirrorY)
      put("showFloatingPreview", h.showFloatingPreview)
      put("startMinimized", h.startMinimized)
      put("previewWidthDp", h.previewWidthDp)
      put("previewOpacity", h.previewOpacity.toDouble())
      put("roiMarginFraction", h.roiMarginFraction.toDouble())
      put("skinCbCenter", h.skinCbCenter)
      put("skinCrCenter", h.skinCrCenter)
      put("skinTolerance", h.skinTolerance)
      put("minAreaFraction", h.minAreaFraction.toDouble())
      put("pinchSensitivity", h.pinchSensitivity.toDouble())
      put("pinchClickAction", h.pinchClickAction.name)
      put("pinchHoldAction", h.pinchHoldAction.name)
      put("fistHoldAction", h.fistHoldAction.name)
      put("edgeScrollEnabled", h.edgeScrollEnabled)
    }

  private fun decodeHandTrackingConfig(raw: String): HandTrackingConfig =
    runCatching {
      val o = JSONObject(raw)
      HandTrackingConfig(
        lensFacing = runCatching { CameraLensFacing.valueOf(o.optString("lensFacing", "FRONT")) }
          .getOrDefault(CameraLensFacing.FRONT),
        resolutionPreset = runCatching {
          CameraResolutionPreset.valueOf(o.optString("resolutionPreset", "LOW_POWER"))
        }.getOrDefault(CameraResolutionPreset.LOW_POWER),
        targetFps = o.optInt("targetFps", 20).coerceIn(8, 30),
        mirrorX = o.optBoolean("mirrorX", true),
        mirrorY = o.optBoolean("mirrorY", false),
        showFloatingPreview = o.optBoolean("showFloatingPreview", true),
        startMinimized = o.optBoolean("startMinimized", false),
        previewWidthDp = o.optInt("previewWidthDp", 156).coerceIn(112, 260),
        previewOpacity = o.optDouble("previewOpacity", 0.92).toFloat().coerceIn(0.35f, 1.0f),
        roiMarginFraction = o.optDouble("roiMarginFraction", 0.14).toFloat().coerceIn(0f, 0.35f),
        skinCbCenter = o.optInt("skinCbCenter", 104).coerceIn(40, 210),
        skinCrCenter = o.optInt("skinCrCenter", 154).coerceIn(40, 210),
        skinTolerance = o.optInt("skinTolerance", 26).coerceIn(10, 55),
        minAreaFraction = o.optDouble("minAreaFraction", 0.015).toFloat().coerceIn(0.005f, 0.15f),
        pinchSensitivity = o.optDouble("pinchSensitivity", 0.58).toFloat().coerceIn(0.25f, 0.85f),
        pinchClickAction = runCatching {
          HandGestureAction.valueOf(o.optString("pinchClickAction", "CLICK"))
        }.getOrDefault(HandGestureAction.CLICK),
        pinchHoldAction = runCatching {
          HandGestureAction.valueOf(o.optString("pinchHoldAction", "DRAG_HOLD"))
        }.getOrDefault(HandGestureAction.DRAG_HOLD),
        fistHoldAction = runCatching {
          HandGestureAction.valueOf(o.optString("fistHoldAction", "PAUSE_RESUME"))
        }.getOrDefault(HandGestureAction.PAUSE_RESUME),
        edgeScrollEnabled = o.optBoolean("edgeScrollEnabled", true),
      )
    }.getOrDefault(HandTrackingConfig())

  private fun generateSecureToken(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    val rng = SecureRandom()
    return buildString(32) {
      repeat(32) { append(alphabet[rng.nextInt(alphabet.length)]) }
    }
  }

  private fun encodeProfiles(profiles: List<CursorProfile>): JSONArray =
    JSONArray().apply {
      profiles.forEach { p ->
        put(
          JSONObject().apply {
            put("id", p.id)
            put("name", p.name)
            put("description", p.description)
            put("appearance", encodeAppearance(p.appearance))
            put("stabilization", encodeStabilization(p.stabilization))
            put("mapping", encodeMapping(p.mapping))
          }
        )
      }
    }

  private fun decodeProfiles(raw: String): List<CursorProfile> =
    runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.getJSONObject(i)
          add(
            CursorProfile(
              id = o.getString("id"),
              name = o.getString("name"),
              description = o.optString("description", ""),
              isBuiltIn = false,
              appearance = decodeAppearance(o.getJSONObject("appearance").toString()),
              stabilization = decodeStabilization(o.getJSONObject("stabilization").toString()),
              mapping = decodeMapping(o.getJSONObject("mapping").toString()),
            )
          )
        }
      }
    }.getOrDefault(emptyList())

  companion object {
    fun builtInProfiles(): List<CursorProfile> =
      listOf(
        CursorProfile(
          id = "balanced_default",
          name = "Balanced Default",
          description = "General-purpose virtual cursor with adaptive One Euro stabilization",
          isBuiltIn = true,
          appearance = CursorAppearanceConfig(),
          stabilization = StabilizationConfig.fromPreset(StabilizationPreset.BALANCED),
          mapping = CoordinateMappingConfig(),
        ),
        CursorProfile(
          id = "precision_hand",
          name = "Precision Hand Mouse",
          description = "Strong tremor damping & fine micro-control for small UI targets",
          isBuiltIn = true,
          appearance = CursorAppearanceConfig(style = CursorStyle.RING_RETICLE, sizeDp = 26f, colorArgb = 0xFF38BDF8),
          stabilization = StabilizationConfig.fromPreset(StabilizationPreset.PRECISION),
          mapping = CoordinateMappingConfig(),
        ),
        CursorProfile(
          id = "fast_hand",
          name = "Fast Navigation",
          description = "Low latency, higher cursor velocity & snappy response",
          isBuiltIn = true,
          appearance = CursorAppearanceConfig(style = CursorStyle.ARROW, sizeDp = 30f, colorArgb = 0xFF10B981),
          stabilization = StabilizationConfig.fromPreset(StabilizationPreset.RESPONSIVE),
          mapping = CoordinateMappingConfig(),
        ),
        CursorProfile(
          id = "low_memory",
          name = "Low Memory (T606 Go)",
          description = "Minimalist dot cursor with trails and ripple effects disabled for max RAM headroom",
          isBuiltIn = true,
          appearance = CursorAppearanceConfig(
            style = CursorStyle.DOT,
            sizeDp = 22f,
            showTrail = false,
            showClickAnimation = false,
            showMovementVector = false,
          ),
          stabilization = StabilizationConfig.fromPreset(StabilizationPreset.STABLE),
          mapping = CoordinateMappingConfig(),
        ),
      )
  }
}
