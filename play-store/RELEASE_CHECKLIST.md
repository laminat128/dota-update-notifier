# Play Market Release Checklist

## Done in repo
- [x] MIT LICENSE added.
- [x] PRIVACY_POLICY.md added.
- [x] RU/EN store listing drafts added.
- [x] Release build signs with a stable keystore in GitHub Actions.
- [x] Version bumped to 1.6a (versionCode 27). Dota-style scheme: `1.6` → `1.6a` → `1.6b` → `1.7`. +0.1 for major additions/big fixes, letter for minor changes.
- [x] Persistent background check service added (`foregroundServiceType="dataSync"`).

## Required before Play Console upload
- [ ] **Change package name/applicationId** from `com.example.dotanotify` to a unique owned id, e.g. `com.laminat128.dotaupdater`. `com.example.*` is not suitable for Play release.
- [ ] **Create/reuse a permanent Play upload keystore** and keep it backed up securely. Losing it blocks future updates.
- [ ] **Build AAB** (`:app:bundleRelease`) for Play Console; APK is for direct distribution.
- [ ] **Set target/compile SDK** to current Play-required levels at release time.
- [ ] **Create Play Console app**: app name, default language, app/game, free/paid.
- [ ] **Privacy policy URL**: host `PRIVACY_POLICY.md` (GitHub raw/page is enough) and add to Play Console.
- [ ] **Data safety form**: declare no data collected/shared; note network requests to Steam/GitHub if prompted.
- [ ] **Content rating**: complete questionnaire (expected Everyone/low risk; confirm in console).
- [ ] **Ads declaration**: no ads.
- [ ] **App access**: all functionality available, no login.
- [ ] **Target audience & content**: not designed for children unless you complete child policy requirements.
- [ ] **Foreground service / background work declaration** if Play requests justification for background checks/notifications; explain user-visible update notifications.
- [ ] **Foreground service type `dataSync`**: declare it in Play Console and explain periodic update checks. On Android 15 a `dataSync` FGS is limited to ~6 hours per 24 hours; WorkManager and the alarm remain as fallback.
- [ ] **Permissions review**: justify `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` carefully; Play may restrict this permission. Consider removing before store release and relying on user-managed battery settings.
- [ ] **Store assets**: 512x512 icon, 1024x500 feature graphic, phone screenshots, short/full descriptions, contact email/site.
- [ ] **Trademark disclaimer** in listing: unofficial fan app, not affiliated with Valve/Steam/Dota 2.

## Recommended technical changes for Play
- Remove `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` and `WAKE_LOCK` if not strictly needed; use WorkManager/JobScheduler only.
- Add `android:exported`/intent filters audit (already present).
- Add privacy policy link inside app settings.
- Consider minifying release and adding ProGuard/R8 rules.
- Add crash reporting only with consent and data safety disclosure.
