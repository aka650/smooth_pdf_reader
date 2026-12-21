# Implementation Plan - Interactive Image Crop Feature for Gallery to PDF Editor

Implement a complete interactive touch-drag Crop feature in `ImageEditActivity` so users can crop images before generating PDFs.

## User Review Required

> [!IMPORTANT]
> - **Interactive Touch Crop**: Adds an on-screen crop overlay (`CropOverlayView`) with drag corner handles and rule-of-thirds grid lines.
> - **Accurate Bitmap Crop**: Maps screen crop coordinates to actual image resolution, crops the bitmap, and updates the preview & filter strip immediately.
> - **Crop Toolbar**: Includes "Apply" (Confirm) and "Cancel" buttons during crop mode.

## Proposed Changes

### Custom Views

#### [NEW] [CropOverlayView.kt](file:///C:/Users/ASUS/AndroidStudioProjects/PDFapplication/app/src/main/java/com/itexi/smoothpdfreader/CropOverlayView.kt)
Create a custom touch-interactive View featuring:
- 4 corner handles + 4 edge handles for resizing crop region.
- Dark semi-transparent mask outside crop rect.
- White border + rule-of-thirds grid inside crop rect.
- `getCroppedBitmap(sourceBitmap, imageView)` method to map screen coordinates to bitmap resolution accurately.

### User Interface & Layout

#### [MODIFY] [activity_image_edit.xml](file:///C:/Users/ASUS/AndroidStudioProjects/PDFapplication/app/src/main/res/layout/activity_image_edit.xml)
- Add `CropOverlayView` (`cropOverlayView`) over `ivPreview` (hidden by default).
- Add `clCropToolbar` at the bottom containing "Cancel Crop" and "Apply Crop" buttons.

### Activity & Logic

#### [MODIFY] [ImageEditActivity.kt](file:///C:/Users/ASUS/AndroidStudioProjects/PDFapplication/app/src/main/java/com/itexi/smoothpdfreader/ImageEditActivity.kt)
- Update `btnCrop` listener to enter Crop Mode (`cropOverlayView.visibility = View.VISIBLE`, `clCropToolbar.visibility = View.VISIBLE`).
- Implement Crop Apply: crop `currentBitmap` using `cropOverlayView`, update `ivPreview`, re-generate filter previews, and exit Crop Mode.
- Implement Crop Cancel: exit Crop Mode without altering bitmap.

## Verification Plan

### Automated Tests
- Run `analyze_file` on `CropOverlayView.kt` and `ImageEditActivity.kt` to ensure zero compilation or syntax errors.
- Run `gradle_build("app:assembleDebug")` to confirm successful build.

### Manual Verification
1. Open Gallery to PDF feature and pick an image.
2. On `ImageEditActivity`, tap the **Crop** button -> Verify interactive crop box overlay appears with corner handles.
3. Drag corner handles to select a portion of the image.
4. Tap **Apply Crop** -> Verify image is cropped, preview updates, and filter strip previews update to cropped image.
5. Apply a filter (e.g. Magic / B&W) -> Verify filter applies cleanly to cropped image.
6. Tap **SAVE PDF** -> Verify generated PDF contains the cropped image.
