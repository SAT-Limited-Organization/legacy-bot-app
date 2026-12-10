package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri

fun openSafeExternalUrl(
    context: Context,
    rawUrl: String,
    onError: (String) -> Unit = {}
) {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) {
        onError("Enter a URL first.")
        return
    }
    val normalized = if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized))
        context.startActivity(intent)
    }.onFailure { err ->
        onError(err.localizedMessage ?: "No browser available to open URL.")
    }
}
