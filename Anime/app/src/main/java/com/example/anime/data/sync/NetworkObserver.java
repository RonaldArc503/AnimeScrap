package com.example.anime.data.sync;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

public class NetworkObserver {

    private final Context context;
    private final MutableLiveData<Boolean> isOnlineLiveData = new MutableLiveData<>(true);
    private final MutableLiveData<Boolean> isForegroundLiveData = new MutableLiveData<>(true);
    private ConnectivityManager connectivityManager;
    private NetworkCallback networkCallback;
    private ForegroundDetector foregroundDetector;
    private Runnable onOnlineListener;
    private boolean initialized = false;

    public NetworkObserver(Context context) {
        this.context = context.getApplicationContext();
    }

    public void init() {
        if (initialized) return;
        initialized = true;
        connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        networkCallback = new NetworkCallback();
        foregroundDetector = new ForegroundDetector();

        NetworkRequest request = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        connectivityManager.registerNetworkCallback(request, networkCallback);

        context.registerReceiver(foregroundDetector, new IntentFilter(Intent.ACTION_SCREEN_ON));
        isOnlineLiveData.postValue(isConnected());
        isForegroundLiveData.postValue(true);
    }

    public void destroy() {
        if (!initialized) return;
        if (connectivityManager != null && networkCallback != null) {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        }
        if (foregroundDetector != null) {
            try { context.unregisterReceiver(foregroundDetector); } catch (Exception ignored) {}
        }
        initialized = false;
    }

    public LiveData<Boolean> isOnline() {
        return isOnlineLiveData;
    }

    public boolean isConnected() {
        if (connectivityManager == null) return true;
        Network activeNetwork = connectivityManager.getActiveNetwork();
        if (activeNetwork == null) return false;
        NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(activeNetwork);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    public void setOnOnlineListener(Runnable listener) {
        this.onOnlineListener = listener;
    }

    private class NetworkCallback extends ConnectivityManager.NetworkCallback {
        @Override
        public void onAvailable(Network network) {
            isOnlineLiveData.postValue(true);
            if (onOnlineListener != null) {
                new Handler(Looper.getMainLooper()).post(onOnlineListener);
            }
        }

        @Override
        public void onLost(Network network) {
            isOnlineLiveData.postValue(false);
        }
    }

    private class ForegroundDetector extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                isForegroundLiveData.postValue(true);
            }
        }
    }
}
