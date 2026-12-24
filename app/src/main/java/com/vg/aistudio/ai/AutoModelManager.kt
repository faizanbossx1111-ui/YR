package com.vg.aistudio.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AutoModelManager(
    private val discoveryService: ModelDiscoveryService = ModelDiscoveryService()
) {
    private val _statuses = MutableStateFlow(
        AiProviderType.entries.associateWith { ProviderHealthStatus(provider = it) }
    )
    val statuses: StateFlow<Map<AiProviderType, ProviderHealthStatus>> = _statuses.asStateFlow()

    suspend fun refreshProvider(
        provider: AiProviderType,
        apiKey: String,
        preferredModelId: String? = null
    ): ProviderHealthStatus {
        val trimmed = apiKey.trim()
        if (trimmed.isBlank()) {
            val status = ProviderHealthStatus(
                provider = provider,
                hasApiKey = false,
                validationState = ProviderValidationState.MISSING_KEY,
                availableModels = emptyList(),
                selectedModel = "",
                lastError = "No API key configured.",
                lastCheckedMillis = System.currentTimeMillis()
            )
            updateStatus(provider, status)
            return status
        }

        updateStatus(
            provider,
            _statuses.value[provider]!!.copy(
                hasApiKey = true,
                validationState = ProviderValidationState.CHECKING,
                lastError = null
            )
        )

        val result = discoveryService.fetchModels(provider, trimmed)
        val updated = when (result) {
            is ModelDiscoveryResult.Success -> {
                val chosen = result.models.firstOrNull { it.id == preferredModelId }?.id
                    ?: result.models.firstOrNull()?.id
                    ?: ""
                ProviderHealthStatus(
                    provider = provider,
                    hasApiKey = true,
                    validationState = if (result.models.isNotEmpty())
                        ProviderValidationState.VALID else ProviderValidationState.INVALID,
                    availableModels = result.models,
                    selectedModel = chosen,
                    lastError = if (result.models.isEmpty()) "No compatible models returned." else null,
                    lastCheckedMillis = System.currentTimeMillis()
                )
            }
            is ModelDiscoveryResult.Failure -> ProviderHealthStatus(
                provider = provider,
                hasApiKey = true,
                validationState = result.state,
                availableModels = emptyList(),
                selectedModel = "",
                lastError = result.message,
                lastCheckedMillis = System.currentTimeMillis()
            )
        }
        updateStatus(provider, updated)
        return updated
    }

    suspend fun refreshAllProviders(
        apiKeys: Map<AiProviderType, String>,
        preferredModels: Map<AiProviderType, String>
    ) {
        AiProviderType.entries.forEach { provider ->
            refreshProvider(
                provider = provider,
                apiKey = apiKeys[provider].orEmpty(),
                preferredModelId = preferredModels[provider]
            )
        }
    }

    fun selectCandidatesForRequest(
        requiredCapabilities: Set<RequestCapability>,
        autoModeEnabled: Boolean,
        manualProvider: AiProviderType,
        manualModelId: String
    ): List<Pair<AiProviderType, String>> {
        val currentMap = _statuses.value

        if (!autoModeEnabled) {
            val status = currentMap[manualProvider]
            if (status != null && status.isUsable) {
                val model = manualModelId.ifBlank { status.selectedModel }
                    .takeIf { id -> status.availableModels.any { it.id == id } }
                    ?: status.availableModels.first().id
                return listOf(manualProvider to model)
            }
            return emptyList()
        }

        val needsImage = RequestCapability.IMAGE in requiredCapabilities
        val needsReasoning = RequestCapability.REASONING in requiredCapabilities

        val candidates = mutableListOf<Pair<AiProviderType, String>>()
        AiProviderType.entries.forEach { provider ->
            val st = currentMap[provider] ?: return@forEach
            if (!st.isUsable) return@forEach

            val matchingModels = st.availableModels.filter { model ->
                (!needsImage || model.supportsVision)
            }
            if (matchingModels.isEmpty()) return@forEach

            val bestModel = when {
                needsReasoning -> matchingModels.firstOrNull { it.supportsReasoning } ?: matchingModels.first()
                else -> matchingModels.firstOrNull { it.id == st.selectedModel } ?: matchingModels.first()
            }
            candidates.add(provider to bestModel.id)
        }
        return candidates
    }

    private fun updateStatus(provider: AiProviderType, status: ProviderHealthStatus) {
        _statuses.value = _statuses.value.toMutableMap().apply { put(provider, status) }
    }
}
