package com.xabber.android.service;

import com.xabber.android.R;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.ResultReceiver;
import androidx.annotation.Nullable;

import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.Application;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.file.FileManager;
import com.xabber.android.data.extension.file.UriUtils;
import com.xabber.android.data.extension.httpfileupload.ImageCompressor;
import com.xabber.android.data.extension.httpfileupload.ProtectedAttachmentMetadata;
import com.xabber.android.data.extension.omemo.OmemoSessions;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.utils.SecureHttpClient;
import org.jivesoftware.smackx.httpfileupload.element.Slot;
import com.xabber.android.data.extension.httpfileupload.UploadSizeError;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.Stanza;
import org.jxmpp.jid.DomainBareJid;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.stringprep.XmppStringprepException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;
import io.realm.Realm;

public class UploadService extends ForegroundTransferService {

    private final static String SERVICE_NAME = "Upload Service";
    private static final MediaType CONTENT_TYPE = MediaType.parse("application/octet-stream");

    public final static String KEY_RECEIVER = "receiver";
    public final static String KEY_ACCOUNT_JID = "account_jid";
    public final static String KEY_USER_JID = "user_jid";
    public final static String KEY_FILE_PATHS = "file_paths";
    public final static String KEY_FILE_URIS = "file_uris";
    public final static String KEY_UPLOAD_SERVER_URL = "upload_server_url";
    public final static String KEY_FILE_COUNT = "file_count";
    public final static String KEY_PROGRESS = "progress";
    public final static String KEY_ERROR = "error";
    public final static String KEY_MESSAGE_ID = "message_id";
    public static final String KEY_POLICY_EPOCH = "encryption_policy_epoch";
    public static final String KEY_PROTECTED = "protected_upload";
    public static final String KEY_REPLY_ID = "reply_id";
    public static final String KEY_REPLY_TO = "reply_to";
    public static final String KEY_REPLY_CAPTION = "reply_caption";
    public static final String KEY_STICKER_DESCRIPTION = "sticker_description";

    public static final int UPDATE_PROGRESS_CODE = 2232;
    public static final int ERROR_CODE = 2233;
    public static final int COMPLETE_CODE = 2234;

    private ResultReceiver receiver;
    private static final ConcurrentHashMap<String, AtomicLong> policyEpochs = new ConcurrentHashMap<>();
    private static volatile UploadService instance;
    private volatile ActiveUpload activeUpload;
    private volatile boolean needStop = false;
    private volatile Call activeCall;

