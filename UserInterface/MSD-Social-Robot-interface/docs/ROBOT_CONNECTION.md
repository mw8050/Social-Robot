# Robot connection — 0.4 preview

This connection carries campus updates, typed questions, robot text and robot statuses. It does not run the language model, listen to the tablet microphone, speak on the tablet or control movement. Real AGX integration still needs the AGX application's input/output adapter. The included test adapter always identifies itself as a scripted test on the tablet.

## Network and pairing

The tablet joins the robot router's Wi-Fi. The AGX also connects to that router and has internet access for campus collection. USB-C can remain physically connected; its charging behavior needs a hardware check. This implementation does not assume USB networking.

Use a stable router reservation or hostname for the AGX. Setup creates a unique HTTPS certificate and two independent random credentials: one for tablets, one for the AGX software adapter. The tablet imports only its own credential and the robot certificate. Android keeps the pairing encrypted with an Android Keystore key. It verifies both the certificate and the hostname; there is no cleartext or certificate-check bypass.

The robot identity directory contains private keys and access credentials. Keep it out of source archives, shared slides and screenshots. Transfer `tablet-connection.json` to the intended tablet privately, import it through Admin, then remove the transferred file. Forgetting a robot clears the tablet's stored credential; it does not revoke a copied file. To revoke compromised credentials, generate a new identity in a new directory and re-pair the tablet. Certificates expire after 365 days; plan renewal before then. A changed IP/hostname also needs an identity with the correct name and re-pairing.

## Start the bridge on the AGX

Requires Java 17+ with `keytool` for setup. After `:backend:installDist`, distribute `backend/build/install/backend/lib/` beside `run-robot-bridge.sh`, `run-campus-updater.sh` and `run-test-adapter.sh`. Build outputs must not be replaced while their server process is running. Stop it first, install the new distribution, then restart.

Example on Linux, replacing the example IP with the AGX's reserved address:

```sh
./run-robot-bridge.sh setup --directory ~/.local/share/rit-robot-identity \
  --host 192.168.50.10 --port 8443 --data ~/.local/share/rit-campus-data
./run-robot-bridge.sh serve --directory ~/.local/share/rit-robot-identity --bind 0.0.0.0
```

Setup refuses to overwrite an existing identity. Serving defaults to loopback; `--bind 0.0.0.0` deliberately permits LAN access. Restrict port 8443 to the robot's local network in the host/router configuration. Internet-facing hosting is outside this preview. Do not forward this port through the router to the internet.

Collect a campus package first, or copy the validated package to the configured data directory. Use the Linux timer in `deployment/` for ongoing daily/weekly collection. That timer updates the robot's copy. The tablet receives it when an administrator taps Sync; automatic background tablet downloads are not enabled yet.

## On the tablet

1. Connect to the robot's Wi-Fi. Open the small Admin gear and set or enter the PIN.
2. Choose **Connect robot** and select its connection file. A successful identity check saves the pairing.
3. Choose **Download saved copy** to transfer the robot's existing package quickly. Or choose **Update campus information** to have the robot collect public sources first; this can take several minutes.
4. Check source dates and warnings. A partial refresh keeps previous information where possible. Missing full menu data remains labeled unavailable.
5. Close Admin. Campus information stays available with Wi-Fi off. Assistant and Subtitles require the local robot connection, though they do not require internet if the AGX model runs locally.

Admin locks after two minutes without interaction. An authorized download can finish after Admin closes. Reopen/unlock to see progress or stop the tablet's wait. Stopping a tablet wait does not cancel a collection already running on the AGX. If the final atomic save has already begun, it finishes so the on-screen and stored copies stay consistent. Collection is serialized, uses the same atomic file store as the scheduled updater, and repeated refresh taps are rate-limited. Failed connections, rejected files and outdated packages preserve the tablet's last usable information.

## Test the conversation path without AGX software

Run the explicit test adapter on the same machine as the bridge:

```sh
./run-test-adapter.sh --directory ~/.local/share/rit-robot-identity
```

