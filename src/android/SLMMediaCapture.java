package com.slm.mediacapture;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaPlugin;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;

public class SLMMediaCapture extends CordovaPlugin {

    private static final String TAG = "SLMMediaCapture";
    private static final int REQUEST_CAPTURE_IMAGE = 8001;
    private static final int REQUEST_CAPTURE_VIDEO = 8002;
    private static final int PERMISSION_REQUEST_CAMERA = 8003;
    private static final int PERMISSION_REQUEST_AUDIO = 8004;
    private static final int PERMISSION_REQUEST_VIDEO = 8005;

    private CallbackContext currentCallbackContext;
    private JSONObject currentOptions;
    private String currentAction;
    private MediaRecorder audioRecorder;
    private String audioFilePath;

    @Override
    public boolean execute(String action, JSONArray args, CallbackContext callbackContext) throws JSONException {
        currentCallbackContext = callbackContext;
        currentOptions = args.optJSONObject(0) != null ? args.getJSONObject(0) : new JSONObject();
        currentAction = action;

        switch (action) {
            case "captureImage":
                captureImage();
                return true;
            case "captureVideo":
                captureVideo();
                return true;
            case "captureAudio":
                captureAudio();
                return true;
            default:
                return false;
        }
    }

    // ============================================
    // captureImage
    // ============================================

    private void captureImage() {
        if (!cordova.hasPermission(Manifest.permission.CAMERA)) {
            cordova.requestPermission(this, PERMISSION_REQUEST_CAMERA, Manifest.permission.CAMERA);
            return;
        }

        try {
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            cordova.startActivityForResult(this, intent, REQUEST_CAPTURE_IMAGE);
        } catch (Exception e) {
            Log.e(TAG, "captureImage error: " + e.getMessage());
            currentCallbackContext.error("Error abriendo camara: " + e.getMessage());
        }
    }

    // ============================================
    // captureVideo
    // ============================================

