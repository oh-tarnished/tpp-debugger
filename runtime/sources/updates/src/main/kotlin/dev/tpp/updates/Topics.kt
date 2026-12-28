package dev.tpp.updates

import com.google.protobuf.DynamicMessage
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** The two topics of the device: PublishUpdateEvent (acknowledged) and PublishUpdateProgress (best effort). */
internal class Topics(
    private val calls: Calls,
    private val recorder: Recorder,
    private val flow: MutableSharedFlow<UpdateEvent>,
    private val state: MutableStateFlow<UploadProgress?>,
) {
    /** Starts one collector for each topic in [scope]; a failure of the subscription ends that collector only. */
    fun listen(scope: CoroutineScope): List<Job> =
        listOf(
            scope.launch {
                calls.service.publishUpdateEvent
                    .subscribe()
                    .catch { }
                    .collect { onEvent(it) }
            },
            scope.launch {
                calls.service.publishUpdateProgress
                    .subscribe()
                    .catch { }
                    .collect { onProgress(it) }
            },
        )

    private suspend fun onEvent(message: DynamicMessage) {
        val id = message.int("attempt_id")
        val event =
            UpdateEvent.State(
                id,
                UpdateState.of(message.number("state")),
                UpdateReason.of(message.number("reason")),
                message.sub("running_version").toVersion(),
            )
        flow.emit(event)
        recorder.update(id) { it.copy(state = event.state, reason = event.reason, seenVersion = event.runningVersion) }
        recorder.time(id, "last_event")
    }

    private suspend fun onProgress(message: DynamicMessage) {
        val offset = message.long("offset")
        val now = UpdateState.of(message.number("state"))
        val shown = UploadProgress(message.int("attempt_id"), now, offset, message.long("size"))
        state.value = shown
        flow.emit(UpdateEvent.Progress(shown))
    }
}
