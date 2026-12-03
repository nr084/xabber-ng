package com.xabber.android.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import com.xabber.android.BuildConfig;
import com.xabber.android.R;
import com.xabber.android.ui.activity.AboutActivity;
import com.xabber.android.utils.GithubRelease;
import com.xabber.android.utils.SecureHttpClient;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Request;
import okhttp3.Response;

public final class ReleaseCheckJob extends JobService {
    private static final int ID = 60301;
    private static final String CHANNEL = "apk_updates";
    public static final String REVIEW = "org.xabber.ng.REVIEW_RELEASE";
    private Call active;

    public static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(ID) == null) {
            scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(context, ReleaseCheckJob.class))
                    .setPeriodic(TimeUnit.DAYS.toMillis(1))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true).build());
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        active = SecureHttpClient.getClient().newCall(new Request.Builder().url(GithubRelease.FEED).build());
        active.timeout().timeout(20, TimeUnit.SECONDS);
        active.enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException error) {
                finish(call, params, 0, false);
            }
            @Override public void onResponse(Call call, Response response) {
                try (Response received = response) {
                    if (!received.isSuccessful() || received.body() == null) {
                        finish(call, params, 0, false);
                        return;
                    }
                    String asset = GithubRelease.findUpdate(received.body().string(), BuildConfig.VERSION_NAME);
                    finish(call, params, asset == null ? 0 : R.string.ng_update_install, true);
                } catch (GithubRelease.MissingVariantException missing) {
                    finish(call, params, R.string.ng_update_variant_missing, true);
                } catch (IOException | RuntimeException error) {
                    finish(call, params, 0, false);
                }
            }
        });
        return true;
    }

    private void finish(Call call, JobParameters params, int notificationText, boolean checked) {
        new android.os.Handler(getMainLooper()).post(() -> {
            if (active != call) return;
            active = null;
            if (checked) updateNotification(this, notificationText);
            jobFinished(params, false);
        });
    }

    static void updateNotification(Context context, int notificationText) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (notificationText == 0) notifications.cancel(CHANNEL, ID);
        if (notificationText != 0 && notifications.areNotificationsEnabled()) {
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.ng_about_update), NotificationManager.IMPORTANCE_DEFAULT));
            Intent review = new Intent(context, AboutActivity.class).setAction(REVIEW);
            PendingIntent open = PendingIntent.getActivity(context, ID, review, PendingIntent.FLAG_IMMUTABLE);
            notifications.notify(CHANNEL, ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_online).setContentTitle(context.getString(R.string.ng_update_available))
                .setContentText(context.getString(notificationText)).setContentIntent(open)
                .setOnlyAlertOnce(true).setAutoCancel(true).build());
        }
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (active != null) active.cancel();
        active = null;
        return true;
    }
}