    private void captureVideo() {
        if (!cordova.hasPermission(Manifest.permission.CAMERA)) {
            cordova.requestPermission(this, PERMISSION_REQUEST_VIDEO, Manifest.permission.CAMERA);
            return;
        }

        try {
            int duration = currentOptions.optInt("duration", 30);
            int quality = currentOptions.optInt("quality", 1);

            Intent intent = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_DURATION_LIMIT, duration);
            intent.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, quality);
            cordova.startActivityForResult(this, intent, REQUEST_CAPTURE_VIDEO);
        } catch (Exception e) {
            Log.e(TAG, "captureVideo error: " + e.getMessage());
            currentCallbackContext.error("Error abriendo camara de video: " + e.getMessage());
        }
    }

    // ============================================
    // captureAudio
    // ============================================

    private void captureAudio() {
        if (!cordova.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            cordova.requestPermission(this, PERMISSION_REQUEST_AUDIO, Manifest.permission.RECORD_AUDIO);
            return;
        }

        cordova.getThreadPool().execute(() -> {
            try {
                int duration = currentOptions.optInt("duration", 30);

                File cacheDir = cordova.getActivity().getCacheDir();
                File audioFile = new File(cacheDir, "slm_audio_" + System.currentTimeMillis() + ".3gp");
                audioFilePath = audioFile.getAbsolutePath();

                audioRecorder = new MediaRecorder();
                audioRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                audioRecorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
                audioRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                audioRecorder.setMaxDuration(duration * 1000);
                audioRecorder.setOutputFile(audioFilePath);

                audioRecorder.setOnInfoListener((mr, what, extra) -> {
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                        stopAudioRecording();
                    }
                });

                audioRecorder.prepare();
                audioRecorder.start();

                // Auto-stop despues de la duracion maxima + buffer
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    stopAudioRecording();
                }, (duration + 1) * 1000L);

            } catch (Exception e) {
                Log.e(TAG, "captureAudio error: " + e.getMessage());
                currentCallbackContext.error("Error grabando audio: " + e.getMessage());
            }
        });
    }

    private void stopAudioRecording() {
        if (audioRecorder != null) {
            try {
                audioRecorder.stop();
            } catch (Exception e) {
                Log.e(TAG, "stopAudioRecording stop error: " + e.getMessage());
            }
            audioRecorder.release();
            audioRecorder = null;
        }

        if (audioFilePath != null && currentCallbackContext != null) {
            try {
                File file = new File(audioFilePath);
                JSONObject mediaFile = new JSONObject();
                mediaFile.put("name", file.getName());
                mediaFile.put("fullPath", "file://" + file.getAbsolutePath());
                mediaFile.put("type", "audio/3gpp");
                mediaFile.put("size", file.length());
                mediaFile.put("lastModified", file.lastModified());

                JSONArray result = new JSONArray();
                result.put(mediaFile);
                currentCallbackContext.success(result);
            } catch (JSONException e) {
                Log.e(TAG, "stopAudioRecording JSON error: " + e.getMessage());
                currentCallbackContext.error("Error creando resultado: " + e.getMessage());
            }
        }
    }

    // ============================================
    // Activity Result
    // ============================================

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (currentCallbackContext == null) return;

        if (resultCode != Activity.RESULT_OK) {
            currentCallbackContext.error("Usuario cancelo la captura");
            return;
        }

        cordova.getThreadPool().execute(() -> {
            try {
                JSONArray mediaFiles = new JSONArray();

                if (requestCode == REQUEST_CAPTURE_IMAGE && data != null) {
                    Uri imageUri = data.getData();
                    if (imageUri != null) {
                        mediaFiles.put(buildMediaFile(imageUri, "image/jpeg"));
                    } else {
                        // Thumbnail en extras
                        JSONObject file = new JSONObject();
                        file.put("name", "capture_" + System.currentTimeMillis() + ".jpg");
                        file.put("fullPath", "");
                        file.put("type", "image/jpeg");
                        file.put("size", 0);
                        file.put("lastModified", System.currentTimeMillis());
                        mediaFiles.put(file);
                    }
                } else if (requestCode == REQUEST_CAPTURE_VIDEO && data != null) {
                    Uri videoUri = data.getData();
                    if (videoUri != null) {
                        mediaFiles.put(buildMediaFile(videoUri, "video/mp4"));
                    }
                }

                currentCallbackContext.success(mediaFiles);
            } catch (Exception e) {
                Log.e(TAG, "onActivityResult error: " + e.getMessage());
                currentCallbackContext.error("Error procesando captura: " + e.getMessage());
            }
        });
    }

    // ============================================
    // Permission Result
    // ============================================

    @Override
    public void onRequestPermissionResult(int requestCode, String[] permissions, int[] grantResults) {
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            switch (requestCode) {
                case PERMISSION_REQUEST_CAMERA:
                    captureImage();
                    break;
                case PERMISSION_REQUEST_VIDEO:
                    captureVideo();
                    break;
                case PERMISSION_REQUEST_AUDIO:
                    captureAudio();
                    break;
            }
        } else {
            if (currentCallbackContext != null) {
                currentCallbackContext.error("Permiso denegado");
            }
        }
    }

    // ============================================
    // Helpers
    // ============================================

    private JSONObject buildMediaFile(Uri uri, String defaultType) throws JSONException {
        JSONObject file = new JSONObject();

        String name = "capture_" + System.currentTimeMillis();
        long size = 0;
        String type = defaultType;

        Cursor cursor = cordova.getActivity().getContentResolver().query(uri, null, null, null, null);
        if (cursor != null && cursor.moveToFirst()) {
            int nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int sizeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
            int typeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);

            if (nameIndex >= 0) name = cursor.getString(nameIndex);
            if (sizeIndex >= 0) size = cursor.getLong(sizeIndex);
            if (typeIndex >= 0) {
                String mimeType = cursor.getString(typeIndex);
                if (mimeType != null) type = mimeType;
            }
            cursor.close();
        }

        file.put("name", name);
        file.put("fullPath", uri.toString());
        file.put("type", type);
        file.put("size", size);
        file.put("lastModified", System.currentTimeMillis());

        return file;
    }

    @Override
    public void onDestroy() {
        if (audioRecorder != null) {
            try {
                audioRecorder.stop();
            } catch (Exception e) { /* ignore */ }
            audioRecorder.release();
            audioRecorder = null;
        }
        super.onDestroy();
    }
}
