//==============================================================================
//
// Copyright (c) 2025, Qualcomm Innovation Center, Inc. All rights reserved.
//
// SPDX-License-Identifier: BSD-3-Clause
//
//==============================================================================

package com.example.superresolution;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.media.Image;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

public class DepthEstimator implements ImageAnalysis.Analyzer {
    private static final String TAG = "DepthEstimator";
    private static final int MODEL_INPUT_WIDTH = 518;
    private static final int MODEL_INPUT_HEIGHT = 518;
    private static final boolean DEBUG = false;

    private final Context context;
    private final MainActivity mainActivity;
    private String modelPath;
    private final DepthCallback callback;
    private ByteBuffer inputBuffer;
    private ByteBuffer outputBuffer;

    // Frame rate control
    private long lastInferenceTime = 0;
    private static final long MIN_INFERENCE_INTERVAL_MS = 33; // ~30fps max

    public interface DepthCallback {
        void onDepthMapReady(Bitmap depthMap);
    }

    public DepthEstimator(Context context, MainActivity mainActivity, String modelPath, DepthCallback callback) {
        this.context = context;
        this.mainActivity = mainActivity;
        this.modelPath = modelPath;
        this.callback = callback;

        // Allocate buffers once to reduce GC pressure
        int inputBufferSize = MODEL_INPUT_WIDTH * MODEL_INPUT_HEIGHT * 3 * 4; // float32, 3 channels
        inputBuffer = ByteBuffer.allocateDirect(inputBufferSize);
        inputBuffer.order(ByteOrder.nativeOrder());

        int outputBufferSize = MODEL_INPUT_WIDTH * MODEL_INPUT_HEIGHT * 1 * 4; // float32, 1 channel
        outputBuffer = ByteBuffer.allocateDirect(outputBufferSize);
        outputBuffer.order(ByteOrder.nativeOrder());
    }

    public void setModel(String modelPath) {
        this.modelPath = modelPath;
    }

    @Override
    public void analyze(@NonNull ImageProxy imageProxy) {
        long currentTime = System.currentTimeMillis();

        // Frame rate control
        if (currentTime - lastInferenceTime < MIN_INFERENCE_INTERVAL_MS) {
            imageProxy.close();
            return;
        }

        try {
            // Convert ImageProxy to Bitmap
            Bitmap bitmap = preprocessFrame(imageProxy);

            if (bitmap != null) {
                // Run depth estimation
                preprocessToBuffer(bitmap);
                runInference();
                Bitmap depthMap = postprocess(outputBuffer, MODEL_INPUT_WIDTH, MODEL_INPUT_HEIGHT);

                if (depthMap != null && callback != null) {
                    callback.onDepthMapReady(depthMap);
                }
            }

            lastInferenceTime = currentTime;
        } catch (Exception e) {
            Log.e(TAG, "Error during depth estimation", e);
        } finally {
            // Always close the ImageProxy to allow CameraX to continue
            imageProxy.close();
        }
    }

