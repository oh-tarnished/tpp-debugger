package dev.tpp.updates

import dev.tpp.updates.core.AttemptStatus

private const val MAX_HISTORY = 32

/** ReplayUpdateAttempts: the attempts the device remembers, newest first, at most [max] (1 to 32). */
public suspend fun UpdatesHost.history(max: Int = MAX_HISTORY): List<AttemptStatus> = calls.history(max)