Open Ask the Assistant, type a question and send it. The response confirms transport only and the screen displays **TEST MODE**. Open Subtitles to see a test caption. Stop the test process; within approximately ten seconds the tablet should show the assistant disconnected. Do not run the test adapter alongside a real AGX adapter. This preview supports one adapter and one visitor tablet per robot.

## Adapter contract for the AGX developer

All endpoints use HTTPS and JSON. Credentials belong in the `Authorization: Bearer …` header, never a URL. Tablet and adapter credentials have separate endpoint permissions. The intended AGX adapter can be written in the AGX application's existing language; it need not be Kotlin. The bridge and tablet remain Kotlin.

| Endpoint | Role | Request / response |
|---|---|---|
| `GET /v2/health` | Tablet | Robot identity and real-AGX availability (false for the test adapter) |
| `GET /v2/campus-data` | Tablet | Validated schema-v2 campus package, maximum 20 MB |
| `POST /v2/refresh` | Tablet | Empty JSON object; starts or returns current collection job |
| `GET /v2/refresh` | Tablet | Collection progress and result |
| `POST /v2/session/open` | Tablet | `VisitorSession`; creates/reuses its UUID and returns snapshot |
| `POST /v2/session/poll` | Tablet | `VisitorSession`; current text, statuses and replies with an ordered snapshot revision |
| `POST /v2/session/ask` | Tablet | `TypedQuestion`; accepts one pending question per session |
| `POST /v2/session/reset` | Tablet | `VisitorSession`; clears only that session |
| `POST /v2/adapter/work` | AGX adapter | `AdapterHeartbeat`; current session and pending question |
| `POST /v2/adapter/event` | AGX adapter | `AdapterEvent`; ordered caption/status/reply update |

Exact JSON fields and defaults are in `core/.../ConversationProtocol.kt`. UUIDs are canonical lowercase strings. A question includes `sessionId`, `requestId` and `text` (1–500 characters). The adapter polls work about once a second, setting `testMode=false` for real AGX output. Keep heartbeats running while inference is in progress. Work can repeat until completion: deduplicate by request ID and never start the model twice for the same request. The same request ID with different text is rejected.

Each event has `sessionId`, a positive increasing `sequence`, `kind`, `text` and optionally `requestId`. Sequence starts over for a new session. Kinds are `caption`, `status`, `answer`, `error`. Status values are `idle`, `listening`, `thinking`, `speaking`. Caption text replaces the current visible caption; coalesce the model's tokens into readable phrases. Answers/errors require the pending request ID. Text is plain text, limited to 4,000 characters. Duplicate/older sequences are ignored. Late events for old sessions or completed requests are rejected.

When `work.sessionId` changes or becomes null, stop/cancel old generation if the AGX permits it, clear its conversation context and discard subsequent old output. The bridge rejects late text but cannot itself cancel an unknown AGX inference engine. A disconnected adapter is detected after ten seconds without a heartbeat. A question times out after 90 seconds. These are preview defaults to review against measured AGX response times.

Conversation text is memory-only: no transcript files or logs. Each session allows at most 20 turns. Reset clears the tablet immediately, requests server cleanup and rejects late replies locally. The bridge expires abandoned sessions after three minutes, checked every second. The visitor UI resets after five minutes of inactivity unless Presentation mode is on. Leaving Assistant/Subtitles pauses tablet polling; returning after server expiry begins a new conversation. A network failure hides stale captions and disables sending until the connection returns.

HTTP 400 means invalid input, 401 means wrong role/credential, 409 means expired session/pending or finished request/conflict, 413 means oversized input, 415 means wrong content type, and 503 means unavailable. Do not blindly retry a question with a new request ID after an uncertain response: poll the existing session first. The tablet retains the draft and explains that the request may already be responding.

## What still needs hardware and AGX access

Map existing AGX model inputs, partial/final text and statuses into this contract. Verify context reset, cancellation, language handling, speech/text alignment, output-length limits and expected response times. Test the reserved address, Wi-Fi recovery, boot startup, charging, TLS renewal, touch/font sizing and screen-reader behavior on the Lenovo. The emulator proves the tablet/bridge transport; it does not prove the unknown AGX application or the physical robot network.
