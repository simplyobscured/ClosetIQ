ClosetIQ — Android Studio Java Project
======================================

How to compile this into a real .apk:
1. Install Android Studio (free from https://developer.android.com/studio).
2. Unzip ClosetIQ_Android_Java.zip and open the ClosetIQ folder in Android Studio.
3. Wait for Gradle Sync to finish automatically.
4. Click Build -> Build Bundle(s) / APK(s) -> Build APK(s).
5. Find your installable app-debug.apk inside:
   app/build/outputs/apk/debug/app-debug.apk
6. Transfer it to your Android phone and install it!

What's built in Java (MainActivity.java):
- Native runtime CAMERA permission for the inbuilt Garment Scanner
- Native multi-image gallery chooser for uploading clothes & portrait photo
- Persistent localStorage for wardrobe, profile, measurements & saved outfits
- Dark studio status bar and navigation bar matching #0F0E0C
- External Amazon shopping links open directly in your browser / Amazon app
