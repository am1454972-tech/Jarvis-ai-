# JARVIS-VILLAIN AI

Autonomous dual-persona Android AI agent platform featuring **JARVIS Mode** (cyan tactical precision) and **VILLAIN Mode** (crimson strategic analytics), strict separation between persona and execution layers, Policy & Permission Gates, Room persistence, Android Keystore credential storage, Firebase AI Logic (zero embedded API keys), and a companion FastAPI + Termux backend scaffold.

## Architecture

```
PERSONA LAYER (JARVIS / VILLAIN)
      ↓
CONVERSATION CONTROLLER
      ↓
TASK PLANNER (Gemini Structured JSON)
      ↓
POLICY & PERMISSION GATE (Human-in-the-loop approvals)
      ↓
EXECUTION ORCHESTRATOR (State machine + Mutex + Retries)
      ↓
SCOPED TOOL REGISTRY (Allow-listed params)
      ↓
RESULT VERIFICATION → AUDIT LOG → PERSONA RESPONSE
```

## Quickstart (Termux)

```bash
bash scripts/termux_setup.sh
bash scripts/health_check.sh
bash scripts/build_android.sh
```

See `SECURITY.md` for isolation invariants and secret-handling rules.
