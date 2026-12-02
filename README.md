# Secure Folder Quick Switch

LSPosed module (libxposed API 102) that restores Samsung's **Quick switch to Secure Folder** feature: double-pressing the power/side button toggles between the User 0 and Secure Folder (User 154) versions of the currently foregrounded app.

## How It Works

1. **`com.android.settings` (`hookSettings`)**
   - Hooks `*QuickSwitchToSecureFolderSupported*` methods in `FunctionKeyInfo`, `FunctionKeySettings`, and `UsefulfeatureUtils` to return `true`.
   - Restores the native **Quick switch to Secure Folder** radio button (`function_key_config_doublepress_type = 3`) in **Settings → Advanced features → Side button → Double press**, keeping **Open app** (`type = 2`) free for other apps.

2. **`system` / `system_server` (`hookSystemServer`)**
   - Hooks `com.android.server.policy.SideKeyDoublePress.launch(PhoneWindowManagerExt, KeyEvent, boolean)` to launch `com.samsung.knox.securefolder/.quickswitch.QuickSwitchActivity` when `function_key_config_doublepress_type == 3`.
   - Hooks `com.android.server.wm.ActivityTaskManagerService.startActivityAsUser` to record the top non-Secure-Folder task (`package:userId`) into `Settings.Global` (`sf_quick_switch_top`) across all users.

3. **`com.samsung.knox.securefolder` (`hookSecureFolder`)**
   - Hooks `QuickPreferenceData.isVisible()` to return `true`.
   - Hooks `QuickSwitchActivity.startLauncherActivity()` to read `sf_quick_switch_top`, toggle `targetUserId` between `0` and `154`, and launch the counterpart app via `Context.startActivityAsUser` (or show `"This app has no counterpart app in other user"` if not installed in the target user).

## Compatibility
- **Android / One UI**: Theoretically Android 12+ (One UI 4+ through One UI 8 / Android 16) on Samsung Galaxy devices.
- **Framework**: LSPosed (`libxposed` API 100–102).
- **Dynamic Detection**: Automatically detects the Secure Folder user ID (`150`–`159`) and dynamically matches `SideKeyDoublePress.launch` across One UI versions.

## Verified Environment
- **Device**: Samsung Galaxy A35 (Android 14 / One UI 6, Secure Folder user `154`)
- **Framework**: LSPosed (libxposed API `102.0.0`)

## Build
```powershell
.\gradle.bat assembleDebug
adb install -r --user 0 app\build\outputs\apk\debug\app-debug.apk
```
