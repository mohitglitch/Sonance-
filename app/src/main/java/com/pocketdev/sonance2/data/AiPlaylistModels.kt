package com.pocketdev.sonance2.data

data class AiPlaylistRequest(
    val moods: List<String> = emptyList(),
    val customMood: String = "",
    val activity: String = "",
    val genres: List<String> = emptyList(),
    val favoriteArtists: List<String> = emptyList(),
    val language: String = "Any",
    val decade: String = "Any",
    val energyLevel: Float = 0.55f,
    val bpmRange: String = "Any",
    val targetDurationMinutes: Int = 30,
    val explicitAllowed: Boolean = true,
    val avoidRecentlyPlayed: Boolean = true,
    val naturalPrompt: String = ""
)

data class AiCurationPlan(
    val interpretedMoods: List<String> = emptyList(),
    val interpretedGenres: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val tempoRange: String = "",
    val sonicCharacter: String = "",
    val listeningContext: String = "",
    val similarityReferences: List<String> = emptyList(),
    val exclusions: List<String> = emptyList()
)

data class AiSuggestedTrack(
    val title: String,
    val artist: String,
    val reason: String,
    val genre: String = "",
    val estimatedBpm: Int? = null,
    val estimatedDurationSec: Int = 210
)

data class AiGeneratedTrack(
    val track: MusicTrack,
    val reason: String,
    val album: String = "",
    val genre: String = "",
    val releaseYear: String = "",
    val isExplicit: Boolean = false,
    val estimatedBpm: Int? = null,
    val durationMs: Long = 0L,
    val catalogSource: String = "YouTube Music"
)

enum class PlaylistGenerationSource(val displayLabel: String) {
    LOCAL_QWEN3("Local AI — Qwen3"),
    CLOUD_OPENROUTER("Cloud AI — OpenRouter"),
    CATALOG_FALLBACK("Catalog Fallback (No AI)")
}

data class BackendHealthCheckResult(
    val reachable: Boolean,
    val aiConfigured: Boolean,
    val spotifyConfigured: Boolean = false,
    val provider: String = "",
    val model: String = "",
    val message: String,
    val testedUrl: String
)

data class GeneratedPlaylistResult(
    val title: String,
    val description: String,
    val vibeSummary: String,
    val curationPlan: AiCurationPlan? = null,
    val tracks: List<AiGeneratedTrack>,
    val source: PlaylistGenerationSource,
    val modelInfo: String = "",
    val catalogNotice: String? = null
)

sealed class AiGenerationOutcome {
    data class Success(val playlist: GeneratedPlaylistResult) : AiGenerationOutcome()
    data class EngineFailure(
        val engine: AiEngineMode,
        val message: String,
        val canOfferAlternatives: Boolean = true
    ) : AiGenerationOutcome()
    data class CatalogFailure(
        val message: String,
        val planOnly: AiCurationPlan? = null,
        val engineUsed: PlaylistGenerationSource? = null
    ) : AiGenerationOutcome()
}
