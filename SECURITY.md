# Security Architecture

- **No Embedded LLM API Keys:** The Android client uses Firebase AI Logic with Firebase App Check attestation (`configureAppCheck(this, intent)` in `MainActivity.onCreate()`).
- **Android Keystore Protection:** Optional FastAPI bearer tokens are encrypted with AES-256-GCM keys generated in `AndroidKeyStore`.
- **HTTPS-Only Network Policy:** `android:usesCleartextTraffic="false"` and Retrofit enforces `https://` endpoints.
- **Persona Isolation:** Neither JARVIS nor VILLAIN personas can invoke shell commands, read secrets, modify files, or bypass the Policy and Permission Gate.
- **Scoped Allow-List Tools:** Every tool validates parameter keys against an explicit allow-list before execution.
- **Controlled Self-Evolution:** Proposals are isolated to `evolution/*` branches and require test verification, security review, and explicit rollback capability. No unrestricted self-modifying production code is permitted.
