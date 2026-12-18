package com.example.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object HistoryRoute

@Serializable
data object SettingsRoute

@Serializable
data class ResultRoute(val resultId: String)

@Serializable
data class BatchRoute(val initialUris: List<String> = emptyList())

@Serializable
data object MergeSplitRoute

@Serializable
data class ImagesToPdfRoute(val initialUris: List<String> = emptyList())

@Serializable
data class ViewerRoute(
    val uriString: String? = null,
    val filePath: String? = null,
    val title: String? = null
)
