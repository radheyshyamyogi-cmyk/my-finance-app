# My Finance Personal

Private Android app (V5) for the owner's personal finance records.

## Current status
- Existing V4 browser/PWA app remains available on `main`.
- Native Android project is being built on `personal-edition-v5`.
- Initial Android shell and Google sign-in screen are committed.
- APK has **not** yet been built or tested.

## Firebase setup required before Android build
1. Download the Android `google-services.json` from the Firebase project registered with package `com.radheyshyam.myfinancepersonal`.
2. Place it locally at `app/google-services.json`.
3. Do not commit this file to the public repository. It is ignored by `.gitignore`.
4. In Firebase Authentication, enable Google sign-in.
5. Add the Android debug/release SHA-1 fingerprints in Firebase Project settings when generated.

## Build
Open this branch in Android Studio, use JDK 17, allow Gradle sync, then build:
`app > Tasks > build > assembleDebug`

Expected debug APK:
`app/build/outputs/apk/debug/app-debug.apk`

## Privacy
- The app is intended for one owner's private use.
- Google sign-in is separate from SMS permission.
- SMS parsing must happen on-device after an explicit Android permission grant.
- Raw SMS bodies must never be uploaded. Only reviewed, normalized finance records may sync.
- Never store OTPs, PINs, CVVs, passwords, or full card/account numbers.
- Review Firestore rules to allow only the owner's verified Google account before storing personal finance data.

## Next implementation steps
1. Verify Google sign-in on a debug build.
2. Add owner-only Firestore access and structured cloud sync.
3. Implement on-device SMS permission, parsing, review queue, and duplicate detection.
4. Add finance dashboard, cards, loans, EMI and V4 data import.
5. Test restore/sync on a second Android device before release.
