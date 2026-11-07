# C++ Runner

Personal Android app: write C++, press Run, see output. Compiles remotely via Judge0 (needs internet).

## Build without Android Studio
1. Create an empty GitHub repo, then from this folder:
   git init && git add . && git commit -m "init"
   git branch -M main
   git remote add origin <your-repo-url> && git push -u origin main
2. Repo -> Actions tab -> "Build APK" runs automatically (about 5 min first time).
3. When it's green, open Releases -> "Latest build" on your phone and download app-debug.apk.
4. Tap the file, allow "install unknown apps" for your browser when asked, install.
Every later push to main rebuilds and replaces the release.

If the build fails, open the failed run, copy the red error lines and send them to me.
