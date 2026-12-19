package world.taqwa.app.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch

@Composable
actual fun rememberLocationPermissionRequester(
    repository: LocationRepository,
    onResult: (LocationPermission) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val latest = rememberUpdatedState(onResult)
    // One ask at a time: a second tap while the dialog shows asks nothing, so its answer moves the flow once.
    val prompt = remember { OnePromptAtATime<LocationPermission>() }
    return remember(repository, scope) {
        {
            prompt.ask {
                scope.launch {
                    val answer = repository.requestPermission()
                    prompt.settle(answer)
                    latest.value(answer)
                }
            }
        }
    }
}
