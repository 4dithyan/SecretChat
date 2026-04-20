# Keep Firebase classes
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }

# Keep our model classes for Gson/Firestore serialization
-keep class com.ghostclock.app.alarm.AlarmItem { *; }
-keep class com.ghostclock.app.chat.Message { *; }

# Keep EncryptedSharedPreferences
-keep class androidx.security.crypto.** { *; }

# Keep Parcelable
-keep class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}
