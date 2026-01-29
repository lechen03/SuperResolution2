# DepthEstimation - Android Depth Estimation App

> **IMPORTANT:** This project is sourced from the official Qualcomm AI Engine Direct Helper repository:
> https://github.com/quic/ai-engine-direct-helper/tree/main/samples/android/SuperResolution2
>
> **Note:** This sample has been modified from the original super-resolution app to demonstrate depth estimation using the DepthAnything_V2_Small model.
>
> This is a sample application demonstrating the use of QAI AppBuilder SDK for on-device AI inference.

## Overview

This is an Android application that demonstrates AI-powered monocular depth estimation using Qualcomm's QNN (Qualcomm Neural Network) SDK. The app takes images of any resolution and generates depth map visualizations using the DepthAnything_V2_Small model running on Snapdragon NPUs.

**Key Technologies:**
- Android (Java) with JNI for native code integration
- C++17 with CMake for native build
- Qualcomm QAI AppBuilder SDK for model inference
- OpenCV for image preprocessing/postprocessing
- NDK targeting arm64-v8a architecture

## About QAI AppBuilder

QAI AppBuilder is designed to help developers easily execute models on Windows on Snapdragon (WoS) and Linux platforms. It encapsulates the Qualcomm® AI Runtime SDK APIs into a set of simplified interfaces for running models on the NPU/HTP (Hexagon Tensor Processor).

