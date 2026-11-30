# Privacy Policy / Политика конфиденциальности

**DotaUpdater** (package `com.example.dotanotify`) does not collect, store, or share personal user data.

## Data the app processes

- **Network requests**: the app requests public Dota 2 update data from Steam Web API and, optionally, a user-configured JSON feed URL. These requests are made only to provide update notifications.
- **Local storage**: app settings (language, theme, JSON URL), last check status, and event history are stored locally on the device using Android SharedPreferences.
- **Notifications**: the app uses Android notifications to inform the user about detected updates.

## Data the app does not collect

- No account registration.
- No analytics or advertising SDKs.
- No location, contacts, camera, microphone, or file access.
- No personal data is sent to the developer.

## Third-party services

The app may connect to:
- `https://api.steampowered.com/` and related Steam endpoints for public Dota 2 news/build information.
- A JSON URL configured by the user (by default, the project's GitHub raw file).

These services may process technical data such as IP address according to their own privacy policies.

## Contact

For privacy questions, open an issue: https://github.com/laminat128/dota-update-notifier/issues
