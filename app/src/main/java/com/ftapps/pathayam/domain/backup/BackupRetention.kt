package com.ftapps.pathayam.domain.backup

object BackupRetention {
    fun namesToDelete(fileNames: List<String>, keep: Int = 10): List<String> {
        val dated = fileNames.distinct().mapNotNull { name ->
            BackupFormat.timeFromFileName(name)?.let { time -> name to time }
        }
        val newestFirst = dated.sortedWith(
            compareByDescending<Pair<String, java.time.Instant>> { it.second }.thenByDescending { it.first },
        )
        return newestFirst.drop(keep.coerceAtLeast(0)).map { it.first }
    }
}