    public UploadService() {
        super(SERVICE_NAME, 2231);
    }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
    }

    /** Called immediately when a user requires encryption, even during a blocking HTTP write. */
    public static void cancelForChat(AccountJid account, UserJid user) {
        policyEpochs.computeIfAbsent(chatKey(account, user), key -> new AtomicLong()).incrementAndGet();
        UploadService service = instance;
        if (service == null) return;
        ActiveUpload transfer = service.activeUpload;
        if (transfer == null || transfer.protectedUpload || !transfer.matches(account, user)) return;
        transfer.guard.requireEncryption();
        Call call = service.activeCall;
        if (call != null) call.cancel();
    }

    /** Capture when the user requests the upload, before asynchronously starting this service. */
    public static long policyEpoch(AccountJid account, UserJid user) {
        AtomicLong epoch = policyEpochs.get(chatKey(account, user));
        return epoch == null ? 0 : epoch.get();
    }

    private static String chatKey(AccountJid account, UserJid user) {
        return account.getFullJid().asBareJid().toString() + '\u0000' + user.getBareJid().toString();
    }

    @Override
    protected void onHandleIntent(@Nullable Intent intent) {
        if (intent == null) return;
        this.receiver = intent.getParcelableExtra(KEY_RECEIVER);
        AccountJid account = intent.getParcelableExtra(KEY_ACCOUNT_JID);
        UserJid user = intent.getParcelableExtra(KEY_USER_JID);
        List<String> filePaths = intent.getStringArrayListExtra(KEY_FILE_PATHS);
        List<Uri> fileUris = intent.getParcelableArrayListExtra(KEY_FILE_URIS);
        CharSequence uploadServerUrl = intent.getCharSequenceExtra(KEY_UPLOAD_SERVER_URL);
        String existMessageId = intent.getStringExtra(KEY_MESSAGE_ID);
        String replyId = intent.getStringExtra(KEY_REPLY_ID);
        var reply = replyId == null ? null : new com.xabber.android.data.message.AttachmentReply(replyId,
                intent.getStringExtra(KEY_REPLY_TO), intent.getStringExtra(KEY_REPLY_CAPTION));

        try {
            if (account == null || user == null || uploadServerUrl == null) {
                publishError(existMessageId, getString(R.string.upload_request_invalid));
                return;
            }
            activeUpload = new ActiveUpload(account, user, existMessageId,
                    intent.getLongExtra(KEY_POLICY_EPOCH, -1), intent.getBooleanExtra(KEY_PROTECTED, false),
                    reply, intent.getStringExtra(KEY_STICKER_DESCRIPTION));
            if (activeUpload.stickerDescription != null && (filePaths == null || filePaths.size() != 1
                    || activeUpload.protectedUpload
                    || !com.xabber.android.data.extension.filetransfer.JingleAttachmentSender.permitted(account, user))) {
                publishError(existMessageId, getString(R.string.ng_stickers_unavailable));
                return;
            }
            if (reply != null && activeUpload.protectedUpload) {
                publishError(existMessageId, getString(R.string.ng_reply_encrypted));
                return;
            }
            if (activeUpload.protectedUpload) {
                int count = filePaths != null ? filePaths.size() : fileUris == null ? 0 : fileUris.size();
                if (count != 1) {
                    publishError(existMessageId, getString(com.xabber.android.R.string.ng_protected_select_one));
                    return;
                }
                var chat = MessageManager.getInstance().getChat(account, user);
                if (chat == null || chat.isGroupchat() || chat.isPrivateMucChat()
                        || !OmemoSessions.getInstance().usesModernProtocol(account, user)) {
                    publishError(existMessageId, getString(com.xabber.android.R.string.ng_composer_files_unavailable));
                    return;
                }
            }
            checkUploadPolicy(existMessageId, existMessageId != null);
            if (filePaths != null) startWork(account, user, filePaths, uploadServerUrl, existMessageId);
            else if (fileUris != null) startWorkWithUris(account, user, fileUris, uploadServerUrl);
            else publishError(existMessageId, getString(R.string.upload_select_attachment));
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            Throwable cause = exception.getCause();
            LogManager.w(SERVICE_NAME, "Attachment upload failed: " + exception.getClass().getSimpleName()
                    + (cause == null ? "" : " (" + cause.getClass().getSimpleName() + ")"));
            String messageId = activeUpload == null ? existMessageId : activeUpload.messageId;
            if (exception instanceof UploadSizeException
                    && (activeUpload == null || !activeUpload.guard.isBlocked())) {
                if (messageId != null) setErrorForMessage(messageId, exception.getMessage());
                publishError(messageId, exception.getMessage());
            } else reportFailure(messageId, exception);
        } finally {
            activeCall = null;
            activeUpload = null;
        }
    }

    @Override
    public void onDestroy() {
        needStop = true;
        if (instance == this) instance = null;
        Call call = activeCall;
        if (call != null) call.cancel();
        super.onDestroy();
    }

    private void startWorkWithUris(AccountJid account, UserJid user, List<Uri> fileUris,
                           CharSequence uploadServerUrl) throws IOException {

        if (fileUris.isEmpty() || fileUris.size() > 10) {
            publishError(null, getString(R.string.upload_select_count));
            return;
        }
        // Content providers own their files; copy only explicitly selected URIs.
        List<File> files = new ArrayList<>();
        List<Uri> remoteFiles = new ArrayList<>();
        for (Uri uri : fileUris) {
            // The picker grants access to the URI, not a filesystem path. Resolving
            // MediaStore.DATA bypasses scoped storage and fails for cloud providers.
            if (uri != null && "content".equals(uri.getScheme())) remoteFiles.add(uri);
            else {
                publishError(null, getString(R.string.upload_system_picker));
                return;
            }
        }

        // create message with progress
        String messageId;
        if (remoteFiles.isEmpty())
            messageId = MessageManager.getInstance().createFileMessage(account, user, files, null,
                    activeUpload.protectedUpload, activeUpload.reply);
        else messageId = MessageManager.getInstance().createFileMessage(account, user, null, remoteFiles,
                activeUpload.protectedUpload, activeUpload.reply);
        activeUpload.messageId = messageId;
        checkUploadPolicy(messageId, true);

        // get files from uri's
        List<File> copiedFiles = new ArrayList<>();
        if (!remoteFiles.isEmpty()) {
            for (Uri uri : remoteFiles) {
                if (needStop) {
                    stopWork(messageId);
                    return;
                }

                // copy file to local storage if need
                try {
                    copiedFiles.add(new File(copyFileToLocalStorage(uri)));
                } catch (IOException | SecurityException exception) {
                    for (File copied : copiedFiles) copied.delete();
                    if (activeUpload.guard.isBlocked()) {
                        reportFailure(messageId, exception);
                        return;
                    }
                    String error = exception instanceof UploadSizeException
                            ? exception.getMessage() : getString(R.string.upload_read_failed);
                    setErrorForMessage(messageId, error);
                    publishError(messageId, error);
                    return;
                }
                publishProgress(messageId, copiedFiles.size(), remoteFiles.size());
            }
        }

        // add attachments to message
        files.addAll(copiedFiles);
        MessageManager.getInstance().updateMessageWithNewAttachments(messageId, files);

        // startWork for upload files
        List<String> filePaths = new ArrayList<>();
        for (File file : files)
            filePaths.add(file.getPath());
        startWork(account, user, filePaths, uploadServerUrl, messageId);
    }

    private void startWork(AccountJid account, UserJid user, List<String> filePaths,
                           CharSequence uploadServerUrl, String existMessageId) throws IOException {

        if (filePaths.isEmpty() || filePaths.size() > 10) {
            publishError(existMessageId, getString(R.string.upload_select_count));
            return;
        }
        // get account item
        AccountItem accountItem = AccountManager.getInstance().getAccount(account);
        if (accountItem == null) {
            publishError(null, getString(R.string.upload_account_missing));
            return;
        }

        // get upload jid
        DomainBareJid uploadJid;
        try {
            uploadJid = JidCreate.domainBareFrom(uploadServerUrl);
        } catch (XmppStringprepException e) {
            publishError(null, getString(R.string.upload_service_invalid));
            return;
        }

        final String fileMessageId;
        if (existMessageId == null) { // create fileMessage with files
            List<File> files = new ArrayList<>();
            for (String filePath : filePaths) {
                files.add(new File(filePath));
            }
            if (activeUpload.stickerDescription != null) {
                var chat = MessageManager.getInstance().getOrCreateChat(account, user);
                chat.openChat();
                fileMessageId = chat.newFileMessage(files, null, false, null, activeUpload.stickerDescription);
            } else {
                fileMessageId = MessageManager.getInstance().createFileMessage(account, user, files, null,
                        activeUpload.protectedUpload, activeUpload.reply);
            }
        } else fileMessageId = existMessageId; // use existing fileMessage
        activeUpload.messageId = fileMessageId;
        checkUploadPolicy(fileMessageId, true);
        if (existMessageId != null) {
            try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                realm.executeTransaction(db -> {
                    MessageItem message = db.where(MessageItem.class)
                            .equalTo(MessageItem.Fields.UNIQUE_ID, fileMessageId).findFirst();
                    if (message != null && message.isError()) {
                        message.setSent(false);
                        message.setError(false);
                        message.setErrorDescription(null);
                        message.setInProgress(true);
                    }
                });
            }
        }
        if (activeUpload.protectedUpload) {
            File file = new File(filePaths.get(0));
            checkReadableFile(file);
            checkLocalSize(file.length());
            uploadProtectedFile(accountItem, user, file, uploadJid, fileMessageId);
            return;
        }

        HashMap<String, String> uploadedFilesUrls = new HashMap<>();
        List<String> notUploadedFilesPaths = new ArrayList<>();
        List<File> notUploadedFiles = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (String filePath : filePaths) {
            if (needStop) {
                stopWork(fileMessageId);
                return;
            }

            try {
                File uncompressedFile = new File(filePath);
                checkReadableFile(uncompressedFile);
                checkLocalSize(uncompressedFile.length());
                final File file;

                // compress file if image
                if (activeUpload.stickerDescription == null && FileManager.fileIsImage(uncompressedFile)
                        && SettingsManager.connectionCompressImage()) {
                    file = ImageCompressor.compressImage(uncompressedFile, getCompressedDirPath());
                    if (file == null)
                        throw new Exception("Compress image failed");
                } else file = uncompressedFile;

                // request slot
                Stanza slot = requestSlot(accountItem, file, uploadJid, fileMessageId);
                if (!(slot instanceof Slot))
                    throw new Exception("Could not request upload slot");

                // upload file
                try (Response response = uploadFileToSlot(account, (Slot) slot, file, fileMessageId)) {
                    checkUploadPolicy(fileMessageId, true);
                    if (response.isSuccessful()) {
                        HttpUrl download = TransferPolicy.secureUrl(((Slot) slot).getGetUrl().toString());
                        uploadedFilesUrls.put(filePath, download.toString());
                    } else checkUploadResponse(response);
                } finally {
                    activeCall = null;
                }

            } catch (Exception e) {
                if (activeUpload.guard.isBlocked()) {
                    reportFailure(fileMessageId, e);
                    return;
                }
                notUploadedFilesPaths.add(filePath);
                notUploadedFiles.add(new File(filePath));
                // A library exception may contain a signed URL, bearer token or stanza.
                errors.add(describeUploadFailure(e, false));
            }

            publishProgress(fileMessageId, uploadedFilesUrls.size(), filePaths.size());
        }

        removeTempDirectory();

        // check that files are uploaded
        if (uploadedFilesUrls.size() == 0) {
            setErrorForMessage(fileMessageId, generateErrorDescriptionForFiles(notUploadedFilesPaths, errors));
            publishError(fileMessageId, errors.size() == 1
                    ? errors.get(0) : getString(R.string.upload_no_files_uploaded));
            return;
        }

        // save results to Realm and send message
        checkUploadPolicy(fileMessageId, true);
        MessageManager.getInstance().updateFileMessage(account, user, fileMessageId,
                uploadedFilesUrls, notUploadedFilesPaths);
        publishCompleted(fileMessageId);

        // if some files have errors move its to separate message
        if (notUploadedFilesPaths.size() > 0) {
            String messageId = MessageManager.getInstance().createFileMessage(account, user, notUploadedFiles);
            setErrorForMessage(messageId, generateErrorDescriptionForFiles(notUploadedFilesPaths, errors));
        }
    }

    private void uploadProtectedFile(AccountItem accountItem, UserJid user, File original, DomainBareJid uploadJid,
                                     String messageId) throws IOException {
        var work = Files.createTempDirectory(getCacheDir().toPath(), "esfs-upload-");
        var ciphertext = work.resolve(java.util.UUID.randomUUID() + ".bin");
        try {
            var protectedFile = ProtectedAttachmentMetadata.prepareUpload(original.toPath(), ciphertext, work);
            File payload = ciphertext.toFile();
            Slot slot = requestSlot(accountItem, payload, uploadJid, messageId);
            try (Response response = uploadFileToSlot(activeUpload.account, slot, payload, messageId)) {
                checkUploadResponse(response);
            }
            checkUploadPolicy(messageId, true);
            MessageManager.getInstance().completeProtectedFileMessage(activeUpload.account, user, messageId,
                    protectedFile, slot.getGetUrl().toString());
            publishCompleted(messageId);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new IOException("Encrypted attachment upload cancelled", cancelled);
        } catch (java.security.GeneralSecurityException | SmackException | XMPPException failure) {
            throw new IOException("Encrypted attachment upload failed", failure);
        } finally {
            Files.deleteIfExists(ciphertext);
            Files.deleteIfExists(work);
        }
    }

    private void removeTempDirectory() {
        File tempDirectory = new File(getCompressedDirPath());
        FileManager.deleteDirectoryRecursion(tempDirectory);
    }

    private void stopWork(String messageId) {
        removeTempDirectory();
        publishError(messageId, getString(R.string.upload_cancelled));
        MessageManager.getInstance().removeMessage(messageId);
    }

    private void setErrorForMessage(String fileMessageId, String error) {
        MessageManager.getInstance().updateMessageWithError(fileMessageId, error);
    }

    private void publishProgress(String fileMessageId, int uploadedFiles, int fileCount) {
        Bundle resultData = new Bundle();
        resultData.putInt(KEY_PROGRESS, uploadedFiles);
        resultData.putInt(KEY_FILE_COUNT, fileCount);
        resultData.putString(KEY_MESSAGE_ID, fileMessageId);
        if (receiver != null) receiver.send(UPDATE_PROGRESS_CODE, resultData);
    }

    private void publishCompleted(String fileMessageId) {
        Bundle resultData = new Bundle();
        resultData.putString(KEY_MESSAGE_ID, fileMessageId);
        if (receiver != null) receiver.send(COMPLETE_CODE, resultData);
    }

    private void publishError(String fileMessageId, String error) {
        Bundle resultData = new Bundle();
        resultData.putString(KEY_ERROR, error);
        resultData.putString(KEY_MESSAGE_ID, fileMessageId);
        if (receiver != null) receiver.send(ERROR_CODE, resultData);
        LogManager.e(this, error);
    }

    private static final class UploadSizeException extends IOException {
        UploadSizeException(String message) { super(message); }
    }

    private static final class MissingAttachmentException extends IOException {
    }

    private void checkReadableFile(File file) throws MissingAttachmentException {
        if (!file.isFile() || !file.canRead()) throw new MissingAttachmentException();
    }

    private String describeUploadFailure(Exception exception, boolean encrypted) {
        if (exception instanceof UploadSizeException) return exception.getMessage();
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof MissingAttachmentException
                    || cause instanceof java.io.FileNotFoundException) {
                return getString(R.string.upload_file_missing);
            }
            if (cause instanceof java.net.SocketTimeoutException
                    || cause instanceof SmackException.NoResponseException) {
                return getString(R.string.upload_timeout);
            }
            if (cause instanceof java.net.UnknownHostException
                    || cause instanceof java.net.ConnectException
                    || cause instanceof SmackException.NotConnectedException) {
                return getString(R.string.upload_connection_unavailable);
            }
        }
        return getString(encrypted ? R.string.ng_upload_attachment_failed : R.string.upload_failed);
    }

    private void checkLocalSize(long size) throws UploadSizeException {
        if (size > AttachmentStorage.MAX_ATTACHMENT_BYTES) {
            String limit = android.text.format.Formatter.formatFileSize(this, AttachmentStorage.MAX_ATTACHMENT_BYTES);
            throw new UploadSizeException(getString(R.string.upload_client_limit, limit));
        }
    }

    private void checkUploadResponse(Response response) throws IOException {
        if (response.code() == 413) throw new UploadSizeException(getString(R.string.upload_size_rejected));
        if (!response.isSuccessful()) throw new IOException("Upload failed (HTTP " + response.code() + ")");
    }

    private Slot requestSlot(AccountItem accountItem, File file, DomainBareJid uploadServerUrl, String messageId)
            throws InterruptedException, XMPPException.XMPPErrorException, SmackException, IOException {
        checkUploadPolicy(messageId, true);
        org.jivesoftware.smackx.httpfileupload.HttpFileUploadManager manager =
                org.jivesoftware.smackx.httpfileupload.HttpFileUploadManager.getInstanceFor(accountItem.getConnection());
        org.jivesoftware.smackx.httpfileupload.UploadService service = manager.getDefaultUploadService();
        long size = file.length();
        if (service != null && uploadServerUrl.equals(service.getAddress())) {
            checkServerSize(this, service.getMaxFileSize(), size);
        } else {
            var discovery = org.jivesoftware.smackx.disco.ServiceDiscoveryManager
                    .getInstanceFor(accountItem.getConnection()).discoverInfo(uploadServerUrl);
            var form = org.jivesoftware.smackx.xdata.packet.DataForm.from(discovery);
            var maximum = form == null ? null : form.getField("max-file-size");
            if (maximum != null) {
                checkServerSize(this, UploadSizeError.parseLimit(maximum.getFirstValue()), size);
            }
        }
        MediaType type = activeUpload.protectedUpload ? CONTENT_TYPE : contentType(file);
        try {
            return manager.requestSlot(file.getName(), size, type.toString(), uploadServerUrl);
        } catch (XMPPException.XMPPErrorException rejected) {
            Long limit = UploadSizeError.getLimit(rejected.getStanzaError());
            if (limit == null) throw rejected;
            if (limit > 0) {
                String formatted = android.text.format.Formatter.formatFileSize(this, limit);
                throw new UploadSizeException(getString(R.string.ng_upload_server_limit, formatted));
            }
            throw new UploadSizeException(getString(R.string.upload_size_rejected));
        }
    }

    static void checkServerSize(android.content.Context context, Long maximum, long size) throws IOException {
        if (maximum != null && maximum > 0 && size > maximum) {
            String limit = android.text.format.Formatter.formatFileSize(context, maximum);
            throw new UploadSizeException(context.getString(com.xabber.android.R.string.ng_upload_server_limit, limit));
        }
    }

    private Response uploadFileToSlot(final AccountJid account, final Slot slot, final File file, String messageId)
            throws IOException, NoSuchAlgorithmException, KeyManagementException {

        OkHttpClient client = SecureHttpClient.getClient();

        HttpUrl putUrl = TransferPolicy.secureUrl(slot.getPutUrl().toString());
        TransferPolicy.secureUrl(slot.getGetUrl().toString());
        checkUploadPolicy(messageId, true);
        final ActiveUpload transfer = activeUpload;
        Request.Builder requestBuilder = new Request.Builder().url(putUrl)
                .put(new RequestBody() {
                    @Override public MediaType contentType() { return transfer.protectedUpload ? CONTENT_TYPE : UploadService.this.contentType(file); }
                    @Override public long contentLength() { return file.length(); }
                    @Override public void writeTo(BufferedSink sink) throws IOException {
                        checkUploadPolicy(messageId, true);
                        try (InputStream input = new FileInputStream(file)) {
                            if (transfer.protectedUpload) {
                                byte[] buffer = new byte[32 * 1024];
                                for (int count; (count = input.read(buffer)) != -1; ) {
                                    if (needStop || Thread.currentThread().isInterrupted()) throw new IOException("Upload cancelled");
                                    sink.write(buffer, 0, count);
                                }
                            } else transfer.guard.copy(input, sink.outputStream());
                        }
                        if (!transfer.protectedUpload) transfer.guard.check();
                    }
                });
        // XEP-0363 permits exactly these server-supplied upload headers.
        TransferPolicy.validateUploadHeaders(slot.getHeaders());
        for (Map.Entry<String, String> header : slot.getHeaders().entrySet()) {
            requestBuilder.header(header.getKey(), header.getValue());
        }
        Request request = requestBuilder.build();

        if (client == null) throw new IOException("Cannot create a secure upload connection");
        activeCall = client.newBuilder().followRedirects(false).followSslRedirects(false).build().newCall(request);
        if (needStop || Thread.currentThread().isInterrupted()) throw new IOException("Upload cancelled");
        checkUploadPolicy(messageId, true);
        return activeCall.execute();
    }

    private void checkUploadPolicy(String messageId, boolean readPersistedPolicy) throws IOException {
        if (needStop || Thread.currentThread().isInterrupted() || Application.getInstance().isClosing()) {
            throw new IOException("Upload cancelled");
        }
        ActiveUpload transfer = activeUpload;
        if (transfer == null) throw new IOException("Upload cancelled");
        if (readPersistedPolicy) {
            try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                MessageItem message = realm.where(MessageItem.class)
                        .equalTo(MessageItem.Fields.UNIQUE_ID, messageId).findFirst();
                if (message == null || !transfer.matches(message.getAccount(), message.getUser())) {
                    throw new IOException("The attachment message is no longer available");
                }
                if (message.isOmemoRequired() && !transfer.protectedUpload) transfer.guard.requireEncryption();
            }
        }
        if (!transfer.protectedUpload) transfer.guard.check();
        if (transfer.stickerDescription != null
                && !com.xabber.android.data.extension.filetransfer.JingleAttachmentSender.permitted(transfer.account, transfer.user)) {
            throw new IOException(getString(R.string.ng_stickers_unavailable));
        }
    }

    private void reportFailure(String messageId, Exception exception) {
        ActiveUpload transfer = activeUpload;
        boolean encrypted = transfer != null && (transfer.protectedUpload || transfer.guard.isBlocked());
        String error = transfer != null && transfer.guard.isBlocked() && !transfer.protectedUpload
                ? getString(R.string.ng_upload_encrypted)
                : describeUploadFailure(exception, encrypted);
        if (messageId != null && !Application.getInstance().isClosing()) {
            try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                realm.executeTransaction(transaction -> {
                    MessageItem message = transaction.where(MessageItem.class)
                            .equalTo(MessageItem.Fields.UNIQUE_ID, messageId).findFirst();
                    if (message != null) {
                        if (encrypted) message.setOmemoRequired(true);
                        message.setInProgress(false);
                        message.setError(true);
                        message.setErrorDescription(error);
                    }
                });
            } catch (RuntimeException unavailableStorage) {
                // Preserve the fail-closed upload decision even if the error cannot be persisted.
                LogManager.w(SERVICE_NAME, "Could not persist attachment failure state");
            }
        }
        publishError(messageId, error);
    }

    private static final class ActiveUpload {
        final AccountJid account;
        final UserJid user;
        final PlaintextUploadGuard guard;
        final boolean protectedUpload;
        final com.xabber.android.data.message.AttachmentReply reply;
        final String stickerDescription;
        volatile String messageId;
        ActiveUpload(AccountJid account, UserJid user, String messageId, long requestedEpoch, boolean protectedUpload,
                     com.xabber.android.data.message.AttachmentReply reply, String stickerDescription) {
            this.account = account;
            this.user = user;
            this.messageId = messageId;
            this.protectedUpload = protectedUpload;
            this.reply = reply;
            this.stickerDescription = stickerDescription;
            guard = new PlaintextUploadGuard(() -> requestedEpoch != policyEpoch(account, user)
                    || OmemoSessions.getInstance().isRequired(account, user));
        }
        boolean matches(AccountJid otherAccount, UserJid otherUser) {
            return otherAccount != null && otherUser != null
                    && account.getFullJid().asBareJid().equals(otherAccount.getFullJid().asBareJid())
                    && user.getBareJid().equals(otherUser.getBareJid());
        }
    }

    private MediaType contentType(File file) {
        String mime = com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager.getMimeType(file.getName());
        MediaType type = mime == null ? null : MediaType.parse(mime);
        return type == null ? CONTENT_TYPE : type;
    }

    private String getCompressedDirPath() {
        File directory = new File(getCacheDir(), "attachment-compression");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IllegalStateException("Cannot create image compression directory");
        }
        return directory.getAbsolutePath();
    }

    private String generateErrorDescriptionForFiles(List<String> files, List<String> errors) {
        StringBuilder stringBuilder = new StringBuilder();
        int i = 0;
        for (String file : files) {
            stringBuilder.append(new File(file).getName());
            stringBuilder.append(":\n");
            stringBuilder.append(errors.get(i));
            stringBuilder.append("\n\n");
            i++;
        }
        return stringBuilder.toString();
    }

    private String copyFileToLocalStorage(Uri uri) throws IOException {
        String fileName = UriUtils.getFullFileName(uri);
        File file = AttachmentStorage.createFile(this, fileName);
        boolean copied = false;
        try (InputStream input = getContentResolver().openInputStream(uri);
             OutputStream output = new FileOutputStream(file)) {
            if (input == null) throw new IOException("The file provider returned no data");
            byte[] buffer = new byte[32 * 1024];
            int count;
            long length = 0;
            while ((count = input.read(buffer)) != -1) {
                if (needStop || Thread.currentThread().isInterrupted()) throw new IOException("Upload cancelled");
                if (!activeUpload.protectedUpload) activeUpload.guard.check();
                length += count;
                checkLocalSize(length);
                output.write(buffer, 0, count);
            }
            output.flush();
            copied = true;
            return file.getAbsolutePath();
        } finally {
            if (!copied) file.delete();
        }
    }
}
