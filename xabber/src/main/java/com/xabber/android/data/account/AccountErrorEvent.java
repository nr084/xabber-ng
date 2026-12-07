package com.xabber.android.data.account;

import com.xabber.android.data.entity.AccountJid;

import java.io.Serializable;


public class AccountErrorEvent implements Serializable {
    private final AccountJid account;
    private final Type type;
    private final String message;

    public enum Type implements Serializable {
        AUTHORIZATION,
        CONNECTION,
        PASS_REQUIRED
    }

    public AccountErrorEvent(AccountJid account, Type type, String message) {
        this.account = account;
        this.type = type;
        this.message = message;
    }

    public static AccountErrorEvent connection(AccountJid account, Throwable failure) {
        Throwable reason = failure;
        if (failure instanceof org.jivesoftware.smack.SmackException.EndpointConnectionException) {
            org.jivesoftware.smack.SmackException.EndpointConnectionException endpoints =
                    (org.jivesoftware.smack.SmackException.EndpointConnectionException) failure;
            if (!endpoints.getConnectionExceptions().isEmpty())
                reason = endpoints.getConnectionExceptions().get(0).getException();
            else if (!endpoints.getLookupFailures().isEmpty())
                reason = endpoints.getLookupFailures().get(0).getException();
        }
        AccountErrorEvent event = new AccountErrorEvent(account, Type.CONNECTION, safeTrace(reason));
        for (Throwable cause = reason; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.net.SocketTimeoutException) event.summary = com.xabber.android.R.string.ng_error_timeout;
            if (cause instanceof java.net.UnknownHostException || failedSrvLookup(cause))
                event.summary = com.xabber.android.R.string.ng_error_dns;
            if (cause instanceof org.jivesoftware.smack.SmackException.SmackMessageException
                    && event.summary == 0) event.summary = com.xabber.android.R.string.ng_error_xmpp_stream;
            if (cause instanceof java.net.ConnectException) event.summary = com.xabber.android.R.string.ng_error_connect;
            if (cause instanceof java.security.cert.CertificateException) event.summary = com.xabber.android.R.string.ng_error_cert;
            if (cause instanceof java.security.cert.CertificateExpiredException) {
                event.summary = com.xabber.android.R.string.ng_error_expired;
                break;
            }
        }
        return event;
    }

    private static boolean failedSrvLookup(Throwable cause) {
        for (StackTraceElement frame : cause.getStackTrace()) {
            if (frame.getClassName().equals("org.jivesoftware.smack.util.dns.minidns.MiniDnsResolver")
                    && frame.getMethodName().startsWith("lookupSrvRecords")) return true;
        }
        return false;
    }

    private int summary;

    public int getConnectionSummary() {
        return summary == 0 ? com.xabber.android.R.string.CONNECTION_FAILED : summary;
    }

    /** Exception messages can contain credentials, JIDs and socket addresses. */
    public static String safeTrace(Throwable failure) {
        StringBuilder text = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (text.length() > 0) text.append("\n");
            text.append(cause.getClass().getName());
            for (StackTraceElement frame : cause.getStackTrace())
                text.append("\n    ").append(frame);
        }
        return text.toString();
    }

    public AccountJid getAccount() {
        return account;
    }

    public Type getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }
}
