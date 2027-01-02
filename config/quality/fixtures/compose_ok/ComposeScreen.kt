package fixtures.compose

annotation class Composable

/**
 * Unchanged Compose declaration: PascalCase name + long parameter list must pass
 * via config exceptions (ignoreAnnotated Composable), not baseline entries.
 */
@Composable
fun GreetingScreen(
    title: String,
    subtitle: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean,
) {
    if (enabled) {
        onConfirm()
    } else {
        onCancel()
    }
}
