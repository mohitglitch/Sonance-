package com.pocketdev.sonance2.data

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

/**
 * Single central configuration for Sonance's external project and creator-support links.
 *
 * All links open strictly in the user's external browser via Android's standard
 * [Intent.ACTION_VIEW] flow — never inside an embedded WebView, and without ever
 * collecting, storing, or exposing payment credentials, UPI IDs, or phone numbers.
 */
object SonanceExternalLinks {

    const val GITHUB_REPOSITORY_URL: String = "https://github.com/mohitglitch/Sonance-"

    /**
     * Central creator support page URL (Buy Me a Coffee — "Buy me a chai").
     */
    const val CREATOR_SUPPORT_URL: String = "https://buymeacoffee.com/mohitwadhwani"

    private val PLACEHOLDER_MARKERS = listOf(
        "placeholder",
        "your-username",
        "your_username",
        "your-handle",
        "your_handle",
        "todo",
        "changeme",
        "example.com"
    )

    /**
     * Validates that [rawUrl] is a clean, real HTTPS URL suitable for external browser launch
     * and does not contain unconfigured placeholder tokens.
     */
    fun isConfiguredExternalUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (PLACEHOLDER_MARKERS.any { it in lower }) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.trim().orEmpty()
            scheme == "https" && host.contains('.') && host.length >= 4 && !host.startsWith(".") && !host.endsWith(".")
        }.getOrDefault(false)
    }

    fun isCreatorSupportConfigured(url: String? = CREATOR_SUPPORT_URL): Boolean =
        isConfiguredExternalUrl(url)

    /**
     * Builds a secure external browser [Intent] for [rawUrl], returning null if invalid/unconfigured.
     */
    fun buildExternalBrowserIntent(rawUrl: String?): Intent? {
        if (!isConfiguredExternalUrl(rawUrl)) return null
        val trimmed = rawUrl!!.trim()
        return Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
    }

    /**
     * Opens [rawUrl] externally in the user's Android browser or compatible app.
     * Never uses an embedded WebView. Returns true if the launch intent was dispatched.
     */
    fun openExternalUrl(context: Context, rawUrl: String?): Boolean {
        val intent = buildExternalBrowserIntent(rawUrl) ?: return false
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
