# Random Keyboard (Android)

A keyboard whose letters, numbers and symbols move to random places every time it opens.

## Build
1. Open this folder in Android Studio (it sets up Gradle and the SDK itself).
2. Run the `app` configuration on a phone, or Build > Build APK(s).

## Turn it on
Open the "Random Keyboard" app, tap **Enable keyboard**, switch it on, then tap **Choose keyboard**.
Android shows a standard warning that any keyboard can see what you type; this one stores and sends nothing.

## How it works
- Letters (a–z) are shuffled on the letters page; digits and symbols are shuffled within their own rows on the ?123 page.
- Number and phone fields (like PINs) get a shuffled number pad.
- Every page gets a new layout each time the keyboard opens, using `SecureRandom`.
- The layout stays the same while you type in one field, so keys don't jump under your finger.

## Security
- No permissions at all (no INTERNET), no third-party libraries.
- Nothing is logged, saved or cached; text goes straight to the app you type in.
- `FLAG_SECURE` blocks screenshots and screen recordings of the keyboard.
- No key preview pop-ups (they help shoulder-surfers).
- Backups and device-to-device transfer are turned off.

## Build without a computer (GitHub Actions)
1. Upload this folder to a new GitHub repository (it can be private).
2. Open the repository's **Actions** tab; the "Build APK" run starts automatically
   (or run it by hand with **Run workflow**).
3. When it finishes, download **RandomKeyboard-apk** from the run's Artifacts, unzip it,
   and install `app-debug.apk` on your phone (allow "Install unknown apps" for your browser or files app).
