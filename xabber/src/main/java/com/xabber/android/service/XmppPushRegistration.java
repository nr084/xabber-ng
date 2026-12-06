package com.xabber.android.service;

import android.content.Context;
import android.content.SharedPreferences;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smackx.push_notifications.PushNotificationsManager;
import org.jxmpp.jid.impl.JidCreate;

import java.util.HashMap;

public final class XmppPushRegistration {
    public enum Result { SUCCESS, OFFLINE, UNSUPPORTED, INVALID_SERVICE, FAILED }

    private XmppPushRegistration() {}

    private static SharedPreferences state(Context context) {
        return context.getSharedPreferences("xmpp_push_routes", Context.MODE_PRIVATE);
    }

    public static boolean hasRoute(Context context, String account) {
        return state(context).contains(account + "/node");
    }

    public static boolean isCurrentRoute(Context context, String account) {
        String revision = UnifiedPushService.getEndpointRevision(context);
        return revision != null && revision.equals(state(context).getString(account + "/revision", null));
    }

    public static boolean hasAnyRoute(Context context) {
        return !state(context).getAll().isEmpty();
    }

    public static synchronized Result enable(Context context, String account, XMPPConnection connection,
                                             String address, String node, String secret) {
        String revision = UnifiedPushService.getEndpointRevision(context);
        if (hasRoute(context, account) || node.isEmpty() || revision == null) {
            return Result.FAILED;
        }
        if (!connection.isAuthenticated()) return Result.OFFLINE;
        try {
            var service = JidCreate.bareFrom(address);
            var push = PushNotificationsManager.getInstanceFor(connection);
            if (!push.isSupported()) return Result.UNSUPPORTED;
            var options = new HashMap<String, String>();
            if (!secret.isEmpty()) options.put("secret", secret);
            if (!push.enable(service, node, options)) return Result.FAILED;
            state(context).edit().putString(account + "/service", service.toString())
                    .putString(account + "/node", node).putString(account + "/revision", revision).apply();
            return Result.SUCCESS;
        } catch (org.jxmpp.stringprep.XmppStringprepException invalid) {
            return Result.INVALID_SERVICE;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.FAILED;
        } catch (org.jivesoftware.smack.SmackException | org.jivesoftware.smack.XMPPException failed) {
            return Result.FAILED;
        }
    }

    public static synchronized Result disable(Context context, String account, XMPPConnection connection) {
        String node = state(context).getString(account + "/node", null);
        String service = state(context).getString(account + "/service", null);
        if (node == null || service == null) return Result.FAILED;
        if (!connection.isAuthenticated()) return Result.OFFLINE;
        try {
            if (!PushNotificationsManager.getInstanceFor(connection).disable(JidCreate.bareFrom(service), node)) {
                return Result.FAILED;
            }
            state(context).edit().remove(account + "/node").remove(account + "/service").remove(account + "/revision").apply();
            return Result.SUCCESS;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.FAILED;
        } catch (org.jxmpp.stringprep.XmppStringprepException | org.jivesoftware.smack.SmackException
                 | org.jivesoftware.smack.XMPPException failed) {
            return Result.FAILED;
        }
    }
}
