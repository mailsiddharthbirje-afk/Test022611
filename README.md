# FamilyGuard — family device management for Android

One app, two roles:

* **Parent phone**: see every family device and control it remotely.
* **Managed device**: runs a background service that carries out the parent's commands and reports status.

Commands travel through **Firebase Firestore**. Each family's data is stored under the parent's account, and only that account can read or write it (`firestore.rules`).

## What it can do

| Area | Feature | Notes |
|---|---|---|
| Location | Turn location **on/off**, lock location settings | Android 11+ |
| Network | Turn Wi‑Fi on/off; lock **mobile data / network settings**, Wi‑Fi settings, airplane mode | See limits below |
| Power | **Lock now**, **restart** | See limits below |
| Emergency | **Locate now** (GPS + open in Maps), **ring loudly** even on silent, **lock with a lock-screen message** | |
| Apps | List apps, **install / update from an https APK link** (optional SHA‑256 check), **uninstall**, **block/unblock** (hide) | Silent, no prompt on the device |
| Updates | System update policy: install immediately, night window (2–5 AM), postpone 30 days, default; shows pending OS updates | |
| Safety | Block factory reset, safe mode, adding users, USB debugging, clearing app data | |
| Exit | **Release device**: clears all restrictions and gives up device-owner management | |

### Android limits (no third-party app can do these)
* **Mobile data on/off**: Android has no public API for it. FamilyGuard can *lock* the mobile-network settings so they can't be changed.
* **Power off**: not available to apps. Restart is.
* **Live screen viewing/control**: Android requires the person on the device to approve screen capture every time. It is not built in. For a consented remote-help session, use a tool built for it, such as TeamViewer QuickSupport or AnyDesk.

### Transparency (by design)
The managed person always knows the device is managed:
* there is a permanent "Managed by your family" notification;
* the lock screen shows a managed-device message;
* each remote action (locate, ring, install, setting change…) shows a notification;
* the app's own screen lists exactly what the parent can do.

## Setup

### 1. Firebase (once, ~10 minutes)
1. Create a project at <https://console.firebase.google.com>.
2. Add an **Android app** with package name `com.clusterguard.app`. Download `google-services.json` into `app/`.
3. **Authentication** → Sign-in method → enable **Email/Password**.
4. **Firestore Database** → create database → **Rules** tab → paste the contents of `firestore.rules` → Publish.

### 2. Build
```bash
./gradlew assembleDebug          # APK in app/build/outputs/apk/debug/
```
You can also open the folder in Android Studio and press Run.

GitHub Actions builds an APK on every push (`.github/workflows/android.yml`). To make that APK work with your Firebase project, add your `google-services.json` contents as a repository secret named `GOOGLE_SERVICES_JSON`. Without it, CI uses a placeholder config: the build compiles, but the APK can't connect.

### 3. Parent phone
Install the APK → **Use as parent** → **Create family account** (email + password).

### 4. Provisioning: make FamilyGuard the device owner on each family phone
Device owner is what lets the app change system settings. Android allows it **only on a phone with no accounts added yet**, which in practice means a new or factory-reset phone. You need the phone in hand for this one-time step.

**Option A: USB / adb (simplest)**
1. Factory-reset the phone, or start with a new one. In the setup wizard, **skip adding a Google account**.
2. Enable Developer options → USB debugging. Connect to a computer with [platform-tools](https://developer.android.com/tools/releases/platform-tools).
3. Run:
   ```bash
   adb install app-debug.apk
   adb shell dpm set-device-owner com.clusterguard.app/com.familyguard.app.admin.FamilyAdminReceiver
   ```
4. Now add the Google account and finish setting up the phone normally.

**Option B: QR code (no computer on the phone side)**
On a freshly reset phone, tap the welcome screen 6 times to open the QR provisioning scanner. Scan a QR code made from JSON like this:
```json
{
  "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME": "com.clusterguard.app/com.familyguard.app.admin.FamilyAdminReceiver",
  "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": "https://your-host/app-release.apk",
  "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM": "<base64url SHA-256 of signing cert>",
  "android.app.extra.PROVISIONING_SKIP_ENCRYPTION": true
}
```

### 5. Connect the family phone
Open FamilyGuard → **Use as managed device** → sign in with the **family account** → name the device → **Connect**. It appears in the parent app within seconds.

## Project layout
```
app/src/main/java/com/familyguard/app/
  admin/   FamilyAdminReceiver, ProvisioningActivity, PolicyManager (all DevicePolicyManager calls)
  device/  CommandService (foreground listener), CommandExecutor, StatusReporter,
           AppInstaller + InstallResultReceiver, Ringer, Notifier, BootReceiver
  data/    Firestore Repo, data models, command & restriction definitions
  ui/      Compose screens: role picker, sign-in, managed-device screen, parent dashboard
```

## Notes
* Status refreshes every 15 minutes and after every command. Commands arrive in real time while the device is online. Commands sent while it's offline run when it reconnects.
* "Install" also **updates** an app: send a link to a newer APK of an app that's already installed.
* The parent and managed devices share one family login. Use a strong password: anyone with it can control the devices.
* Sideload only (not for Play Store distribution). The Play Store restricts `QUERY_ALL_PACKAGES` and device-owner apps.
