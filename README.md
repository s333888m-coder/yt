# YTProLite (Lightweight Kotlin YouTube Client)

## Features Included
1. **Lightweight Kotlin Android App**: Native Android WebView + Material 3 Dark UI.
2. **5-Method Toggleable Ad Blocker**:
   - **Method 1**: Network & Host Ad-Server Blocker
   - **Method 2**: CSS Cosmetic Hider (Banners, Companion, Shorts ads)
   - **Method 3**: JS Video Ad Auto-Skip & 16x Fast-Forwarder
   - **Method 4**: Player JSON / Fetch Ad-Slot Stripper
   - **Method 5**: Anti-Adblock Popup & Overlay Killer
   - Plus **Background Audio Playback** toggle.
3. **5 Live Multi-Profiles Simultaneously**:
   - Top bar has `P1` to `P5` pills (long-press any pill to rename).
   - Uses `androidx.webkit` Multi-Profile isolation so all 5 Google/YouTube logins remain active simultaneously with zero-reload instant switching.
4. **Instant Quick Reply Dock**:
   - Tap the Reply icon on the bottom bar to type or tap a 1-click quick reply template using the currently active profile.
5. **Real-Time Alerts with Custom Beep Sound & Optional Voice**:
   - **New Video**: `New Video - [Channel Name]` + Beep sound
   - **Live Stream**: `LIVE NOW - [Channel Name]` + Urgent triple-beep sound
   - **Comment Reply**: `Reply - [Channel Name]` (with active Profile name + Quick Reply button)
   - **Blue Dot / Active Status**: `Online - [Channel Name]` + Beep sound

## GitHub Actions se APK Kaise Banayein (3 Steps)
1. GitHub par ek naya Repository banayein (Public ya Private).
2. Is ZIP ko unzip karein aur saari files (including `.github/workflows/build-apk.yml`) repo ke root me upload/push kar dein.
3. GitHub ke **Actions** tab me jayein -> **Build YTProLite Android APK** workflow automatically run hoga (ya manually **Run workflow** dabain) -> Complete hone par **Artifacts** section se `YTProLite-Debug-APK` download karke Android phone me install kar lein!
