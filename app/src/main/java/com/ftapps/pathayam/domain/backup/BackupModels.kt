package com.ftapps.pathayam.domain.backup

import java.time.Instant

data class BackupDoc(val id: String, val fields: Map<String, Any?>)

data class BackupManifest(
    val formatVersion: Int,
    val createdAt: Instant,
    val householdName: String,
    val itemCount: Int,
    val appVersion: String,
)

data class BackupArchive(
    val manifest: BackupManifest,
    val household: Map<String, Any?>,
    val collections: Map<String, List<BackupDoc>>,
    val thumbs: Map<String, ByteArray>,
)

enum class BackupProblem { NOT_A_BACKUP, NEWER_VERSION, CORRUPT }

class BackupFormatException(val problem: BackupProblem) : Exception(problem.name)
