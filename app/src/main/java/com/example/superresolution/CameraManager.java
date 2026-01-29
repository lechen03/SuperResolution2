//==============================================================================
//
// Copyright (c) 2025, Qualcomm Innovation Center, Inc. All rights reserved.
//
// SPDX-License-Identifier: BSD-3-Clause
//
//==============================================================================

package com.example.superresolution;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CameraManager {
    private static final String TAG = "CameraManager";
    private static final boolean DEBUG = false;

    private final Context context;
    private final DepthEstimator depthEstimator;
    private final LifecycleOwner lifecycleOwner;
    private ProcessCameraProvider cameraProvider;
    private PreviewView previewView;
    private ExecutorService cameraExecutor;

    public CameraManager(Context context, DepthEstimator depthEstimator, LifecycleOwner lifecycleOwner) {
        this.context = context;
        this.depthEstimator = depthEstimator;
        this.lifecycleOwner = lifecycleOwner;
        this.cameraExecutor = Executors.newSingleThreadExecutor();
    }

    public void startCamera(PreviewView previewView) {
        if (DEBUG) Log.d(TAG, "startCamera called");

        this.previewView = previewView;

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(context);

        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();
                bindCameraUseCases();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Camera initialization failed", e);
            }
        }, ContextCompat.getMainExecutor(context));
    }

    private void bindCameraUseCases() {
        if (cameraProvider == null) {
            Log.e(TAG, "CameraProvider is null");
            return;
        }

        // Unbind use cases before rebinding
        cameraProvider.unbindAll();

        // Preview use case
        Preview preview = new Preview.Builder()
                .setTargetRotation(previewView.getDisplay().getRotation())
                .build();

        preview.setSurfaceProvider(previewView.getSurfaceProvider());

        // ImageAnalysis use case
        ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetRotation(previewView.getDisplay().getRotation())
                .build();

        imageAnalysis.setAnalyzer(cameraExecutor, depthEstimator);

        // Select back camera
        CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;

        // Bind use cases to camera
        try {
            cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageAnalysis
            );

            if (DEBUG) Log.d(TAG, "Camera use cases bound successfully");
        } catch (Exception e) {
            Log.e(TAG, "Failed to bind camera use cases", e);
        }
    }

    public void stopCamera() {
        if (DEBUG) Log.d(TAG, "stopCamera called");

        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }

        if (cameraExecutor != null && !cameraExecutor.isShutdown()) {
            cameraExecutor.shutdown();
            cameraExecutor = Executors.newSingleThreadExecutor();
        }
    }

    public void setAnalysisEnabled(boolean enabled) {
        if (DEBUG) Log.d(TAG, "setAnalysisEnabled: " + enabled);
        // Analysis is controlled by depthEstimator's analyze method
        // This method is a placeholder for future enhancements
    }

    public void release() {
        stopCamera();
        if (cameraExecutor != null && !cameraExecutor.isShutdown()) {
            cameraExecutor.shutdown();
        }
    }
}
