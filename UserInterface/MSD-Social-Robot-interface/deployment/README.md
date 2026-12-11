# Scheduled collection on the Jetson

The Kotlin/JVM updater needs Java 17+ and internet on the Jetson. The tablet remains offline between transfers. These are deployment templates; nothing has been installed on a Jetson from this workspace.

Run `run-campus-updater.sh --output DIRECTORY --due` to fetch only sections whose deadline has passed. Dynamic data is due after one day; map places and academic dates after seven days. Failed/retained sections are retried at the next check. The known missing menu capability does not cause an immediate retry loop. A no-op check performs no network requests and leaves data timestamps unchanged.

The user-level systemd timer checks hourly, includes a startup check, and catches up after missed calendar runs. An hourly check usually does not collect anything; it lets a failed daily collection recover sooner. See the [official systemd timer documentation](https://www.freedesktop.org/software/systemd/man/latest/systemd.timer.html) for `OnCalendar`, `OnStartupSec` and `Persistent` behavior.

## Deployment procedure for a Linux maintainer

1. Copy the portable updater so its launcher is at `~/rit-campus-updater/run-campus-updater.sh` and its JARs are in `~/rit-campus-updater/lib/`. Make the launcher executable. Verify `java -version` reports 17 or newer.
2. Run one manual collection: `~/rit-campus-updater/run-campus-updater.sh --output ~/.local/share/rit-campus-data`. Inspect its report and the dated information.
3. Copy the supplied `.service` and `.timer` files into `~/.config/systemd/user/` for the account that owns the updater/data.
4. Run `systemctl --user daemon-reload`, then `systemctl --user enable --now rit-campus-update.timer`.
5. Inspect `systemctl --user list-timers` and `journalctl --user -u rit-campus-update.service`. Confirm a real collection and a no-op due check on the Jetson.
6. For operation without a logged-in desktop session, have the Jetson administrator configure user lingering or convert the template to the team's managed system service. This account/boot policy has not been assumed or changed here.

Exit 2 means the JSON was saved with an incomplete/failed operational section; the service deliberately reports failure for investigation. It does not discard previous usable data. The next timer check retries. Exit 1 means no package was published.

The update timer collects data on the robot. The tablet can download that saved copy through the HTTPS bridge, or import `campus-data.json` manually. See [pairing and bridge setup](../docs/ROBOT_CONNECTION.md). The separate `rit-campus-bridge.service` template starts the LAN bridge after identity setup; copy it to the same user service directory and enable it only after a manual connection test. Its example paths must match the updater distribution and identity setup. It does not start the test adapter or the real AGX application.

These templates are uninstalled. They do not configure the router, firewall, tablet Wi-Fi, USB charging or actual AGX application. Review storage use of source recordings periodically; automatic evidence deletion is not enabled.
