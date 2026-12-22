package com.example.agent

import com.example.data.TaskState

/**
 * Explicit task lifecycle state machine.
 * Prevents terminal states (FAILED, CANCELLED, COMPLETED, ROLLED_BACK) from silently flipping.
 */
object TaskStateMachine {

    private val allowedTransitions: Map<TaskState, Set<TaskState>> = mapOf(
        TaskState.CREATED to setOf(TaskState.PLANNING, TaskState.CANCELLED, TaskState.FAILED),
        TaskState.PLANNING to setOf(TaskState.QUEUED, TaskState.FAILED, TaskState.CANCELLED),
        TaskState.QUEUED to setOf(TaskState.WAITING_FOR_APPROVAL, TaskState.RUNNING, TaskState.CANCELLED, TaskState.FAILED),
        TaskState.WAITING_FOR_APPROVAL to setOf(TaskState.RUNNING, TaskState.CANCELLED, TaskState.FAILED),
        TaskState.RUNNING to setOf(TaskState.WAITING_FOR_APPROVAL, TaskState.VERIFYING, TaskState.FAILED, TaskState.CANCELLED),
        TaskState.VERIFYING to setOf(TaskState.COMPLETED, TaskState.FAILED, TaskState.ROLLED_BACK),
        TaskState.COMPLETED to setOf(TaskState.ROLLED_BACK),
        TaskState.FAILED to setOf(TaskState.ROLLED_BACK),
        TaskState.CANCELLED to emptySet(),
        TaskState.ROLLED_BACK to emptySet()
    )

    fun canTransition(from: TaskState, to: TaskState): Boolean {
        if (from == to) return true
        return allowedTransitions[from]?.contains(to) == true
    }

    fun requireTransition(from: TaskState, to: TaskState): TaskState {
        require(canTransition(from, to)) {
            "Illegal task state transition: ${from.name} -> ${to.name}"
        }
        return to
    }
}
