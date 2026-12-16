package com.agelectronica.doctor4assistant.ui

import androidx.lifecycle.ViewModel
import com.agelectronica.doctor4assistant.data.local.config.AiConfig
import com.agelectronica.doctor4assistant.data.local.config.ConfigRepository
import com.agelectronica.doctor4assistant.data.local.config.SucursalConfig
import com.agelectronica.doctor4assistant.domain.orchestrator.AssistantUiState
import com.agelectronica.doctor4assistant.domain.orchestrator.JarvisAgentOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val orchestrator: JarvisAgentOrchestrator,
    private val configRepository: ConfigRepository
) : ViewModel() {

    val uiState: StateFlow<AssistantUiState> = orchestrator.uiState
    val aiConfig: StateFlow<AiConfig> = configRepository.aiConfig
    val sucursalConfig: StateFlow<SucursalConfig> = configRepository.sucursalConfig

    fun startListening() = orchestrator.startListening()
    fun interruptAndListen() = orchestrator.interruptAndListen()
    fun submitQuery(text: String) = orchestrator.submitUserQuery(text)

    fun updateActiveModel(model: String) = configRepository.updateActiveModel(model)
    fun updateContinuousListening(enabled: Boolean) = configRepository.updateContinuousListening(enabled)
    fun updateSucursalConfig(cfg: SucursalConfig) = configRepository.updateSucursalConfig(cfg)
    fun resetSucursalConfig() = configRepository.resetSucursalConfig()

    override fun onCleared() {
        super.onCleared()
        orchestrator.shutdown()
    }
}
