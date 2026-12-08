# Quest Store

A store for Meta Quest (and phones) that reads `catalog.json` from this repo.
The store updates itself automatically when a new build is published.

## Add an app
1. Make a Release (untick "Set as latest release") and attach the `.apk`.
2. Put a square icon PNG in `icons/`.
3. Add an entry to `apps` in `catalog.json`:
```json
{ "name": "My App", "package": "com.example.myapp", "developer": "Me",
  "tagline": "Short headline for the banner", "description": "...",
  "device": "vr", "category": "game", "featured": false,
  "version_code": 1, "version_name": "1.0",
  "icon_url": "https://raw.githubusercontent.com/ConConC-Rah/quest-store/main/icons/myapp.png",
  "banner_url": "", "screenshots": [],
  "apk_url": "https://github.com/ConConC-Rah/quest-store/releases/download/<tag>/MyApp.apk" }
```
- `device`: `vr`, `phone` or `both`
- `category`: `game` or `app`
- `package` and `version_code` must match the APK. Raise `version_code` to push an update.

## Updating the store itself
Push code to `main`. Actions builds `QuestStore.apk`, releases it, and bumps `store.version_code`
in the catalog, so every installed store updates itself next time it opens.
