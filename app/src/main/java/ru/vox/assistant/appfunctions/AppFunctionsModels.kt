package ru.vox.assistant.appfunctions

data class AppFunctionInfo(
    val id: String,
    val description: String = "",
)

data class AppFunctionApp(
    val packageName: String,
    val appLabel: String,
    val serviceName: String,
    val functions: List<AppFunctionInfo> = emptyList(),
)

data class AppFunctionsSnapshot(
    val sdkInt: Int,
    val managerAvailable: Boolean,
    val permissionGranted: Boolean,
    val apps: List<AppFunctionApp>,
)