**Official Repository:** [https://github.com/quic/ai-engine-direct-helper](https://github.com/quic/ai-engine-direct-helper)

## Prerequisites

- Android Studio Arctic Fox or later
- Android SDK with API level 24 (min) to 36 (target)
- Android NDK (r21 or later recommended)
- Gradle 8.13
- A Snapdragon device with NPU support (tested on Qualcomm Snapdragon platforms)
- OpenCV Android SDK 4.9.0

## Building the Project

```bash
# Clone the repository
git clone <repository-url>
cd SuperResolution2

# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease

# Install on connected device
./gradlew installDebug

# Clean build
./gradlew clean
```

## Project Structure

```
app/
├── src/main/
│   ├── java/com/example/superresolution/
│   │   ├── MainActivity.java              # Main Android UI & image processing
│   │   ├── CameraManager.java             # CameraX setup and lifecycle management
│   │   └── DepthEstimator.java            # Real-time depth estimation pipeline
│   ├── cpp/
│   │   ├── native-lib.cpp                 # JNI bridge to QAI AppBuilder
│   │   ├── CMakeLists.txt                 # Native build configuration
│   │   └── External/
│   │       ├── QAIAppBuilder/             # Qualcomm QAI AppBuilder SDK
│   │       │   ├── include/
│   │       │   │   ├── LibAppBuilder.hpp  # Main API header
│   │       │   │   └── Lora.hpp           # LoRA adapter support
│   │       │   └── libappbuilder.so       # Pre-built library
│   │       └── xtensor/                   # Header-only tensor library
│   ├── res/
│   │   └── layout/
│   │       └── activity_main.xml          # UI layout
│   └── libs/arm64-v8a/                    # QNN runtime libraries
│       ├── libQnnHtp.so                   # HTP backend
│       ├── libQnnSystem.so                # QNN system library
│       └── libQnnCPU.so                   # CPU fallback
├── build.gradle.kts                       # App-level Gradle config
└── proguard-rules.pro                     # ProGuard configuration
```

## Usage

### 1. Prepare Model Files

Place your depth estimation model `.bin` files on the device:

```
/sdcard/AIModels/DepthEstimation/
├── DepthAnything_V2_Small.bin
├── model2.bin
└── ...
```

The app automatically scans this directory and populates a dropdown with available models.

### 2. Run the App

**Image Mode:**
1. Launch the app on your Snapdragon device
2. Grant storage and camera permissions when prompted
3. Select a model from the dropdown
4. Tap "Select Image" to choose an input image
5. Tap "Convert" to run depth estimation
6. The output depth heatmap will be displayed and saved to `/sdcard/AIModels/DepthEstimation/`

**Camera Mode (Real-time):**
1. Tap "Open Camera" to activate the camera
2. Point the camera at a scene to see real-time depth estimation
3. The app processes frames at ~30fps for smooth real-time visualization
4. Upper preview shows camera feed, lower view shows depth map
5. Tap "Close Camera" to return to image mode

### 3. Input/Output Specifications

- **Input:** Any resolution RGB image (automatically resized to 518x518 for model)
- **Output:** Depth heatmap with JET colormap (blue=near, red=far), resized to original input dimensions
- **Data Format:** Float32, normalized [0,1], HWC layout
- **Model Input:** 518x518x3 RGB tensor
- **Model Output:** 518x518x1 depth map

## Architecture

### Data Flow

```
1. User selects image (any resolution)
   ↓
2. Java: Capture original dimensions, resize to 518x518
   ↓
3. Java: BGR→RGB conversion, normalize to [0,1] float32
   ↓
4. Pass via Direct ByteBuffer to native code
   ↓
5. C++: Initialize QAI AppBuilder with model
   ↓
6. C++: Execute inference on NPU via QNN
   ↓
7. C++: Return depth map via Direct ByteBuffer
   ↓
8. Java: Normalize depth to [0,255], apply JET colormap
   ↓
9. Java: Resize back to original image dimensions
   ↓
10. Display and save depth heatmap
```

### Key Components

**MainActivity.java** (`app/src/main/java/com/example/superresolution/MainActivity.java`)
- UI controller for image selection and model management
- Image preprocessing: resize to 518x518, color conversion, normalization
- Postprocessing: depth normalization, JET colormap application, resize to original dimensions
- JNI bridge to native inference code

**CameraManager.java** (`app/src/main/java/com/example/superresolution/CameraManager.java`)
- CameraX integration for real-time camera preview
- Manages camera lifecycle (start/stop)
- Configures ImageAnalysis use case for frame processing
- Handles camera permission requests

**DepthEstimator.java** (`app/src/main/java/com/example/superresolution/DepthEstimator.java`)
- Implements ImageAnalysis.Analyzer for real-time frame processing
- Extracts rotation metadata from ImageProxy to correct orientation
- YUV to RGB conversion and bitmap preprocessing
- Frame rate control (~30fps max)
- Calls native inference and postprocesses depth maps with JET colormap

**native-lib.cpp** (`app/src/main/cpp/native-lib.cpp`)
- JNI implementation linking Java to QAI AppBuilder
- Model loading and initialization
- Inference execution on QNN backend
- Memory management for input/output buffers

**LibAppBuilder.hpp** (`app/src/main/cpp/External/QAIAppBuilder/include/LibAppBuilder.hpp`)
- Qualcomm QAI AppBuilder API
- Simplified interface to QNN SDK
- Model lifecycle: Initialize, Inference, Destroy

## Model Format

The app expects models in Qualcomm's `.bin` format compatible with QAI AppBuilder. The default model name is `DepthAnything_V2_Small`.

For information on obtaining or converting models, see the [QAI AppBuilder documentation](https://github.com/quic/ai-engine-direct-helper).

## Depth Visualization

The app uses the JET colormap for depth visualization:
- **Blue/Purple:** Near objects (smaller depth values)
- **Green/Yellow:** Medium distance
- **Red:** Far objects (larger depth values)

This colormap is standard in depth estimation and provides clear visual discrimination between near and far objects in the scene.

## Performance

- **Target Architecture:** arm64-v8a only
- **Backend:** QNN HTP (Hexagon Tensor Processor)
- **Performance Mode:** "burst" mode for optimized inference
- **Frame Rate:** Real-time camera mode processes up to ~30fps
- **Memory:** Uses direct ByteBuffers for zero-copy JNI transfer
- **Input Buffer:** 518 × 518 × 3 × 4 bytes ≈ 3.1 MB
- **Output Buffer:** 518 × 518 × 1 × 4 bytes ≈ 1.0 MB

## Important Notes

1. **Device Requirements:** This app requires a Snapdragon device with NPU support. It will not work on devices without Qualcomm hardware.

2. **Architecture Lock:** The app is configured to build only for `arm64-v8a` (64-bit ARM). Other architectures are not supported.

3. **Runtime Libraries:** QNN backend libraries (`libQnnHtp.so`, `libQnnSystem.so`) must be present in the app's native library directory.

4. **Model Storage:** Models must be placed in `/sdcard/AIModels/DepthEstimation/` on the device.

5. **Permissions:** The app requires "Manage All Files" and camera permissions on Android 11+ to access models, save outputs, and use real-time camera mode.

6. **Aspect Ratio Handling:** Input images are directly resized to 518x518 without aspect ratio preservation. Output is resized back to the original input dimensions.

7. **Camera Orientation:** The app automatically extracts rotation metadata from camera frames and applies correction to ensure depth maps align with the camera preview orientation in real-time mode.

## Related Resources

- [QAI AppBuilder Official Repository](https://github.com/quic/ai-engine-direct-helper)
- [QAI AppBuilder Build Instructions](https://github.com/quic/ai-engine-direct-helper/blob/main/BUILD.md)
- [Depth Anything V2 Paper](https://arxiv.org/abs/2401.10891)
- [Qualcomm AI Hub](https://aihub.qualcomm.com/)
- [Qualcomm Developer Network](https://developer.qualcomm.com/)

## License

Copyright (c) 2025, Qualcomm Innovation Center, Inc. All rights reserved.

SPDX-License-Identifier: BSD-3-Clause

This project is a modified sample application from the Qualcomm AI Engine Direct Helper repository. See the [official repository](https://github.com/quic/ai-engine-direct-helper) for the original source code and licensing information.

## Support

For issues related to:
- **QAI AppBuilder SDK:** Report to [ai-engine-direct-helper issues](https://github.com/quic/ai-engine-direct-helper/issues)
- **QNN SDK:** Contact Qualcomm Developer Support
- **This sample:** Check the original repository for updates
