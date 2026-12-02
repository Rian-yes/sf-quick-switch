# Secure Folder Quick Switch (`nocom.rian.sfquickswitch`)

LSPosed module (libxposed API 102) that restores Samsung's **Quick switch to Secure Folder** feature: double-pressing the power/side button toggles between the User 0 and Secure Folder (`150`–`159`) versions of the currently foregrounded app.

## Requirements

- A rooted Samsung device with compatible LSPosed manager (`libxposed` API 102)
- Samsung One UI 4+ device
- Samsung Secure Folder enabled

## Install

1. Install the APK (`app-release.apk`).
2. In LSPosed, enable **Secure Folder Quick Switch** and select the scopes: **System Framework (`system`)**, **Settings (`com.android.settings`)**, and **Secure Folder (`com.samsung.knox.securefolder`)**.
3. Reboot.
4. Open **Settings → Advanced features → Side button → Double press** and select **Quick switch to Secure Folder**.

## How It Works

1. **`com.android.settings` (`hookSettings`)**
   - Hooks `*QuickSwitchToSecureFolderSupported*` methods in `FunctionKeyInfo`, `FunctionKeySettings`, and `UsefulfeatureUtils` to return `true`.
   - Restores the native **Quick switch to Secure Folder** radio button (`function_key_config_doublepress_type = 3`) in **Settings → Advanced features → Side button → Double press**, keeping **Open app** (`type = 2`) free for other apps.

2. **`system` / `system_server` (`hookSystemServer`)**
   - Hooks `com.android.server.policy.SideKeyDoublePress.launch` (dynamically matching `launch` across One UI versions) to launch `com.samsung.knox.securefolder/.quickswitch.QuickSwitchActivity` when `function_key_config_doublepress_type == 3`.
   - Hooks `com.android.server.wm.ActivityTaskManagerService.startActivityAsUser` to record the top non-Secure-Folder task (`package:userId`) into `Settings.Global` (`sf_quick_switch_top`) across all users.

3. **`com.samsung.knox.securefolder` (`hookSecureFolder`)**
   - Hooks `QuickPreferenceData.isVisible()` to return `true`.
   - Hooks `QuickSwitchActivity.startLauncherActivity()` to read `sf_quick_switch_top`, dynamically detect the Secure Folder user ID (`150`–`159`), toggle between User 0 and Secure Folder, and launch the counterpart app via `Context.startActivityAsUser` (or show `"This app has no counterpart app in other user"` if not installed in the target user).

## Verified Environment
- **Device**: Samsung Galaxy A35 (Android 14 / One UI 6, Secure Folder user `154`)
- **Framework**: LSPosed (libxposed API `102.0.0`)

## Build

```powershell
.\gradle.bat assembleRelease
```

## Notes
- KnoxPatch is needed for this module to actually work as secure folder breaks when rooting samsung devices.
- Temporary root methods like dirtyfrag, ghostlock and timerroot works for this app.

## License

Licensed under the [MIT License](LICENSE).
