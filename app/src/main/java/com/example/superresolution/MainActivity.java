//==============================================================================
//
// Copyright (c) 2025, Qualcomm Innovation Center, Inc. All rights reserved.
// 
// SPDX-License-Identifier: BSD-3-Clause
//
//==============================================================================

package com.example.superresolution;

import androidx.appcompat.app.AppCompatActivity;
import androidx.annotation.NonNull;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.system.Os;
import android.util.Log;
import android.view.View;
import android.widget.*;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;

import org.opencv.android.OpenCVLoader;


import com.example.superresolution.databinding.ActivityMainBinding;

public class MainActivity extends AppCompatActivity implements DepthEstimator.DepthCallback {

    // Used to load the 'superresolution' library on application startup.
    static {
        System.loadLibrary("superresolution");
    }

    private ActivityMainBinding binding;
    private ImageView outputImagePreview;
    private Spinner spinner_models;
 	private ArrayList<String> CV_Models = new ArrayList<>();
    private String nativeLibPath = "";
	private String cv_path = "/sdcard/AIModels/DepthEstimation/";
	private ArrayAdapter<String> adapter;
	private String TAG = "superresolution";
	private boolean DEBUG = false;
	private String selectedItem = "";
    private File rootDir;

    // Camera-related fields
    private CameraManager cameraManager;
    private DepthEstimator depthEstimator;
    private PreviewView cameraPreviewView;
    private static final int CAMERA_PERMISSION_REQUEST_CODE = 100;
    private boolean isCameraActive = false;
    private static final int MODEL_INPUT_WIDTH = 518;
    private static final int MODEL_INPUT_HEIGHT = 518;
    public void requestPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            }
        }
    }

    public void listBinFiles(File currentDir, File rootDir) {
        if(DEBUG) Log.d(TAG,"listBinFiles begin");
        File[] files = currentDir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isDirectory()) {
                listBinFiles(file, rootDir);
            } else if (file.isFile() && file.getName().endsWith(".bin")) {
                String relativePath = rootDir.toURI().relativize(file.toURI()).getPath();
				if(DEBUG) Log.d(TAG,"find bin files：" + relativePath);
				CV_Models.add(relativePath.replaceFirst("\\.bin$", ""));
				Log.d(TAG,"listBinFiles, CV_Models:" + CV_Models);
            }
        }
    }
	
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if(DEBUG) Log.d(TAG,"onCreate ");

        if (!OpenCVLoader.initDebug()) {
            Log.e(TAG, "OpenCV initialization failed!");
        } else {
            Log.d(TAG, "OpenCV initialization successful!");
        }
		
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        requestPermission();

        try {
            nativeLibPath = getApplicationContext().getApplicationInfo().nativeLibraryDir;
            Os.setenv("ADSP_LIBRARY_PATH", nativeLibPath, true);
            Os.setenv("LD_LIBRARY_PATH", nativeLibPath, true);
        } catch (Exception e) {
        }
        if(DEBUG) Log.d(TAG,"nativeLibPath: " + nativeLibPath);

        outputImagePreview = findViewById(R.id.outputImagePreview);
        Button cameraButton = findViewById(R.id.cameraToggleButton);

        cameraButton.setOnClickListener(v -> {
            if (!isCameraActive) {
                if (checkCameraPermission()) {
                    activateCamera();
                } else {
                    requestCameraPermission();
                }
            } else {
                deactivateCamera();
            }
        });

		if(DEBUG) Log.d("superresolution","CV_Models: " + CV_Models);
        showBinFilesList();

        TextView textView_models = binding.models;
        textView_models.setText("Select Model:");

        // Initialize depth estimator and camera manager
        depthEstimator = new DepthEstimator(this, this, cv_path + selectedItem + ".bin", this);
        cameraManager = new CameraManager(this, depthEstimator, this);
        cameraPreviewView = findViewById(R.id.cameraPreviewView);
    }

    private boolean checkCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCameraPermission() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.CAMERA},
                CAMERA_PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                activateCamera();
            } else {
                Toast.makeText(this, "Camera permission required", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void activateCamera() {
        try {
            String modelPath = cv_path + selectedItem + ".bin";
            depthEstimator.setModel(modelPath);
            cameraManager.startCamera(cameraPreviewView);
            isCameraActive = true;
            Button cameraButton = findViewById(R.id.cameraToggleButton);
            cameraButton.setText("DEACTIVATE CAMERA");
        } catch (Exception e) {
            Log.e(TAG, "Failed to activate camera", e);
            Toast.makeText(this, "Failed to start camera", Toast.LENGTH_SHORT).show();
        }
    }

    private void deactivateCamera() {
        cameraManager.stopCamera();
        isCameraActive = false;
        Button cameraButton = findViewById(R.id.cameraToggleButton);
        cameraButton.setText("ACTIVATE CAMERA");
        outputImagePreview.setImageBitmap(null); // Clear depth map
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isCameraActive) {
            deactivateCamera();
        }
    }

    @Override
    public void onDepthMapReady(Bitmap depthMap) {
        runOnUiThread(() -> {
            outputImagePreview.setImageBitmap(depthMap);
        });
    }

    /**
     * A native method that is implemented by the 'superresolution' native library,
     * which is packaged with this application.
     */
    public native int SuperResolution(String libsDir, String model_path, ByteBuffer inputBuffer, ByteBuffer outputBuffer);

    /**
     * Wrapper method for DepthEstimator to call native SuperResolution
     */
    public void runSuperResolution(String modelPath, ByteBuffer inputBuffer, ByteBuffer outputBuffer) {
        SuperResolution(nativeLibPath, modelPath, inputBuffer, outputBuffer);
    }


    private void showBinFilesList(){
		if(DEBUG) Log.d(TAG, "showBinFilesList, CV_Models = "+CV_Models);
		rootDir = new File(cv_path);
        if (rootDir.exists() && rootDir.isDirectory()) {
            CV_Models.clear();
            listBinFiles(rootDir, rootDir);
        } else {
            if(DEBUG) Log.d(TAG, cv_path + "is not existed!!!");
			Toast.makeText(getApplicationContext(),cv_path + "is not existed!", Toast.LENGTH_SHORT).show();
        }
		
		adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, 0, CV_Models);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);		
		spinner_models = findViewById(R.id.spinnerModelsList);
        spinner_models.setAdapter(adapter);

        spinner_models.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedItem = parent.getItemAtPosition(position).toString();
                if(DEBUG) Log.d("SpinnerSelection", "selected model：" + selectedItem);
                Toast.makeText(getApplicationContext(),selectedItem, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                Log.d("SpinnerSelection", "please select a model");
            }
        });
	}
	
    @Override
    public void onResume(){
        super.onResume();
        if(DEBUG) Log.d(TAG,"onResume,CV_Models=" + CV_Models);
		if(CV_Models.isEmpty()){
			showBinFilesList();
		}
    }
	
}
