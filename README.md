# FamilyGuard — family device management for Android

A private app for managing your family's Android phones. It is **not for the Google Play Store** — it is installed from a file.

One app, two roles:

* **Administrator** — dashboard of all family phones, full controls, alerts, SOS.
* **Family member's phone** — follows the administrator's settings, has an SOS button, and always shows that it is managed.

Data flows through your own **Firebase** project (free Spark plan). Only your family account can read or write it (`firestore.rules`).

## Features

### Administrator app
| Area | What you can do |
|---|---|
| Dashboard | All phones with online/offline/switched-off status, battery, network, warnings; active SOS banner; alert count |
| Wireless & location | Wi‑Fi, Bluetooth, Location **on/off** |
| Sound | Loud / Vibrate / Silent, optionally **locked** (re-applied if changed) |
| Lock / unlock settings | Mobile data & network, airplane mode, Wi‑Fi, Bluetooth, location, data roaming |
| Apps | Allow/block installing and uninstalling, unknown APKs, clearing app data; **lock individual apps** (one tap for all Gallery & Files apps); uninstall; install/update from an https link; ask the phone to update a Play Store app |
| Data copying | Block USB file transfer, Bluetooth file sharing, SD cards/USB drives; turn **Google backup** (Drive/Google One) on/off |
| Protection | Block factory reset, safe mode, adding users, date/time changes, developer options |
| System updates | Alert when the manufacturer pushes an update; install **at a set time** or **as soon as available**, **only if battery is above X% (default 50%)**; or postpone |
| Emergency | **SOS to all phones**, locate, ring loudly, lock with a message, restart |
| Remote help | See the phone's screen (user taps Allow each time) and tap/swipe/Back/Home for them |
| Security | **Erase** phone (type ERASE to confirm), restore guidance, release phone |
| Admin profile | Your name, fingerprint/screen-lock protection for the admin app |
| Offline phones | Every change is stored and applied automatically as soon as the phone comes online |

### Family member's phone
* Big **SOS** button (press & hold), SOS in the notification, and an SOS Quick Settings tile.
* Setup checklist (device owner, notifications, sound control, remote help).
* Plain list of what the administrator can do; a notification for every admin action.

### What Android does not allow (no app can)
* Switching **mobile data** or **airplane mode** on/off remotely → their settings can be **locked**.
* **Power off** or blocking power-off → you get an **alert** when a phone is switched off and on; **restart** is available.
* Copying other apps' private data (e.g. WhatsApp) → Google's backup and Google Photos cover what Android permits.

## Setup (summary)

1. **Firebase**: create a project, add an Android app with package name `com.clusterguard.app`, enable Email/Password sign-in, create a Firestore database and publish `firestore.rules`.
2. **Build**: add the contents of `google-services.json` as the GitHub secret `GOOGLE_SERVICES_JSON`; GitHub Actions builds `app-debug.apk` (Actions → Build APK → Artifacts).
3. **Administrator phone**: install the APK → *Administrator* → create the family account.
4. **Each family phone** (factory-reset, no accounts yet), from a computer with platform-tools:
   ```bash
   adb install app-debug.apk
   adb shell dpm set-device-owner com.clusterguard.app/com.familyguard.app.admin.FamilyAdminReceiver
   ```
   Then open FamilyGuard → *Family member's phone* → sign in with the family account → name it → Connect, and complete the checklist.

QR-code provisioning (no computer) uses component
`com.clusterguard.app/com.familyguard.app.admin.FamilyAdminReceiver`.

## Project layout
```
app/src/main/java/com/familyguard/app/
  admin/   FamilyAdminReceiver, ProvisioningActivity, PolicyManager (all DevicePolicyManager calls)
  data/    Firestore Repo, DevicePolicy (desired state), commands, restrictions, prefs
  device/  CommandService, PolicyEnforcer, UpdateGate, CommandExecutor, StatusReporter,
           AppInstaller, Ringer, Notifier, BootReceiver
           sos/     SosManager, SosActivity, SosReceiver, SosTileService
           assist/  AssistConsentActivity, AssistService (screen), AssistAccessibilityService (taps)
  parent/  AdminAlertService (SOS + alerts on the admin phone)
  ui/      Theme, components, role/sign-in, family home; admin/ dashboard, device console, remote help
```
