# ChargeX 2.0

A native Java Android battery dashboard with a minimal dark/green UI.

## Included
- Live battery percentage, charging state, current, voltage and temperature (where exposed by the device)
- Estimated battery-side power (current × voltage), not guaranteed charger output
- Target-charge alert while the app is open
- Ongoing charging notification while the app is open
- Basic home-screen battery widget
- Shortcuts to Android overlay and usage-access settings
- Battery condition label when Android reports it

## Important Android limitations
- A normal third-party app cannot force a hardware charge cutoff at a chosen percentage.
- A reliable battery-health capacity percentage is not exposed on every Android device. ChargeX displays the reported condition rather than inventing a health percentage.
- Apps cannot replace the system Always-On Display on all devices. The AOD item explains this limitation; it does not enable a true system AOD.
- Background alerts after the app is closed/rebooted need additional battery-optimization and background-execution handling; this starter build's target alert is active while the app is running.
- Widget refresh timing is controlled by Android and may be throttled.

## Build on GitHub using a phone
1. Create a GitHub repository and upload the contents of this ZIP (not the ZIP itself).
2. Open the repository's Actions tab.
3. Select `Build ChargeX APK` and tap `Run workflow`.
4. When complete, open the workflow run and download the `ChargeX-debug-apk` artifact.
5. Extract the artifact ZIP to get `app-debug.apk`.

The workflow uses a free GitHub-hosted runner subject to GitHub account usage limits.
