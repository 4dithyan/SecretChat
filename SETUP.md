# Clock – Setup Guide

## Overview
**Ghost Clock** appears to any observer as a standard alarm clock app. It secretly functions
as a private two-person encrypted chat with text and voice messages.

---

## 🔑 Secret Access
Set an alarm to **08:04** → instead of saving the alarm, the app silently opens the secret
chat layer. This transition looks identical to any normal alarm-save action.

---

## Step 1 – Firebase Setup (Required before building)

### 1.1 – Create a Firebase Project
1. Go to [console.firebase.google.com](https://console.firebase.google.com)
2. Click **Add project** → name it anything (e.g. "GhostClock")
3. Disable Google Analytics (optional) → **Create project**

### 1.2 – Add an Android App
1. Inside your project, click the **Android** icon
2. Package name: `com.ghostclock.app`
3. App nickname: `Clock`
4. Click **Register app**
5. Download `google-services.json` → place it in `app/google-services.json`
   *(Replace the placeholder file already there)*

### 1.3 – Enable Firestore
1. In Firebase console → **Build > Firestore Database**
2. Click **Create database**
3. Choose **Production mode** → select your region → **Enable**
4. Go to the **Rules** tab and paste:

```js
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {

    // Chat messages + channel metadata
    match /chats/{document=**} {
      allow read, write: if request.auth != null;
    }

    // One-sided invite documents (auto-pairing)
    match /invites/{uid} {
      allow read, write, delete: if request.auth != null;
    }
  }
}
```

5. Click **Publish**

### 1.4 – Enable Firebase Cloud Messaging
1. In Firebase console → **Build > Cloud Messaging**
2. It is enabled by default. No extra steps needed.

---

## Step 2 – Build the App

```bash
# Open Android Studio → File → Open → select d:\android_projects\Chatting
# Then: Build → Make Project   (or press Ctrl+F9)
# Run on a device / emulator with API 26+
```

> **Note:** The `mipmap/` folders contain only adaptive icon XMLs.
> Android Studio will automatically generate the PNG density variants
> when you do **File → New → Image Asset** or when building.
> Alternatively, copy any existing `ic_launcher.png` files from another project
> into the density folders (mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi).

---

## Step 3 – Pair Two Devices (One-Sided Invite Flow)

> **Only ONE person needs to do anything.** The other side connects automatically.

1. Install the app on both phones
2. On **Phone A & B**: both open the alarm app → set alarm to **08:04** → Setup screen opens
3. **Phone A** copies their key (tap the copy icon)
4. **Phone A** shares the key with **Phone B** out-of-band (e.g., say it aloud, any other message)
5. **Phone B** enters Phone A's key into the "Partner's key" field and taps **"Send Invite & Connect"**
6. **Phone A's setup screen auto-detects the invite in real-time** → both are connected instantly
7. Both phones open the chat UI automatically

> 💡 **Person A does nothing except share their key.** No manual ID entry required.

> The channel ID is derived as `SHA-256(sortedUIDs)` — same result on both devices.

---

## Architecture Notes

| Layer | Visibility | Implementation |
|---|---|---|
| Alarm UI | Fully public | Dummy JSON-in-SharedPreferences, no real AlarmManager |
| Chat UI | Hidden | Firestore real-time, EncryptedSharedPreferences |
| Notifications | Disguised | "Alarm scheduled" / "Reminder updated" |
| Secret trigger | Invisible | 08:04 intercepted in `AddEditAlarmFragment` |

---

## File Structure (Key Files)

```
app/src/main/java/com/ghostclock/app/
├── MainActivity.kt
├── alarm/
│   ├── AlarmItem.kt              ← Data model (Parcelable)
│   ├── AlarmViewModel.kt         ← JSON-based dummy alarm store
│   ├── AlarmAdapter.kt           ← RecyclerView adapter
│   ├── AlarmListFragment.kt      ← Main screen
│   ├── AddEditAlarmFragment.kt   ← ⬅ SECRET TRIGGER HERE (08:04)
│   └── AlarmRingFragment.kt      ← Full-screen ring UI
├── chat/
│   ├── Message.kt                ← Firestore message model
│   ├── ChatRepository.kt         ← Firestore operations
│   ├── ChatViewModel.kt          ← LiveData wrapper
│   ├── ChatAdapter.kt            ← Multi-type RecyclerView
│   ├── ChatFragment.kt           ← Hidden chat UI
│   ├── ChatSetupFragment.kt      ← First-time pairing
│   ├── AudioRecorder.kt          ← AMR-NB → Base64
│   └── VoiceMessagePlayer.kt     ← Base64 → MediaPlayer
├── notifications/
│   ├── GhostMessagingService.kt  ← FCM handler (disguised)
│   └── NotificationHelper.kt     ← Alarm channel setup
└── utils/
    ├── SecretKeyManager.kt       ← EncryptedSharedPreferences
    └── Extensions.kt             ← Kotlin extension functions
```

---

## Voice Message Limits

| Parameter | Value |
|---|---|
| Format | AMR-NB |
| Sample rate | 8 kHz |
| Bit rate | 12.2 kbps |
| Max duration | 45 seconds |
| Max file size | ~67 KB raw / ~90 KB base64 |
| Firestore doc limit | 1 MB |

---

## FAQ

**Q: Can I change the secret time?**
Edit `DEFAULT_SECRET_TIME` in `SecretKeyManager.kt` (line ~26). Format: `"HH:MM"` (24-hour).

**Q: Can I add more users?**
The current design is 1-to-1 only. A group chat would require a different channel model.

**Q: Is the data encrypted in transit?**
Yes – Firestore uses TLS. The app enforces HTTPS-only via `network_security_config.xml`.

**Q: What if someone factory-resets their phone?**
The UID is regenerated, so re-pairing is required. This is by design.
