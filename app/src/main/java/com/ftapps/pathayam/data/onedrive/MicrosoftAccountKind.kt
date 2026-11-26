package com.ftapps.pathayam.data.onedrive

enum class MicrosoftAccountKind(val authority: String?) {
    ANY(null),
    PERSONAL("https://login.microsoftonline.com/consumers"),
    WORK("https://login.microsoftonline.com/organizations"),
}
