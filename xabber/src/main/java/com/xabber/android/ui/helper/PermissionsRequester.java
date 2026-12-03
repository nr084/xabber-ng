package com.xabber.android.ui.helper;

import android.Manifest;
import android.app.Activity;
import android.app.Fragment;
import android.content.pm.PackageManager;
import android.os.Build;
import android.content.Context;
import android.content.SharedPreferences;
import androidx.core.content.ContextCompat;

import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.R;

public class PermissionsRequester {

    public static final int REQUEST_PERMISSION_CAMERA = 5;
    public static final int REQUEST_PERMISSION_NOTIFICATIONS = 1701;
    public static final int REQUEST_PERMISSION_LOCAL_NETWORK = 1702;
    private static final String LOCAL_NETWORK_PERMISSION = com.xabber.android.utils.LocalNetworkAccess.PERMISSION;

    public static boolean offerNotificationPermission(Activity activity) {
        if (Build.VERSION.SDK_INT < 33 || activity.isFinishing()
                  || (!(activity instanceof com.xabber.android.ui.activity.AccountAddActivity)
                      && AccountManager.getInstance().getEnabledAccounts().isEmpty())
                || checkPermission(Manifest.permission.POST_NOTIFICATIONS)) return false;
        SharedPreferences preferences = activity.getSharedPreferences("ng_permission_prompts", Context.MODE_PRIVATE);
        if (preferences.getBoolean("notifications_offered", false)) return false;
        preferences.edit().putBoolean("notifications_offered", true).apply();
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.ng_notification_title)
                .setMessage(R.string.ng_notification_permission)
                .setPositiveButton(R.string.ng_notification_allow, (dialog, which) ->
                        activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                                REQUEST_PERMISSION_NOTIFICATIONS))
                .setNegativeButton(R.string.ng_notification_later, null)
                .show();
        return true;
    }

    public static boolean offerLocalNetworkPermission(Activity activity) {
        if (Build.VERSION.SDK_INT < 37 || activity.isFinishing()
                || checkPermission(LOCAL_NETWORK_PERMISSION)) return false;
        boolean usesCustomServer = false;
        for (com.xabber.android.data.entity.AccountJid account : AccountManager.getInstance().getEnabledAccounts()) {
            com.xabber.android.data.account.AccountItem item = AccountManager.getInstance().getAccount(account);
            if (item != null && item.getConnectionSettings().isCustomHostAndPort()) usesCustomServer = true;
            if (item != null && com.xabber.android.utils.LocalNetworkAccess.usesKnownLocalEndpoint(item.getConnectionSettings())) {
                usesCustomServer = true;
            }
            String domain = account.getFullJid().getDomain().toString().toLowerCase(java.util.Locale.ROOT);
            if (domain.endsWith(".local") || domain.endsWith(".lan") || domain.endsWith(".home.arpa")) {
                usesCustomServer = true;
            }
        }
        if (!usesCustomServer) return false;
        SharedPreferences preferences = activity.getSharedPreferences("ng_permission_prompts", Context.MODE_PRIVATE);
        if (preferences.getBoolean("local_network_offered", false)) return false;
        preferences.edit().putBoolean("local_network_offered", true).apply();
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.ng_local_network_title)
                .setMessage(R.string.ng_local_network_permission)
                .setPositiveButton(R.string.ng_notification_allow, (dialog, which) ->
                        activity.requestPermissions(new String[]{LOCAL_NETWORK_PERMISSION}, REQUEST_PERMISSION_LOCAL_NETWORK))
                .setNegativeButton(R.string.ng_notification_later, null)
                .show();
        return true;
    }

    public static boolean canPostNotifications() {
        return Build.VERSION.SDK_INT < 33 || checkPermission(Manifest.permission.POST_NOTIFICATIONS);
    }

    public static boolean requestFileReadPermissionIfNeeded(Activity activity, int requestCode) {
        // The system picker grants access to the selected URI; app-owned files need no permission.
        return true;
    }

    public static boolean requestFileReadPermissionIfNeeded(Fragment fragment, int requestCode) {
        return true;
    }

    public static boolean requestFileReadPermissionIfNeeded(androidx.fragment.app.Fragment fragment, int requestCode) {
        return true;
    }

    public static boolean requestFileWritePermissionIfNeeded(Fragment fragment, int requestCode) {
        return true;
    }

    public static boolean requestFileWritePermissionIfNeeded(androidx.fragment.app.Fragment fragment, int requestCode) {
        return true;
    }

    public static boolean requestFileWritePermissionIfNeeded(Activity activity, int requestCode) {
        return true;
    }

    public static boolean requestCameraPermissionIfNeeded(Fragment fragment, int requestCode) {
        return checkAndRequestPermission(Manifest.permission.CAMERA, fragment, requestCode);
    }

    public static boolean requestCameraPermissionIfNeeded(androidx.fragment.app.Fragment  fragment, int requestCode) {
        return checkAndRequestPermission(Manifest.permission.CAMERA, fragment, requestCode);
    }

    public static boolean hasFileReadPermission() {
        // Optional legacy gallery thumbnails. Modern devices use the system picker.
        return Build.VERSION.SDK_INT <= 32 && checkPermission(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    public static boolean  hasCameraPermission() {
        return checkPermission(Manifest.permission.CAMERA);
    }

    private static boolean checkAndRequestPermission(String permission, Activity activity, int requestCode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }

        if (checkPermission(permission)) {
            return true;
        } else {
            activity.requestPermissions(new String[]{permission}, requestCode);
        }
        return false;
    }

    private static boolean checkAndRequestPermission(String permission, Fragment fragment, int requestCode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }

        if (checkPermission(permission)) {
            return true;
        } else {
            fragment.requestPermissions(new String[]{permission}, requestCode);
        }
        return false;
    }

    private static boolean checkAndRequestPermission(String permission, androidx.fragment.app.Fragment fragment, int requestCode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }

        if (checkPermission(permission)) {
            return true;
        } else {
            fragment.requestPermissions(new String[]{permission}, requestCode);
        }
        return false;
    }

    public static boolean isPermissionGranted(int[] grantResults) {
        return grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean checkPermission(String permission) {
        final int permissionCheck = ContextCompat.checkSelfPermission(Application.getInstance(), permission);
        return permissionCheck == PackageManager.PERMISSION_GRANTED;
    }

}
