package com.ftapps.pathayam.data.onedrive

import java.time.Instant

data class DriveFile(
    val id: String,
    val name: String,
    val size: Long,
    val lastModified: Instant?,
)

class OneDriveReconnectRequired : Exception()

class OneDriveSignInCancelled : Exception()

class OneDriveException(message: String, cause: Throwable? = null) : Exception(message, cause)
