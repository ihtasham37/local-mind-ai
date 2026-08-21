# LocalMind AI - Cloud APK Build Guide

This project is fully configured for automated cloud building using GitHub Actions. You do **not** need Android Studio installed on your computer to build the final APK with native C++ `llama.cpp` support.

## How to Build the App Automatically

### 1. Upload to GitHub
1. Export or download this project as a ZIP file from AI Studio.
2. Extract the files on your computer.
3. Initialize a Git repository and push it to a new repository on your GitHub account:
   ```bash
   git init
   git add .
   git commit -m "Initial commit"
   git branch -M main
   git remote add origin https://github.com/YOUR_USERNAME/YOUR_REPOSITORY.git
   git push -u origin main
   ```

### 2. Run the Build (GitHub Actions)
1. Go to your repository on GitHub.
2. Click the **Actions** tab at the top.
3. You will see a workflow named **Build Android APK**.
4. GitHub Actions will automatically start building when you push to the `main` branch. 
   *(You can also trigger it manually by clicking "Run workflow" on the right side).*

### 3. What the Cloud Builder Does
The GitHub Action server (Ubuntu) will automatically:
- Download the Android SDK & NDK.
- **Clone the official `llama.cpp` repository into the app.**
- Compile the C++ files (`llama_jni.cpp` and `llama.cpp`) for `arm64-v8a` architecture using CMake.
- Build the Android project.
- Generate a debug APK containing the native `.so` libraries.

### 4. Download and Install the APK
1. Once the Action finishes (turns green), click on the workflow run.
2. Scroll to the bottom to the **Artifacts** section.
3. Download the `LocalMind-AI-Debug-APK` file.
4. Unzip the downloaded file to get the `app-debug.apk`.
5. Transfer the `.apk` file to your Android phone.
6. Tap it to install!

---

## Native Developer Notes

If you later want to modify the C++ code locally:
- The CMake build configuration is located in `app/src/main/cpp/CMakeLists.txt`.
- The JNI interface bridging Kotlin to C++ is in `app/src/main/cpp/llama_jni.cpp`.
- The UI layer communicates securely via `LocalInferenceEngine` interface, swapping gracefully between the `NativeInferenceEngine` and a `MockInferenceEngine` fallback if the native library is missing. 
- Models are securely imported into `files/models/` via the `ModelManager` to ensure `llama.cpp` has direct filesystem access without Android scoped-storage restrictions during runtime.
