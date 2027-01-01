package com.ron.reelaudio.domain.check

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application-scoped background task runner for validity checks.
 *
 * Checks are not tied to a screen or ViewModel: the user can keep browsing categories,
 * multi-select items or start other checks while earlier checks continue in the background.
 * Each started check is tracked as a task in [tasks].
 */
class ValidityCheckManager(
    private val checker: AudioLinkChecker,
    private val repository: StationRepository
) {
    data class Task(
        val id: Long,
        val label: String,
        val total: Int,
        val completed: Int = 0,
        val invalid: Int = 0,
        val running: Boolean = true
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val mutableTasks = mutableListOf<Task>()
    private val completions = mutableMapOf<Long, CompletableDeferred<Task>>()
    private val _tasks = MutableLiveData<List<Task>>(emptyList())
    val tasks: LiveData<List<Task>> = _tasks
    private var nextId = 1L

    /**
     * Starts a check in the background and returns its task id immediately.
     * Use [await] if the caller wants to be notified when the task finishes.
     */
    fun startCheck(stations: List<RadioStation>, label: String = ""): Long {
        val snapshot = stations.toList()
        val deferred = CompletableDeferred<Task>()
        val id: Long
        synchronized(lock) {
            id = nextId++
            completions[id] = deferred
            mutableTasks.add(0, Task(id = id, label = label, total = snapshot.size))
            while (mutableTasks.size > MAX_TASK_HISTORY) {
                val removed = mutableTasks.removeAt(mutableTasks.lastIndex)
                completions.remove(removed.id)
            }
            publishLocked()
        }
        scope.launch {
            var completed = 0
            var invalid = 0
            try {
                checker.checkAll(snapshot) { station, ok ->
                    val next = if (ok) 0 else station.failCount + 1
                    station.failCount = next
                    if (!ok) invalid++
                    completed++
                    try {
                        repository.setFailCount(station.stationuuid, next)
                    } catch (e: Exception) {
                        LogUtil.w(TAG, "persist fail count failed uuid=${station.stationuuid}", e)
                    }
                    val currentCompleted = completed
                    val currentInvalid = invalid
                    updateTask(id) {
                        it.copy(completed = currentCompleted, invalid = currentInvalid)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.e(TAG, "validity check task failed id=$id", e)
            } finally {
                val final = updateTask(id) {
                    it.copy(
                        completed = maxOf(it.completed, snapshot.size),
                        invalid = maxOf(it.invalid, invalid),
                        running = false
                    )
                } ?: Task(
                    id = id,
                    label = label,
                    total = snapshot.size,
                    completed = snapshot.size,
                    invalid = invalid,
                    running = false
                )
                deferred.complete(final)
            }
        }
        return id
    }

    /** Suspends until the given task completes; cancellation of the caller does not affect the task. */
    suspend fun await(taskId: Long): Task? {
        val deferred = synchronized(lock) { completions[taskId] }
        return deferred?.await()
    }

    private fun updateTask(id: Long, transform: (Task) -> Task): Task? {
        var updated: Task? = null
        synchronized(lock) {
            val index = mutableTasks.indexOfFirst { it.id == id }
            if (index >= 0) {
                updated = transform(mutableTasks[index])
                mutableTasks[index] = updated!!
                publishLocked()
            }
        }
        return updated
    }

    private fun publishLocked() {
        _tasks.postValue(mutableTasks.toList())
    }

    companion object {
        private const val TAG = "ValidityCheckManager"
        private const val MAX_TASK_HISTORY = 50
    }
}
