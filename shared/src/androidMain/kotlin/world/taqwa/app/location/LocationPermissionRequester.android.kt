package world.taqwa.app.location

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

@Composable
actual fun rememberLocationPermissionRequester(
    repository: LocationRepository,
    onResult: (LocationPermission) -> Unit,
): () -> Unit {
    // The launcher outlives individual recompositions, so the callback it captured must not.
    val latest = rememberUpdatedState(onResult)
    // One prompt at a time: asked again while its prompt shows, Android answers at once with a refusal, which
    // opened the city search behind the prompt, and the grant the person then gave never reached Taqwa.
    val prompt = remember { OnePromptAtATime<LocationPermission>() }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val answer = if (granted) LocationPermission.GRANTED else LocationPermission.DENIED
        prompt.settle(answer)
        latest.value(answer)
    }
    // Coarse is enough for prayer times: the calculation is insensitive to a few hundred metres,
    // and asking for fine accuracy invites a refusal we do not need.
    return remember(launcher) { { prompt.ask { launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) } } }
}
