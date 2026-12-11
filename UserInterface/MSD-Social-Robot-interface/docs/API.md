> Historical 0.2 demonstration reference. For the current 0.4 app, use CONNECTED_PREVIEW.md and ROBOT_CONNECTION.md. Old scripted replies, sample menus and simulated movement do not describe the current entry point.

# Proposed demo API, version 1

This is a new development contract, not a recovered Jetson API. The optional server has no persistent state, robot connection or physical actuation.

Default origin: `http://127.0.0.1:8080`. JSON responses use UTF-8 and `Cache-Control: no-store`.

| Method | Path | Response |
| --- | --- | --- |
| GET | `/health` | `status`, `mode: demo`, `schemaVersion: 1` |
| GET | `/v1/catalog` | Shared `CampusCatalog`: places, dining, shuttles, resources |
| GET | `/v1/robot/status` | Fixed, explicitly simulated robot status |
| POST | `/v1/assistant/query` | Scripted `AssistantReply` with optional screen/place suggestion |

Example:

```sh
curl http://127.0.0.1:8080/v1/assistant/query \
  -H 'Content-Type: application/json' \
  -d '{"message":"Where is the library?"}'
```

Request message must be nonblank and at most 500 characters. Request body is limited to 4096 bytes. Replies never trigger navigation or motion automatically. The visitor chooses any returned screen action.

Errors have `code` and `message`. Codes use 400 for invalid JSON/message, 404 for unknown endpoints, 405 for unsupported methods, 413 for oversized bodies, 415 for unsupported content type and 500 for unexpected failures.

`DEMO_PORT` overrides the port. `DEMO_HOST` can deliberately change the bind address for a trusted development environment. Do not expose this fixture publicly: it has no authentication, per-client rate limiting or hardened request timeout policy.

`HttpServices` in the Android app is an optional HTTPS-only adapter for these catalog/assistant routes. It is not activated in the default APK. To test the adapter against the local HTTP fixture, provide a development TLS reverse proxy with a trusted certificate; do not disable global TLS verification or cleartext restrictions. For tomorrow's tablet demo, use the built-in services.

Before production integration, agree with the team on schema evolution, authentication, device enrollment, state freshness, telemetry heartbeat, command IDs, acknowledgments and fault semantics. Add a WebSocket adapter only when a real state stream contract exists. Never infer CAN, ROS or navigation endpoint definitions from this demo.

## September 30 catalog addition

Dining locations include an optional `sampleMenu` array with `name`, `description`, and `category` strings. These entries are fictional demonstration content; `isDemo` remains true. The new field defaults to an empty list when absent. Visitor plans remain session-only application state and are not sent to this API.
