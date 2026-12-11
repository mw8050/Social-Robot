# API and scraping handoff

Project: MSD Social Robot interface. Project author: Zack Harji, Team 28173.

## Data flow
Public RIT sources → Kotlin collectors → validated JSON package → HTTPS bridge → tablet offline storage. The backend is intended for the AGX; it can also run on a development computer. The tablet joins the robot router over Wi-Fi. USB-C is not used as a network transport by this implementation.

## Collection
jsoup retrieves and parses HTML. Kotlin serialization decodes JSON and writes the shared package. Map data is extracted from embedded website data; dining hours use the public website’s undocumented JSON endpoint; location detail pages supply descriptions; shuttle route pages supply HTML timetables; event listings and detail pages supply dated occurrences; academic-calendar tables supply term dates. These are source-specific collectors, not an LLM browsing service or a guaranteed official RIT API contract.

The collectors preserve URLs, successful retrieval dates, coverage dates, warnings and availability. Missing menus remain unavailable. They do not infer live bus arrivals or dining closures from university holidays. Network requests have timeouts, bounded sizes and host restrictions. Saved source recordings support repeatable parser tests.

A validated staging file is read back before atomic replacement of the JSON package. Failed sections retain previous usable data and its original freshness. A file lock prevents simultaneous writers. The report distinguishes partial collection from success; a successful run does not imply full menus exist.

## Scheduling and sync
The systemd timer checks hourly. `--due` refreshes only due sections: generally daily for dining, shuttles and events, weekly for places and academic dates. Timer/service files are templates requiring operator installation. They update the backend copy, not the tablet automatically.

Admin offers Download saved copy or Update campus information. The latter starts an asynchronous collection job and polls its progress before downloading. Cancelling the tablet wait does not cancel backend collection. Invalid or failed downloads preserve the tablet’s saved copy.

## HTTPS API
All endpoints use HTTPS and JSON. Credentials are bearer tokens in the Authorization header, never URLs. Tablet and AGX-adapter permissions are separate. Pairing imports the expected certificate and server identity; the tablet stores credentials encrypted using Android Keystore. An Admin PIN protects local settings and is separate from API authentication.

| Endpoint | Purpose |
| --- | --- |
| GET /v2/health | Server identity and adapter availability |
| GET /v2/campus-data | Download validated campus package (20 MB maximum) |
| POST /v2/refresh | Start/reuse a collection job with an empty JSON object |
| GET /v2/refresh | Read collection progress/result |
| POST /v2/session/open | Open/reuse a visitor session |
| POST /v2/session/ask | Send a typed question with sessionId, requestId and text |
| POST /v2/session/poll | Retrieve replies, statuses and revision |
| POST /v2/session/reset | Clear the visitor session |
| POST /v2/adapter/work | AGX adapter heartbeat and pending work |
| POST /v2/adapter/event | AGX replies, captions and statuses |

See `core/.../ConversationProtocol.kt` for exact models and `docs/ROBOT_CONNECTION.md` for deployment and examples. Common errors: 400 invalid input, 401 authentication/role failure, 409 session or request conflict, 413 excessive size, 415 wrong content type, 503 unavailable.

## AGX integration and deferred subtitles
The AGX owns microphone input, inference and speech. Its adapter polls work and posts ordered events. Request IDs prevent duplicate execution; session IDs prevent one visitor receiving another visitor’s response. The adapter must reset/cancel its own model context on visitor changes. The included test adapter is explicitly labeled TEST MODE and is not an AI assistant.

Subtitle code remains in `RobotConversationScreens.kt`, `OfflineCampusViewModel.kt` and the shared conversation protocol. Its user entry point and rendering route are removed from `OfflineCampusApp.kt` for submission. To restore it, reconnect the button and route, then run real-device tests for caption replacement, disconnection, visitor reset, text scaling and speech timing. Re-enable subtitle UI coverage when restoring the feature, and run the full Android suite against the updated interface.

## Maintaining this system
Keep identity directories private. Renew expiring certificates and regenerate pairing if server identity changes. Check source URLs and update parser fixtures when websites change. Run core/backend tests, Android UI checks and a fresh collection before distribution. Document actual hardware results separately from emulator/test-adapter results.

## Handoff status: demo only, real AGX integration incomplete
The delivered tablet application was completed to support a supervised public demo, not a fully integrated or unattended robot deployment. Robot subtitles are unfinished and disabled in the submission UI. The actual AGX conversation application has not been correctly connected and verified end to end with the tablet. Emulator/test-responder success must not be described as successful real-AGX integration.

Likely remaining integration work:
1. Identify the AGX conversation application's input function and its generated text, speech and status outputs.
2. Install the JVM bridge on the AGX and configure a stable address reachable from the tablet on the robot router. Verify HTTPS pairing and credentials on the physical hardware.
3. Implement the adapter: forward typed questions to the model and return responses/statuses using the documented session and event formats. Handle duplicate requests and clear or cancel model work when visitors change.
4. For subtitles, send readable text updates alongside speech, restore the hidden UI entry point and route, and verify timing, large-text layout, stale-caption removal and reconnection.
5. Test the complete system after reboot and network interruption. Record actual results and startup instructions for the next operator.

Device security also remains unfinished. Android navigation, browsers, other apps and settings may still be accessible. The app PIN and HTTPS protection do not provide kiosk lockdown. A future team should select and configure dedicated-device management with an app allowlist, controlled administrator exit, browser/external-link restrictions and startup recovery. Remove test tooling, disable USB debugging after installation, and protect operator credentials. Test these controls physically before leaving the robot unattended; simple full-screen display is not sufficient.
