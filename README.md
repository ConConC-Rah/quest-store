# Quest Store

A 2D-window app store for Meta Quest that reads `catalog.json` from this repo.

## Add an app
1. Make a Release on this repo (or anywhere public) and attach the `.apk`.
2. Add an entry to `catalog.json`:
```json
{ "name": "My App", "package": "com.example.myapp", "description": "...",
  "version_code": 1, "version_name": "1.0",
  "apk_url": "https://github.com/ConConC-Rah/quest-store/releases/download/<tag>/MyApp.apk" }
```
3. Hit **Refresh** in the store. Raise `version_code` to push an update.

`package` and `version_code` must match the APK, or the store will keep showing Update.

## Updating the store itself
Push code to `main` and Actions builds and releases `QuestStore.apk`. Then bump the store's `version_code` (in `app/build.gradle` and `catalog.json`).
