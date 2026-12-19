package world.taqwa.app.location

import kotlinx.coroutines.CompletableDeferred

/**
 * A system permission prompt, asked for one at a time (hunt-onboarding-1).
 *
 * Two quick taps on onboarding's Continue can both land before the first tap's prompt is drawn. Asked a second time
 * while its prompt shows, Android answers at once with a refusal: the city search opened behind the location prompt,
 * and the grant the person then gave never reached Taqwa; the notification step moved on behind its prompt as if
 * refused. iOS's location manager kept only the latest caller, and answered the first a minute later, which moved
 * the flow again by itself.
 *
 * So the first ask raises the prompt, and an ask while it waits for its answer raises nothing ([ask]); a caller
 * that needs the answer waits for that same one ([askAndWait]). The answer ([settle]) reaches every waiting caller
 * once, and the next ask after it raises the prompt again. A tap that asks nothing changes nothing on screen: the
 * button is not greyed out (decision 5).
 *
 * Kept by whoever raises the prompt, for as long as it lives: a requester composed afresh starts with no prompt
 * waiting. Not thread-safe: every use is on the main thread, where the prompts are raised and answered.
 */
internal class OnePromptAtATime<T> {

    private var waiting: CompletableDeferred<T>? = null

    /** Raises the prompt with [raise], unless one is already waiting for its answer. */
    fun ask(raise: () -> Unit) {
        if (waiting == null) start(raise)
    }

    /** The answer to the prompt already waiting for one, or to a new one raised with [raise]. */
    suspend fun askAndWait(raise: () -> Unit): T = (waiting ?: start(raise)).await()

    /** The prompt was answered: every caller waiting gets [answer], once, and the next ask raises it again. */
    fun settle(answer: T) {
        val asked = waiting ?: return
        waiting = null
        asked.complete(answer)
    }

    private fun start(raise: () -> Unit): CompletableDeferred<T> {
        val asked = CompletableDeferred<T>()
        waiting = asked
        try {
            raise()
        } catch (e: Throwable) {
            // A prompt that could not be raised waits for nothing: the next tap asks again.
            if (waiting === asked) waiting = null
            throw e
        }
        return asked
    }
}
