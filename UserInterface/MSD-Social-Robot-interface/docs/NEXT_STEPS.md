# Remaining work

## AGX integration

- Connect the AGX conversation application's typed input and text/status output to the documented adapter protocol.
- Deploy the bridge, configure a stable network address, pair the physical tablet and verify data updates over the robot router.
- Test visitor reset, cancellation, reconnection and response timing with the actual model.
- Restore subtitle navigation only after verifying readable captions, speech timing and stale-text removal.

## Deployment and maintenance

- Complete the final Android regression suite and physical mounting, charging, accessibility and restart checks.
- Configure dedicated-device/kiosk restrictions before unattended use. Restrict browser and settings access and provide a controlled maintenance exit.
- Install and verify the backend update timer. Tablet downloads currently require an Admin action.
- Maintain source-specific parsers as campus websites change. Full dining menus require a supported source; shuttle service validity needs verification before adding next-departure calculations.

The current scope does not include robot navigation or motor control. See [API and scraping handoff](API_AND_SCRAPING_HANDOFF.md) for implementation details and [validation](VALIDATION.md) for recorded test coverage.