    private Bitmap preprocessFrame(ImageProxy imageProxy) {
        Image image = imageProxy.getImage();
        if (image == null) {
            return null;
        }

        // Extract rotation metadata
        int rotation = imageProxy.getImageInfo().getRotationDegrees();

        // Get image dimensions
        int width = image.getWidth();
        int height = image.getHeight();

        // Check if image is in YUV format
        if (image.getPlanes() == null || image.getPlanes().length < 3) {
            Log.e(TAG, "Invalid image format");
            return null;
        }

        // Extract YUV data
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer yBuffer = planes[0].getBuffer();
        ByteBuffer uBuffer = planes[1].getBuffer();
        ByteBuffer vBuffer = planes[2].getBuffer();

        int ySize = yBuffer.remaining();
        int uSize = uBuffer.remaining();
        int vSize = vBuffer.remaining();

        byte[] data = new byte[ySize + uSize + vSize];

        // Y plane
        yBuffer.get(data, 0, ySize);

        // U and V planes
        int rowStride = planes[2].getRowStride();
        int pixelStride = planes[2].getPixelStride();

        if (pixelStride == 1) {
            // Simple case: contiguous U and V
            uBuffer.get(data, ySize, uSize);
            vBuffer.get(data, ySize + uSize, vSize);
        } else {
            // Complex case: need to handle strides
            int uvOffset = 0;
            byte[] uRow = new byte[rowStride];
            byte[] vRow = new byte[rowStride];

            for (int row = 0; row < height / 2; row++) {
                uBuffer.position(row * rowStride);
                vBuffer.position(row * rowStride);

                uBuffer.get(uRow, 0, uSize / (height / 2));
                vBuffer.get(vRow, 0, vSize / (height / 2));

                for (int col = 0; col < width / 2; col++) {
                    data[ySize + uvOffset] = uRow[col * pixelStride];
                    data[ySize + uSize + uvOffset] = vRow[col * pixelStride];
                    uvOffset++;
                }
            }
        }

        // Convert YUV to NV21
        YuvImage yuvImage = new YuvImage(data, ImageFormat.NV21, width, height, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        yuvImage.compressToJpeg(new Rect(0, 0, width, height), 100, out);
        byte[] jpegArray = out.toByteArray();

        // Decode JPEG to Bitmap
        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(jpegArray, 0, jpegArray.length, options);

        // Resize to model input size
        if (bitmap != null) {
            // Apply rotation correction if needed
            if (rotation != 0) {
                android.graphics.Matrix matrix = new android.graphics.Matrix();
                matrix.postRotate(rotation);
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            }

            // Then resize to model input dimensions
            bitmap = Bitmap.createScaledBitmap(bitmap, MODEL_INPUT_WIDTH, MODEL_INPUT_HEIGHT, true);
        }

        return bitmap;
    }

    private void preprocessToBuffer(Bitmap bitmap) {
        // Convert Bitmap to OpenCV Mat
        Mat mat = new Mat();
        org.opencv.android.Utils.bitmapToMat(bitmap, mat);

        // Convert BGR to RGB
        Imgproc.cvtColor(mat, mat, Imgproc.COLOR_BGR2RGB);

        // Normalize to [0, 1] and convert to float32
        mat.convertTo(mat, CvType.CV_32F, 1.0 / 255.0);

        // Rewind buffer
        inputBuffer.rewind();
        FloatBuffer floatBuffer = inputBuffer.asFloatBuffer();

        // Extract float data
        float[] data = new float[MODEL_INPUT_WIDTH * MODEL_INPUT_HEIGHT * 3];
        mat.get(0, 0, data);
        floatBuffer.put(data);
    }

    private void runInference() {
        // Call MainActivity's native JNI method
        mainActivity.runSuperResolution(modelPath, inputBuffer, outputBuffer);
    }

    private Bitmap postprocess(ByteBuffer buffer, int depthMapWidth, int depthMapHeight) {
        buffer.rewind();
        FloatBuffer floatBuffer = buffer.asFloatBuffer();

        // Read single-channel depth data
        float[] depthData = new float[depthMapWidth * depthMapHeight];
        floatBuffer.get(depthData);

        // Create grayscale Mat from depth data
        Mat depthMat = new Mat(depthMapHeight, depthMapWidth, CvType.CV_32FC1);
        depthMat.put(0, 0, depthData);

        // Normalize depth to 0-255 range for colormap
        Mat normalizedDepth = new Mat();
        Core.normalize(depthMat, normalizedDepth, 0, 255, Core.NORM_MINMAX, CvType.CV_8UC1);

        // Apply JET colormap (blue=near, red=far)
        Mat colorDepth = new Mat();
        Imgproc.applyColorMap(normalizedDepth, colorDepth, Imgproc.COLORMAP_JET);

        // Convert BGR to RGB for Android bitmap
        Imgproc.cvtColor(colorDepth, colorDepth, Imgproc.COLOR_BGR2RGB);

        // Convert to bitmap
        Bitmap bitmap = Bitmap.createBitmap(depthMapWidth, depthMapHeight, Bitmap.Config.ARGB_8888);
        org.opencv.android.Utils.matToBitmap(colorDepth, bitmap);

        return bitmap;
    }
}
