package com.neuronotify.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tracks user behavior with notifications for learning priority scores.
 */
@Entity(
    tableName = "behavior_records",
    indices = [
        androidx.room.Index(value = ["packageName", "timestamp"]),
        androidx.room.Index(value = ["timestamp"])
    ]
)
data class BehaviorRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val notificationId: String,
    val packageName: String,
    val sender: String?,
    val action: UserAction,
    val responseTimeMs: Long?, // Time between notification shown and user action
    val contextAtAction: String?, // JSON context when action occurred
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Priority score for an app + sender combination.
 */
@Entity(
    tableName = "priority_scores",
    primaryKeys = ["packageName", "sender"]
)
data class PriorityScore(
    val packageName: String,
    val sender: String, // Use "*" for app-level scores without specific sender
    val score: Float, // 0.0 to 100.0
    val openCount: Int = 0,
    val dismissCount: Int = 0,
    val avgResponseTimeMs: Long? = null,
    val lastUpdated: Long = System.currentTimeMillis()
)
