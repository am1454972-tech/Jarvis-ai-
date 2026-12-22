from __future__ import annotations

import asyncio
import logging
import uuid
from dataclasses import dataclass, field
from enum import Enum
from typing import Any, Awaitable, Callable

logger = logging.getLogger("jarvis.orchestrator")


class TaskState(str, Enum):
    CREATED = "created"
    PLANNING = "planning"
    WAITING_FOR_APPROVAL = "waiting_for_approval"
    QUEUED = "queued"
    RUNNING = "running"
    VERIFYING = "verifying"
    COMPLETED = "completed"
    FAILED = "failed"
    CANCELLED = "cancelled"
    ROLLED_BACK = "rolled_back"


VALID_TRANSITIONS: dict[TaskState, set[TaskState]] = {
    TaskState.CREATED: {TaskState.PLANNING, TaskState.CANCELLED, TaskState.FAILED},
    TaskState.PLANNING: {TaskState.QUEUED, TaskState.CANCELLED, TaskState.FAILED},
    TaskState.QUEUED: {TaskState.WAITING_FOR_APPROVAL, TaskState.RUNNING, TaskState.CANCELLED, TaskState.FAILED},
    TaskState.WAITING_FOR_APPROVAL: {TaskState.RUNNING, TaskState.CANCELLED, TaskState.FAILED},
    TaskState.RUNNING: {TaskState.WAITING_FOR_APPROVAL, TaskState.VERIFYING, TaskState.FAILED, TaskState.CANCELLED},
    TaskState.VERIFYING: {TaskState.COMPLETED, TaskState.FAILED, TaskState.ROLLED_BACK},
    TaskState.COMPLETED: {TaskState.ROLLED_BACK},
    TaskState.FAILED: {TaskState.ROLLED_BACK},
    TaskState.CANCELLED: set(),
    TaskState.ROLLED_BACK: set(),
}


@dataclass
class AgentTask:
    task_id: str
    request: str
    state: TaskState = TaskState.CREATED
    plan: list[dict[str, Any]] = field(default_factory=list)
    results: list[dict[str, Any]] = field(default_factory=list)
    error: str | None = None


class TaskOrchestrator:
    def __init__(
        self,
        planner: Callable[..., Awaitable[list[dict[str, Any]]]],
        executor: Callable[..., Awaitable[dict[str, Any]]],
        verifier: Callable[..., Awaitable[bool]],
        audit: Callable[..., Awaitable[None]],
    ):
        self.planner = planner
        self.executor = executor
        self.verifier = verifier
        self.audit = audit
        self.tasks: dict[str, AgentTask] = {}
        self.locks: dict[str, asyncio.Lock] = {}

    def _transition(self, task: AgentTask, next_state: TaskState) -> None:
        if next_state != task.state and next_state not in VALID_TRANSITIONS[task.state]:
            raise RuntimeError(f"Illegal state transition: {task.state} -> {next_state}")
        task.state = next_state

    async def create_task(self, request: str) -> AgentTask:
        if not request or len(request) > 10000:
            raise ValueError("Invalid task request")

        task = AgentTask(task_id=str(uuid.uuid4()), request=request)
        self.tasks[task.task_id] = task
        self.locks[task.task_id] = asyncio.Lock()
        await self.audit({"event": "task_created", "task_id": task.task_id})
        return task

    async def run_task(
        self,
        task_id: str,
        requires_approval: Callable[[dict[str, Any]], bool],
        approval_check: Callable[[str, dict[str, Any]], Awaitable[bool]],
    ) -> AgentTask:
        task = self.tasks[task_id]
        async with self.locks[task_id]:
            try:
                self._transition(task, TaskState.PLANNING)
                await self.audit({"event": "planning_started", "task_id": task_id})

                task.plan = await self.planner(task.request)
                self._transition(task, TaskState.QUEUED)

                for step in task.plan:
                    if requires_approval(step):
                        self._transition(task, TaskState.WAITING_FOR_APPROVAL)
                        approved = await approval_check(task_id, step)
                        if not approved:
                            self._transition(task, TaskState.CANCELLED)
                            await self.audit({"event": "approval_denied", "task_id": task_id})
                            return task

                    self._transition(task, TaskState.RUNNING)
                    result = await asyncio.wait_for(self.executor(step), timeout=60)
                    task.results.append(result)
                    await self.audit({
                        "event": "step_executed",
                        "task_id": task_id,
                        "result_status": result.get("status"),
                    })

                self._transition(task, TaskState.VERIFYING)
                verified = await self.verifier(task)
                if not verified:
                    raise RuntimeError("Task verification failed")

                self._transition(task, TaskState.COMPLETED)
                await self.audit({"event": "task_completed", "task_id": task_id})
                return task

            except asyncio.CancelledError:
                self._transition(task, TaskState.CANCELLED)
                await self.audit({"event": "task_cancelled", "task_id": task_id})
                raise

            except Exception as exc:
                self._transition(task, TaskState.FAILED)
                task.error = str(exc)
                logger.exception("Task execution failed: %s", task_id)
                await self.audit({
                    "event": "task_failed",
                    "task_id": task_id,
                    "error_type": type(exc).__name__,
                })
                return task
