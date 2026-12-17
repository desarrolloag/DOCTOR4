package com.agelectronica.doctor4assistant.data.local.config

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class AiConfig(
    val endpointUrl: String = "https://integrate.api.nvidia.com/v1/chat/completions",
    val apiKey: String = "",
    val activeModel: String = "nvidia/nemotron-3.5-lightning-30b-a3b",
    val availableModels: List<String> = listOf(
        "nvidia/nemotron-3.5-lightning-30b-a3b",
        "nvidia/nemotron-3-ultra-550b-a55b",
        "nvidia/nemotron-3.5-super-vl-120b-a12b"
    ),
    val temperature: Double = 0.25,
    val maxTokens: Int = 650,
    val stream: Boolean = true,
    val kioskPin: String = "2026",
    val continuousListeningDefault: Boolean = true
)

@Serializable
data class SucursalConfig(
    val empresa: String = "AG Electrónica S.A.P.I. de C.V.",
    val sitioWeb: String = "https://agelectronica.com/",
    val nombreSucursal: String = "",
    val direccion: String = "",
    val horario: String = "",
    val telefono: String = "",
    val whatsapp: String = "",
    val notasAtencion: String = ""
)

@Singleton
class ConfigRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val prefs = context.getSharedPreferences("doctor4_config_prefs", Context.MODE_PRIVATE)

    private val _aiConfig = MutableStateFlow(loadAiConfig())
    val aiConfig: StateFlow<AiConfig> = _aiConfig.asStateFlow()

    private val _sucursalConfig = MutableStateFlow(loadSucursalConfig())
    val sucursalConfig: StateFlow<SucursalConfig> = _sucursalConfig.asStateFlow()

    private fun loadAiConfig(): AiConfig {
        val assetJson = context.assets.open("config/ai_config.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val base = json.decodeFromString<AiConfig>(assetJson)
        val overrideModel = prefs.getString("active_model", null)
            ?.takeIf { it in base.availableModels }
        val overrideContinuous = if (prefs.contains("continuous_listening")) {
            prefs.getBoolean("continuous_listening", base.continuousListeningDefault)
        } else {
            base.continuousListeningDefault
        }
        return base.copy(
            activeModel = overrideModel ?: base.activeModel,
            continuousListeningDefault = overrideContinuous
        )
    }

    private fun loadSucursalConfig(): SucursalConfig {
        val overrideJson = prefs.getString("sucursal_override_json", null)
        if (!overrideJson.isNullOrBlank()) {
            return runCatching { json.decodeFromString<SucursalConfig>(overrideJson) }
                .getOrElse { loadSucursalFromAssets() }
        }
        return loadSucursalFromAssets()
    }

    private fun loadSucursalFromAssets(): SucursalConfig {
        val assetJson = context.assets.open("config/sucursal_config.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return json.decodeFromString(assetJson)
    }

    fun updateActiveModel(model: String) {
        prefs.edit().putString("active_model", model).apply()
        _aiConfig.value = _aiConfig.value.copy(activeModel = model)
    }

    fun updateContinuousListening(enabled: Boolean) {
        prefs.edit().putBoolean("continuous_listening", enabled).apply()
        _aiConfig.value = _aiConfig.value.copy(continuousListeningDefault = enabled)
    }

    fun updateSucursalConfig(updated: SucursalConfig) {
        val serialized = json.encodeToString(updated)
        prefs.edit().putString("sucursal_override_json", serialized).apply()
        _sucursalConfig.value = updated
    }

    fun resetSucursalConfig() {
        prefs.edit().remove("sucursal_override_json").apply()
        _sucursalConfig.value = loadSucursalFromAssets()
    }
}
