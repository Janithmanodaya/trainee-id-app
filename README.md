# Trainee ID Generator (Android)

Android application for capturing trainee photos, validating trainee ID numbers, automatically generating standard Sri Lankan ID-size cards with embedded QR codes, and exporting all cards onto print-ready A4 PDF sheets with cutting guides.

## Features

- **Camera & Gallery Capture**: Take a photo directly with the camera (or pick an existing image from gallery) with automatic EXIF orientation correction.
- **Trainee ID Validation Popup**: Immediately after capturing a photo, a popup asks for the Trainee ID number matching `T[A-Z]\d{4}` (for example `TV2023`, `TN2005`, `TU2015`). Invalid formats display an inline error and prevent saving.
- **Named Photo Storage**: Saves each trainee photo by its exact ID number (`TV2023.jpg`) in app storage and exports a copy to `Pictures/TraineeID/TV2023.jpg`.
- **Automatic Standard Sri Lankan ID Card Generation**:
  - Uses the **ISO/IEC 7810 ID-1** standard Sri Lankan National ID Card size (**53.98 mm × 85.60 mm** portrait).
  - **Top center**: Bold Trainee ID number (`TV2023`).
  - **Middle**: Center-cropped trainee photo with clean border.
  - **Bottom center**: Compact, scannable QR code encoding the Trainee ID number.
- **Print-Ready A4 PDF Export**:
  - Combines all created ID cards into a single multi-page **A4 PDF** (`297 × 210 mm`).
  - Fits the **maximum uniform grid of 10 cards per A4 page** (5 columns × 2 rows) at exact **53.98 × 85.60 mm** size.
  - Draws a **dashed cutting border + corner crop marks** around every card.
  - Saves to `Downloads/TraineeID/` and provides one-tap **Open PDF** and **Share** actions.

## Building with GitHub Actions

This repository includes [`.github/workflows/android-build.yml`](.github/workflows/android-build.yml), which automatically runs on pushes/PRs to `main` (and can be triggered manually via **Actions → Build Android APK → Run workflow**):

1. Runs all unit tests (`./gradlew testDebugUnitTest`).
2. Builds `app-debug.apk` (installable directly on Android devices) and `app-release-unsigned.apk`.
3. Uploads both APKs as downloadable workflow artifacts (`trainee-id-debug-apk` and `trainee-id-release-unsigned-apk`).

## Printing Tip

When printing the exported A4 PDF, select **100% / Actual Size** (disable "Fit to Page") on A4 paper so each card prints at the exact **53.98 × 85.60 mm** Sri Lankan ID size.
