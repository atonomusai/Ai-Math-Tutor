package com.autonoumus.ai.aitutormathhelpertimeline.navigation

import kotlinx.serialization.Serializable

// Type-safe routes. Screens are filled in on the days shown in the roadmap.

@Serializable data object Splash            // Day 8
@Serializable data object GetStarted        // Day 8
@Serializable data object NotificationPermission // Day 8
@Serializable data object Onboarding        // Day 9

// Bottom navigation tabs (Day 10)
@Serializable data object Tools
@Serializable data object ScanSolve         // Days 14-21
@Serializable data object History           // Day 13

@Serializable data object Bookmarks         // Day 13
@Serializable data object Settings          // Days 36-37
@Serializable data object Purchase          // Day 37, UI only

/** Chat screen for AI Tutor and every tool result. conversationId = -1 starts a new chat. */
@Serializable data class Chat(val featureId: String, val conversationId: Long = -1L) // Days 11-12

/** Form screen for a tool (Learning Assistant, Content Generator, ...). */
@Serializable data class ToolForm(val featureId: String, val subtaskId: String? = null) // Day 22
