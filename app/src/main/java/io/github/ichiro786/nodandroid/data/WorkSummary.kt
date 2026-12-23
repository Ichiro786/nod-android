package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable

@Serializable
internal data class WorkSummary(
    val botId: String?,
    val tasks: List<Task>,
    val schedules: List<Schedule>,
    val updated: Map<String, Long>,
)

internal fun Home.summary() = WorkSummary(
    botId,
    tasks.take(100).map { Task(it.id, it.title, it.status, it.createdAt, it.updatedAt, botId = it.botId, delegation = it.delegation) },
    schedules.take(100).map { Schedule(it.id, it.title, it.enabled, it.nextRun, botId = botId, kind = it.kind) },
    listUpdated,
)

internal fun Home.restore(summary: WorkSummary): Home =
    if (botId != summary.botId || listUpdated.isNotEmpty()) this
    else copy(tasks = summary.tasks, schedules = summary.schedules, listUpdated = summary.updated,
        cached = summary.updated.keys)
