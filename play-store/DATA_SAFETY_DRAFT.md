# Play Data Safety Draft

Use this as a draft when filling Google Play Data Safety. Confirm final answers in Play Console.

## Data collection/sharing
- **Collects data?** No (app does not collect personal data to developer servers).
- **Shares data?** No.
- **Data encrypted in transit?** Yes, HTTPS endpoints.
- **Users can request deletion?** Not applicable / no account/data stored by developer. Local data can be removed by clearing app data or uninstalling.

## Possible prompts to review
- **App activity / App interactions / Diagnostics**: Not collected by developer unless you add analytics/crash SDKs.
- **Device or other IDs**: Not collected by developer. Third-party network endpoints may receive IP/technical request data as normal HTTP traffic.

## Permissions notes
- `INTERNET`, `ACCESS_NETWORK_STATE`: fetch public update feeds.
- `POST_NOTIFICATIONS`: show update notifications.
- `RECEIVE_BOOT_COMPLETED`: reschedule checks after reboot.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `WAKE_LOCK`: background reliability; sensitive for Play policy - justify or remove.
