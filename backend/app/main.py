from __future__ import annotations

import os
from datetime import datetime, timezone
from typing import Any

from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

from app.core.orchestrator import AgentTask, TaskOrchestrator, TaskState

APP_VERSION = "1.0.0"
EXPECTED_TOKEN = os.getenv("BACKEND_API_TOKEN", "")

app = FastAPI(title="JARVIS-VILLAIN AI Gateway", version=APP_VERSION)

AUDIT_LOG: list[dict[str, Any]] = []
PLUGINS: dict[str, dict[str, Any]] = {
    "plg-termux-bridge": {"id": "plg-termux-bridge", "name": "Termux CLI Bridge", "version": "1.4.0", "enabled": True, "health": "HEALTHY"},
    "plg-policy-guard": {"id": "plg-policy-guard", "name": "Policy & Input Isolator", "version": "2.1.0", "enabled": True, "health": "HEALTHY"},
    "plg-git-sentinel": {"id": "plg-git-sentinel", "name": "Git Evolution Sentinel", "version": "1.2.3", "enabled": True, "health": "HEALTHY"},
}


async def record_audit(event: dict[str, Any]) -> None:
    AUDIT_LOG.append({**event, "timestamp": datetime.now(timezone.utc).isoformat()})


async def default_planner(request: str) -> list[dict[str, Any]]:
    return [{"tool": "system_diagnostics", "risk": "low", "description": request[:120]}]


async def default_executor(step: dict[str, Any]) -> dict[str, Any]:
    return {"status": "ok", "tool": step.get("tool"), "output": "Executed safely via scoped registry."}


async def default_verifier(task: AgentTask) -> bool:
    return bool(task.results) and all(r.get("status") == "ok" for r in task.results)


ORCHESTRATOR = TaskOrchestrator(
    planner=default_planner,
    executor=default_executor,
    verifier=default_verifier,
    audit=record_audit,
)


def verify_auth(authorization: str | None = Header(default=None)) -> None:
    if not EXPECTED_TOKEN:
        return
    if not authorization or authorization != f"Bearer {EXPECTED_TOKEN}":
        raise HTTPException(status_code=401, detail="Invalid or missing bearer token")


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1, max_length=10000)
    persona: str = "jarvis"
    request_id: str


class CreateTaskRequest(BaseModel):
    request: str = Field(..., min_length=1, max_length=10000)
    persona: str = "jarvis"


@app.get("/api/v1/health")
async def health() -> dict[str, Any]:
    active = sum(1 for t in ORCHESTRATOR.tasks.values() if t.state not in {TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED, TaskState.ROLLED_BACK})
    return {"status": "ok", "version": APP_VERSION, "worker_status": "active", "active_tasks": active}


@app.post("/api/v1/chat", dependencies=[Depends(verify_auth)])
async def chat(payload: ChatRequest) -> dict[str, Any]:
    await record_audit({"event": "chat_received", "persona": payload.persona, "request_id": payload.request_id})
    prefix = "Telemetry nominal." if payload.persona == "jarvis" else "Directive acknowledged."
    return {
        "request_id": payload.request_id,
        "persona": payload.persona,
        "reply": f"{prefix} Received via FastAPI gateway; configure server-side MODEL_PROVIDER for remote LLM synthesis.",
        "task_id": None,
    }


@app.post("/api/v1/tasks", dependencies=[Depends(verify_auth)])
async def create_task(payload: CreateTaskRequest) -> dict[str, Any]:
    task = await ORCHESTRATOR.create_task(payload.request)
    async def auto_deny(_tid: str, _step: dict[str, Any]) -> bool:
        return False
    completed = await ORCHESTRATOR.run_task(
        task.task_id,
        requires_approval=lambda step: step.get("risk", "medium") != "low",
        approval_check=auto_deny,
    )
    return {"task_id": completed.task_id, "state": completed.state.value, "request": completed.request, "error": completed.error}


@app.get("/api/v1/tasks/{task_id}", dependencies=[Depends(verify_auth)])
async def get_task(task_id: str) -> dict[str, Any]:
    task = ORCHESTRATOR.tasks.get(task_id)
    if not task:
        raise HTTPException(status_code=404, detail="Task not found")
    return {"task_id": task.task_id, "state": task.state.value, "request": task.request, "error": task.error}


@app.post("/api/v1/tasks/{task_id}/cancel", dependencies=[Depends(verify_auth)])
async def cancel_task(task_id: str) -> dict[str, Any]:
    task = ORCHESTRATOR.tasks.get(task_id)
    if not task:
        raise HTTPException(status_code=404, detail="Task not found")
    task.state = TaskState.CANCELLED
    await record_audit({"event": "task_cancelled", "task_id": task_id})
    return {"task_id": task.task_id, "state": task.state.value, "request": task.request, "error": task.error}


@app.get("/api/v1/plugins", dependencies=[Depends(verify_auth)])
async def list_plugins() -> list[dict[str, Any]]:
    return list(PLUGINS.values())


@app.post("/api/v1/plugins/{plugin_id}/enable", dependencies=[Depends(verify_auth)])
async def enable_plugin(plugin_id: str) -> dict[str, Any]:
    if plugin_id not in PLUGINS:
        raise HTTPException(status_code=404, detail="Plugin not found")
    PLUGINS[plugin_id]["enabled"] = True
    PLUGINS[plugin_id]["health"] = "HEALTHY"
    await record_audit({"event": "plugin_enabled", "plugin_id": plugin_id})
    return PLUGINS[plugin_id]


@app.post("/api/v1/plugins/{plugin_id}/disable", dependencies=[Depends(verify_auth)])
async def disable_plugin(plugin_id: str) -> dict[str, Any]:
    if plugin_id not in PLUGINS:
        raise HTTPException(status_code=404, detail="Plugin not found")
    PLUGINS[plugin_id]["enabled"] = False
    PLUGINS[plugin_id]["health"] = "DISABLED"
    await record_audit({"event": "plugin_disabled", "plugin_id": plugin_id})
    return PLUGINS[plugin_id]


@app.get("/api/v1/evolution/status", dependencies=[Depends(verify_auth)])
async def evolution_status() -> dict[str, Any]:
    return {"current_branch": "main", "pending_proposals": 1, "last_validation": "passed"}


@app.get("/api/v1/audit", dependencies=[Depends(verify_auth)])
async def get_audit() -> list[dict[str, Any]]:
    return AUDIT_LOG[-100:]
