# ComiGo 📖

An elegant, minimalistic, and highly responsive digital comic and manga reader for Android. Crafted from the ground up using **Kotlin**, **Jetpack Compose**, and **Material Design 3**, ComiGo features a deep Obsidian-dark aesthetic optimized for focus and eye-comfort, providing a distraction-free environment for enjoying CBR/CBZ files.

---

## Key Features ✨

- **🏴‍☠️ Deep Obsidian Theme:** A gorgeous eye-safe, high-contrast dark visual design optimized for low-light reading environments.
- **📚 Local Directory Imports:** Import individual CBR/CBZ archives or scan full storage folders to dynamically index covers and metadata.
- **⚡ Super-Smooth Reader Engine:** Zero-latency horizontal swipe gestures, fluid page-turn animations, and double-swipe spread awareness.
- **🔍 Precision Zooming:** Custom double-tap-to-zoom and multi-touch pinch gestures overlaying responsive zoom state bounds.
- **📌 Interactive Sticky Notes:** Drag and drop scalable sticky notes with custom color configurations directly onto comic frames.
- **⭐ Saved Bookmarks & Highlights:** Corner decorative ribbons to flag specific reading progress with a dedicated central vault to access highlights instantly.
- **📱 Fluid Landscape Adaptability:** Automatically supports side-by-side dual-page layouts in landscape mode with a custom gutter spacer (adjustable down to a seamless 0dp gap).

---

## Tech Stack 🛠️

- **Language:** Kotlin
- **UI Framework:** Jetpack Compose (Material 3)
- **Data Persistence:** SQLite database via Jetpack Room
- **Image Loading Engine:** Coil (with hardware bitmap caching & high-speed asynchronous pre-loading)
- **Archive Extractors:** Junrar library for high-performance offline CBZ/CBR file ingestion
- **Concurrency:** Kotlin Coroutines & Flow streams

---

## Prerequisites 📋

Before you begin, ensure you have the following installed on your machine:

- **Android Studio** (Ladybug 2024.2.1 or newer recommended)
- **Android SDK** version 34 or higher
- **JDK 11** or newer configured in Android Studio

---

## Getting Started: Local Setup 🚀

To import the project and run it on your local machine:

1. **Clone the Repository:**
   ```bash
   git clone https://github.com/your-username/ComiGo.git
   cd ComiGo
   ```

2. **Open the Project in Android Studio:**
    - Launch Android Studio.
    - Select **File > Open...** or click **Open** from the welcome screen.
    - Navigate to the directory where you cloned the project and click **OK**.

3. **Gradle Sync & Initialization:**
    - Allow Android Studio to download dependencies and sync Gradle. This may take a minute on the first sync.
    - Verify that the Gradle build finishes successfully.

4. **Run on a Device or Emulator:**
    - Connect a physical Android device (with **USB Debugging** enabled in Developer Options) or start a Virtual Device (Emulator).
    - In the toolbar, select `app` as the run configuration.
    - Select your target device and click the green **Run** button (`Shift + F10`).

---

## Preparing for Release 📦

To build and release the application to users on GitHub or publish it on the Google Play Store, follow these steps:

### 1. Generating a Test APK (for GitHub Releases)
To share a standalone installation file (`.apk`) on GitHub without requiring official Google Play signatures:

1. In Android Studio, go to **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
2. Once compilation finishes, a popup notification will appear on the bottom-right corner. Click **Locate**.
3. Copy the compiled `app-debug.apk` or `app-release-unsigned.apk` file.
4. Go to your GitHub repository page, click **Create a new release**, fill out your release notes, and drag-and-drop the `.apk` file into the attachments section.

---

### 2. Signing the App for Google Play Store (Production AAB)
Google Play requires all new apps to be uploaded as signed **Android App Bundles (.aab)**.

#### Step A: Generate a Private Signing Keystore
1. In Android Studio, select **Build > Generate Signed Bundle / APK...** from the top menu.
2. Select **Android App Bundle** and click **Next**.
3. Under **Key store path**, click **Create new...**:
    - Choose a permanent location on your local drive for the Keystore file (e.g., `~/keys/comigo-release.jks`).
    - Enter a secure **Keystore password**.
    - Set an **Alias** name (e.g., `production_key`).
    - Enter a secure **Key password**.
    - Fill out the certificate metadata (first and last name, organization, etc.).
    - Click **OK**.

#### Step B: Build the signed Release Bundle
1. Back on the *Generate Signed Bundle* dialog, make sure your newly created keystore path, alias, and passwords are correct. Click **Next**.
2. Under **Build Variants**, select **release**.
3. Click **Create**.
4. Once completed, the production-ready `.aab` bundle will be generated under:
   ```filepath
   app/release/app-release.aab
   ```

---

### 3. Publishing on Google Play Console 🚀

1. **Create a Developer Account:**
    - Log in to your [Google Play Console](https://play.google.com/console). (Note: Accounts require a one-time registration fee).

2. **Create a New App:**
    - Click **Create app** in the top-right corner.
    - Enter your App Name: `ComiGo`.
    - Configure default language, app/game status, and select free/paid models.

3. **Complete the Set Up Dashboard:**
    - Finish the required checklists on the Dashboard (e.g., Target Audience, Content Ratings, Data Safety, Privacy Policy url).

4. **Upload the Android App Bundle:**
    - Navigate to **Release > Production** or **Testing (Internal/Beta)** in the left sidebar.
    - Click **Create new release**.
    - Drag and drop your signed `app-release.aab` file from your local `app/release/` folder.
    - Add localized Release Notes summarizing the initial layout improvements or CBR reading features.

5. **Review and Rollout:**
    - Click **Save as draft**, and then click **Review release**.
    - If there are no warning blocks, click **Start rollout to Production**! Your app will go into Google's review queue (which usually takes 1 to 3 days to complete).

---

## License 📄

This project is licensed under the MIT License - see the `LICENSE` file for details.
