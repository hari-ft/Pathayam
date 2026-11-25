package com.ftapps.pathayam.log

enum class LogLevel(val priority: Int, val code: Char) {
    ERROR(4, 'E'),
    WARNING(3, 'W'),
    INFO(2, 'I'),
    DEBUG(1, 'D');

    fun allows(level: LogLevel): Boolean = level.priority >= priority
}
