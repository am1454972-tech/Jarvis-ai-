from __future__ import annotations

import pytest

from app.core.orchestrator import AgentTask, TaskOrchestrator, TaskState


@pytest.mark.asyncio
async def test_orchestrator_happy_path() -> None:
    events: list[str] = []

    async def planner(_req: str) -> list[dict]:
        return [{"tool": "system_diagnostics", "risk": "low"}]

    async def executor(step: dict) -> dict:
        return {"status": "ok", "tool": step["tool"]}

    async def verifier(task: AgentTask) -> bool:
        return len(task.results) == 1

    async def audit(entry: dict) -> None:
        events.append(entry["event"])

    orch = TaskOrchestrator(planner, executor, verifier, audit)
    task = await orch.create_task("run diagnostics")
    result = await orch.run_task(
        task.task_id,
        requires_approval=lambda s: s.get("risk") != "low",
        approval_check=lambda _t, _s: pytest.fail("Should not ask approval"),  # type: ignore[arg-type]
    )
    assert result.state == TaskState.COMPLETED
    assert "task_completed" in events


@pytest.mark.asyncio
async def test_orchestrator_approval_denied_cancels() -> None:
    async def planner(_req: str) -> list[dict]:
        return [{"tool": "git_branch_status", "risk": "high"}]

    async def executor(_step: dict) -> dict:
        raise AssertionError("Should not execute denied step")

    async def verifier(_task: AgentTask) -> bool:
        return True

    async def audit(_entry: dict) -> None:
        pass

    async def deny(_tid: str, _step: dict) -> bool:
        return False

    orch = TaskOrchestrator(planner, executor, verifier, audit)
    task = await orch.create_task("risky op")
    result = await orch.run_task(
        task.task_id,
        requires_approval=lambda s: s.get("risk") == "high",
        approval_check=deny,
    )
    assert result.state == TaskState.CANCELLED
