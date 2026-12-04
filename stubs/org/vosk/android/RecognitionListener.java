package org.vosk.android;
public interface RecognitionListener { void onPartialResult(String h); void onResult(String h); void onFinalResult(String h); void onError(Exception e); void onTimeout(); }
