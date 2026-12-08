package com.xabber.android.data.extension.httpfileupload;

import com.xabber.android.R;
import com.xabber.android.data.extension.filetransfer.JingleAttachmentSender;
import com.xabber.android.data.extension.omemo.OmemoSessions;

import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Parcelable;
import android.os.ResultReceiver;
import androidx.annotation.Nullable;
import android.webkit.MimeTypeMap;

import com.xabber.android.data.Application;
import com.xabber.android.data.OnLoadListener;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.listeners.OnAccountRemovedListener;
import com.xabber.android.data.connection.ConnectionItem;
import com.xabber.android.data.database.RealmManager;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.file.FileManager;
import com.xabber.android.data.extension.references.RefFile;
import com.xabber.android.data.extension.references.RefMedia;
import com.xabber.android.data.extension.references.ReferencesManager;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.AbstractChat;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.service.UploadService;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPConnectionRegistry;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.disco.ServiceDiscoveryManager;
import org.jivesoftware.smackx.xdata.FormField;
import org.jivesoftware.smackx.mediaelement.element.MediaElement;
import org.jivesoftware.smackx.xdata.packet.DataForm;
import org.jxmpp.jid.BareJid;
import org.jxmpp.jid.DomainBareJid;
import org.jxmpp.jid.Jid;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.realm.Realm;
import io.realm.RealmList;
import io.realm.RealmResults;
import rx.subjects.PublishSubject;

public class HttpFileUploadManager implements OnLoadListener, OnAccountRemovedListener {

    private static final String LOG_TAG = HttpFileUploadManager.class.getSimpleName();
    public static final String OOB_NAMESPACE = "jabber:x:oob";

    private static HttpFileUploadManager instance;
    private Map<BareJid, Jid> uploadServers = new ConcurrentHashMap<>();
    private PublishSubject<ProgressData> progressSubscribe = PublishSubject.create();
    private boolean isUploading;

    private HttpFileUploadManager() {
        XMPPConnectionRegistry.addConnectionCreationListener(connection ->
                ServiceDiscoveryManager.getInstanceFor(connection).addFeature(OOB_NAMESPACE));
    }

    public static HttpFileUploadManager getInstance() {
        if (instance == null) {
            instance = new HttpFileUploadManager();
        }
        return instance;
    }

    public PublishSubject<ProgressData> subscribeForProgress() {
        return progressSubscribe;
    }

    @Override
    public void onLoad() {
        loadAllFromRealm(uploadServers);
    }

    @Override
    public void onAccountRemoved(AccountItem accountItem) {
        BareJid account = accountItem.getAccount().getFullJid().asBareJid();
        uploadServers.remove(account);
        removeFromRealm(account);
    }

    public boolean isFileUploadSupported(AccountJid account) {
        return uploadServers.containsKey(account.getFullJid().asBareJid());
    }

    public void retrySendFileMessage(final MessageItem messageItem, Context context) {
        List<String> notUploadedFilesPaths = new ArrayList<>();

        for (Attachment attachment : messageItem.getAttachments()) {
            if (attachment.getProtectedSource() == null && (attachment.getFileUrl() == null || attachment.getFileUrl().isEmpty()))
                notUploadedFilesPaths.add(attachment.getFilePath());
        }

        // if all attachments have url that they was uploaded. just resend existing message
        if (notUploadedFilesPaths.size() == 0) {
            final AccountJid accountJid = messageItem.getAccount();
            final UserJid userJid = messageItem.getUser();
            final String messageId = messageItem.getUniqueId();
            Application.getInstance().runInBackgroundUserRequest(new Runnable() {
                @Override
                public void run() {
                    MessageManager.getInstance().removeErrorAndResendMessage(accountJid, userJid, messageId);
                }
            });
        }

        // else, upload files that haven't urls. Then write they in existing message and send
        else if (messageItem.isSticker()) uploadSticker(messageItem.getAccount(), messageItem.getUser(),
                notUploadedFilesPaths, messageItem.getText(), messageItem.getUniqueId(), context);
        else uploadFile(messageItem.getAccount(), messageItem.getUser(), notUploadedFilesPaths, null,
                    messageItem.getUniqueId(), context, messageItem.isOmemoRequired());
    }

    public void uploadFile(final AccountJid account, final UserJid user,
                           final List<String> filePaths, Context context) {
        uploadFile(account, user, filePaths, null, null, context);
    }

    public void uploadFileViaUri(final AccountJid account, final UserJid user,
                                 final List<Uri> fileUris, Context context) {
        uploadFile(account, user, null, fileUris,null, context);
    }

    public void uploadFile(final AccountJid account, final UserJid user,
                           final List<String> filePaths, final List<Uri> fileUris,
                           String existMessageId, Context context) {
        uploadFile(account, user, filePaths, fileUris, existMessageId, context, false);
    }

    private void uploadFile(AccountJid account, UserJid user, List<String> filePaths, List<Uri> fileUris,
                            String existMessageId, Context context, boolean alreadyRequiresEncryption) {
        boolean protectedUpload = alreadyRequiresEncryption || OmemoSessions.getInstance().isRequired(account, user);

        String mode = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getString("file_transfer_method", "provider");
        if ("ask".equals(mode) || "direct".equals(mode)) {
            List<Uri> directSources = new ArrayList<>();
            if (fileUris != null) directSources.addAll(fileUris);
            if (filePaths != null) {
                for (String path : filePaths) directSources.add(Uri.fromFile(new File(path)));
            }
            boolean directAvailable = !protectedUpload && !directSources.isEmpty() && existMessageId == null
                    && JingleAttachmentSender.permitted(account, user);
            if ("direct".equals(mode)) {
                if (directAvailable) {
                    confirmDirectTransfer(context, account, user, directSources);
                } else {
                    android.widget.Toast.makeText(context, R.string.ng_direct_transfer_chat_unavailable,
                            android.widget.Toast.LENGTH_LONG).show();
                }
                return;
            }
            if (!isFileUploadSupported(account)) {
                if (directAvailable) confirmDirectTransfer(context, account, user, directSources);
                else android.widget.Toast.makeText(context, R.string.ng_upload_no_service,
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            var dialog = new androidx.appcompat.app.AlertDialog.Builder(context)
                    .setTitle(R.string.ng_transfer_method)
                    .setNegativeButton(android.R.string.cancel, null);
            if (directAvailable) {
                dialog.setItems(new CharSequence[]{context.getText(R.string.ng_transfer_provider),
                                context.getText(R.string.ng_direct_transfer)},
                        (choice, index) -> {
                            if (index == 0) {
                                startProviderUpload(account, user, filePaths, fileUris, existMessageId,
                                        context, protectedUpload);
                            } else confirmDirectTransfer(context, account, user, directSources);
                        });
            } else {
                dialog.setMessage(R.string.ng_transfer_confirmation)
                        .setPositiveButton(R.string.ng_transfer_provider,
                                (confirmation, which) -> startProviderUpload(account, user, filePaths, fileUris,
                                        existMessageId, context, protectedUpload));
            }
            dialog.show();
        } else if ("provider".equals(mode)) {
            startProviderUpload(account, user, filePaths, fileUris, existMessageId, context, protectedUpload);
        } else {
            android.widget.Toast.makeText(context, com.xabber.android.R.string.ng_transfer_disabled,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void confirmDirectTransfer(Context context, AccountJid account, UserJid user, List<Uri> sources) {
        new androidx.appcompat.app.AlertDialog.Builder(context)
                .setTitle(R.string.ng_direct_transfer)
                .setMessage(R.string.ng_direct_transfer_confirmation)
                .setPositiveButton(R.string.ng_transfer_send,
                        (dialog, which) -> JingleAttachmentSender.send(context, account, user, sources))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public void uploadReply(AccountJid account, UserJid user, List<String> paths, List<Uri> uris,
                            Context context, com.xabber.android.data.message.AttachmentReply reply, Runnable started) {
        int count = paths != null ? paths.size() : uris == null ? 0 : uris.size();
        if (count != 1) {
            android.widget.Toast.makeText(context, R.string.ng_reply_attach_one, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!isFileUploadSupported(account)) {
            android.widget.Toast.makeText(context, R.string.ng_upload_no_service, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String mode = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getString("file_transfer_method", "provider");
        Runnable upload = () -> {
            if (startProviderUpload(account, user, paths, uris, null, context, false, reply)) started.run();
        };
        if ("provider".equals(mode)) {
            upload.run();
        } else if ("ask".equals(mode) || "direct".equals(mode)) {
            new androidx.appcompat.app.AlertDialog.Builder(context)
                    .setTitle(R.string.ng_transfer_method)
                    .setMessage(R.string.ng_reply_attach_provider)
                    .setPositiveButton(R.string.ng_transfer_provider, (dialog, button) -> upload.run())
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        } else {
            android.widget.Toast.makeText(context, R.string.ng_transfer_disabled, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void startProviderUpload(AccountJid account, UserJid user, List<String> filePaths,
                                     List<Uri> fileUris, String existMessageId, Context context, boolean protectedUpload) {
        startProviderUpload(account, user, filePaths, fileUris, existMessageId, context, protectedUpload, null);
    }

    private boolean startProviderUpload(AccountJid account, UserJid user, List<String> filePaths,
                                        List<Uri> fileUris, String existMessageId, Context context,
                                        boolean protectedUpload, com.xabber.android.data.message.AttachmentReply reply) {
        return startProviderUpload(account, user, filePaths, fileUris, existMessageId, context,
                protectedUpload, reply, null);
    }

    public void uploadSticker(AccountJid account, UserJid user, List<String> paths, String description,
                              String messageId, Context context) {
        AbstractChat chat = MessageManager.getInstance().getChat(account, user);
        if (chat == null || chat.isPrivateMucChat() || chat.isGroupchat()
                || !JingleAttachmentSender.permitted(account, user)) {
            android.widget.Toast.makeText(context, R.string.ng_stickers_unavailable,
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String mode = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getString("file_transfer_method", "provider");
        Runnable upload = () -> startProviderUpload(account, user, paths, null, messageId, context,
                false, null, description);
        if ("provider".equals(mode)) upload.run();
        else if ("ask".equals(mode) || "direct".equals(mode)) {
            new androidx.appcompat.app.AlertDialog.Builder(context)
                    .setTitle(R.string.ng_stickers)
                    .setMessage(R.string.ng_sticker_provider)
                    .setPositiveButton(R.string.ng_transfer_provider, (dialog, button) -> upload.run())
                    .setNegativeButton(android.R.string.cancel, null).show();
        } else {
            android.widget.Toast.makeText(context, R.string.ng_transfer_disabled,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private boolean startProviderUpload(AccountJid account, UserJid user, List<String> filePaths,
                                        List<Uri> fileUris, String existMessageId, Context context,
                                        boolean protectedUpload, com.xabber.android.data.message.AttachmentReply reply,
                                        String stickerDescription) {
        final long policyEpoch = UploadService.policyEpoch(account,user);
        protectedUpload |= OmemoSessions.getInstance().isRequired(account,user);
        if (isUploading) {
            progressSubscribe.onNext(new ProgressData(0, 0, context.getString(com.xabber.android.R.string.ng_upload_busy),
                    false, null));
            return false;
        }

        isUploading = true;

        final Jid uploadServerUrl = uploadServers.get(account.getFullJid().asBareJid());
        if (uploadServerUrl == null) {
            progressSubscribe.onNext(new ProgressData(0, 0,
                    context.getString(com.xabber.android.R.string.ng_upload_no_service), false, null));
            isUploading = false;
            return false;
        }

        Intent intent = new Intent(context, UploadService.class);
        intent.putExtra(UploadService.KEY_PROTECTED, protectedUpload);
        intent.putExtra(UploadService.KEY_RECEIVER, new UploadReceiver(new Handler()));
        intent.putExtra(UploadService.KEY_ACCOUNT_JID, (Parcelable) account);
        intent.putExtra(UploadService.KEY_USER_JID, user);
        intent.putStringArrayListExtra(UploadService.KEY_FILE_PATHS, filePaths == null ? null : new ArrayList<>(filePaths));
        intent.putParcelableArrayListExtra(UploadService.KEY_FILE_URIS, fileUris == null ? null : new ArrayList<>(fileUris));
        intent.putExtra(UploadService.KEY_UPLOAD_SERVER_URL, (CharSequence) uploadServerUrl);
        intent.putExtra(UploadService.KEY_MESSAGE_ID, existMessageId);
        intent.putExtra(UploadService.KEY_POLICY_EPOCH, policyEpoch);
        intent.putExtra(UploadService.KEY_STICKER_DESCRIPTION, stickerDescription);
        if (reply != null) {
            intent.putExtra(UploadService.KEY_REPLY_ID, reply.id());
            intent.putExtra(UploadService.KEY_REPLY_TO, reply.to());
            intent.putExtra(UploadService.KEY_REPLY_CAPTION, reply.caption());
        }

        if (!com.xabber.android.utils.Utils.startForegroundServiceSafely(context, intent)) {
            isUploading = false;
            progressSubscribe.onNext(new ProgressData(0, 0,
                    context.getString(com.xabber.android.R.string.ng_upload_foreground), false, existMessageId));
            return false;
        }
        return true;
    }

    public void cancelUpload(Context context) {
        isUploading = false;
        progressSubscribe.onNext(new ProgressData(0,0,context.getString(com.xabber.android.R.string.ng_upload_cancelled),false,null));
        Intent intent = new Intent(context, UploadService.class);
        context.stopService(intent);
    }

    private void discoverSupport(AccountJid account, XMPPConnection xmppConnection) throws SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, SmackException.NoResponseException, InterruptedException {

        ServiceDiscoveryManager discoManager = ServiceDiscoveryManager.getInstanceFor(xmppConnection);

        List<DomainBareJid> services;
        try {
            services = discoManager.findServices(org.jivesoftware.smackx.httpfileupload.element.SlotRequest.NAMESPACE, true, false);
        } catch (ClassCastException e) {
            LogManager.exception(this, e);
            return;
        }

        BareJid bareAccount = account.getFullJid().asBareJid();
        if (services.isEmpty()) {
            if (uploadServers.remove(bareAccount) != null) removeFromRealm(bareAccount);
        } else {
            final DomainBareJid uploadServerUrl = services.get(0);
            LogManager.i(this, "Http file upload server: " + uploadServerUrl);
            uploadServers.put(bareAccount, uploadServerUrl);
            saveOrUpdateToRealm(bareAccount, uploadServerUrl);
        }
    }

    public void onAuthorized(final ConnectionItem connectionItem) {
        try {
            discoverSupport(connectionItem.getAccount(), connectionItem.getConnection());
        } catch (SmackException.NotConnectedException | XMPPException.XMPPErrorException
                | SmackException.NoResponseException | InterruptedException e) {
            LogManager.exception(this, e);
        }
    }

    public static ImageSize getImageSizes(String filePath) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(new File(filePath).getAbsolutePath(), options);
        int imageHeight = options.outHeight;
        int imageWidth = options.outWidth;
        return new ImageSize(imageHeight, imageWidth);
    }

    public static class ImageSize {
        private int height;
        private int width;

        public ImageSize(int height, int width) {
            this.height = height;
            this.width = width;
        }

        public int getHeight() {
            return height;
        }

        public int getWidth() {
            return width;
        }
    }


    public static String getMimeType(String path) {
        if (path == null) return "application/octet-stream";
        String fileName = new java.io.File(path).getName();
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length()-1) return "application/octet-stream";
        String extension = fileName.substring(dot+1).toLowerCase(java.util.Locale.ROOT);
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type == null ? "application/octet-stream" : type;
    }

    public static String bodyIncludingFileMessages(org.jivesoftware.smack.packet.Message message) {
        String text = message.getBody();
        if (!message.hasExtension("file-sharing", "urn:xmpp:sfs:0")) return text;
        RealmList<Attachment> files = parseFileMessage(message);
        if (files.isEmpty()) return text;
        if (text == null) {
            String description = com.xabber.android.data.message.StickerMessage.description(message);
            return description == null ? "" : description;
        }
        java.util.Set<String> urls = new java.util.HashSet<>();
        for (Attachment file : files) urls.add(file.getFileUrl());
        String namespace = "urn:xmpp:fallback:0";
        for (ExtensionElement extension : message.getExtensions("fallback", namespace)) {
            if (extension instanceof com.xabber.android.data.message.MessageFallback)
                extension = ((com.xabber.android.data.message.MessageFallback) extension).element;
            if (!(extension instanceof StandardExtensionElement)) continue;
            StandardExtensionElement fallback = (StandardExtensionElement) extension;
            if (!"urn:xmpp:sfs:0".equals(fallback.getAttributeValue("for"))) continue;
            for (StandardExtensionElement body : fallback.getElements()) {
                if (!"body".equals(body.getElementName()) || !namespace.equals(body.getNamespace())) continue;
                String first = body.getAttributeValue("start");
                String last = body.getAttributeValue("end");
                int start = 0;
                int end = text.length();
                if (first != null || last != null) {
                    if (first == null || last == null) continue;
                    try {
                        start = text.offsetByCodePoints(0, Integer.parseInt(first));
                        end = text.offsetByCodePoints(0, Integer.parseInt(last));
                    } catch (NumberFormatException | IndexOutOfBoundsException ignored) {
                        continue;
                    }
                }
                if (end <= start) continue;
                String[] links = text.substring(start, end).trim().split("\\s+");
                if (urls.containsAll(java.util.Arrays.asList(links))) {
                    return text.substring(0, start) + text.substring(end);
                }
            }
        }
        return text;
    }

    public static RealmList<Attachment> parseFileMessage(Stanza packet) {
        RealmList<Attachment> attachments = new RealmList<>();
        if (packet instanceof Message message) {
            var protectedSharing = OmemoSessions.getProtectedFileSharing(message);
            if (protectedSharing != null) {
                try {
                    var download = ProtectedAttachmentMetadata.download(protectedSharing);
                    var metadata = protectedSharing.getFirstElement("file", ProtectedAttachmentMetadata.FILE_METADATA);
                    Attachment attachment = new Attachment();
                    String title = com.xabber.android.service.AttachmentStorage.safeFileName(metadataText(metadata, "name"));
                    String mime = metadataText(metadata, "media-type");
                    attachment.setTitle(title);
                    attachment.setMimeType(mime == null || mime.isEmpty() ? getMimeType(title) : mime);
                    attachment.setFileSize(download.size());
                    attachment.setProtectedSource(ProtectedAttachmentMetadata.seal(attachment, protectedSharing));
                    attachments.add(attachment);
                } catch (java.io.IOException | com.xabber.android.data.security.StorageSecurityException invalid) {
                    // Fail closed; do not reinterpret a protected source as an ordinary download.
                }
                return attachments;
            }
        }

        // parsing data references
        List<RefMedia> refMediaList = ReferencesManager.getMediaFromReferences(packet);
        if (!refMediaList.isEmpty()) {
            for (RefMedia media : refMediaList) {
                attachments.add(refMediaToAttachment(media));
            }
        }

        // parsing data forms
        DataForm dataForm = DataForm.from(packet);
        if (dataForm != null) {

            List<FormField> fields = dataForm.getFields();
            for (FormField field : fields) {
                org.jivesoftware.smackx.xdata.FormFieldChildElement child =
                        field.getFormFieldChildElement(MediaElement.QNAME);
                if (child instanceof MediaElement) {
                    MediaElement media = (MediaElement) child;
                    if (!media.getUris().isEmpty()) attachments.add(mediaToAttachment(media, field.getLabel()));
                }
            }
        }
        java.util.Set<String> knownUrls = new java.util.HashSet<>();
        for (Attachment attachment : attachments) knownUrls.add(attachment.getFileUrl());
        for (ExtensionElement extension : packet.getExtensions("file-sharing", "urn:xmpp:sfs:0")) {
            if (!(extension instanceof StandardExtensionElement)) continue;
            Attachment file = readSharedFile((StandardExtensionElement) extension);
            if (file != null && knownUrls.add(file.getFileUrl())) attachments.add(file);
        }
        for (ExtensionElement extension : packet.getExtensions("x", OOB_NAMESPACE)) {
            if (!(extension instanceof StandardExtensionElement)) continue;
            StandardExtensionElement child = ((StandardExtensionElement) extension).getFirstElement("url", OOB_NAMESPACE);
            if (child == null) continue;
            String url = child.getText();
            if (url == null || !knownUrls.add(url)) continue;
            Uri uri = Uri.parse(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) continue;
            String name = uri.getLastPathSegment();
            if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")
                    || name.equals(".") || name.equals("..")) continue;
            Attachment attachment = new Attachment();
            attachment.setFileUrl(url);
            attachment.setTitle(name);
            attachment.setMimeType(getMimeType(name));
            attachment.setIsImage(FileManager.isImageUrl(url));
            attachments.add(attachment);
        }
        return attachments;
    }

    private static Attachment readSharedFile(StandardExtensionElement sharing) {
        StandardExtensionElement metadata = sharing.getFirstElement("file", "urn:xmpp:file:metadata:0");
        StandardExtensionElement sources = sharing.getFirstElement("sources", "urn:xmpp:sfs:0");
        if (metadata == null || sources == null) return null;
        for (StandardExtensionElement source : sources.getElements()) {
            if (!"url-data".equals(source.getElementName())
                    || !"http://jabber.org/protocol/url-data".equals(source.getNamespace())) continue;
            String url = source.getAttributeValue("target");
            if (url == null) continue;
            Uri uri = Uri.parse(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) continue;
            String name = metadataText(metadata, "name");
            if (name == null || name.isEmpty()) name = uri.getLastPathSegment();
            if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")
                    || name.equals(".") || name.equals("..") || name.indexOf(0) >= 0) continue;
            Attachment attachment = new Attachment();
            attachment.setFileUrl(url);
            attachment.setTitle(name);
            String mime = metadataText(metadata, "media-type");
            attachment.setMimeType(mime == null || mime.isEmpty() ? getMimeType(name) : mime);
            attachment.setIsImage(attachment.getMimeType().startsWith("image/"));
            String size = metadataText(metadata, "size");
            if (size != null) {
                try {
                    long bytes = Long.parseLong(size);
                    if (bytes >= 0) attachment.setFileSize(bytes);
                } catch (NumberFormatException ignored) {
                    // The size is optional. The source remains usable without it.
                }
            }
            return attachment;
        }
        return null;
    }

    private static String metadataText(StandardExtensionElement metadata, String name) {
        StandardExtensionElement child = metadata.getFirstElement(name, metadata.getNamespace());
        return child == null ? null : child.getText();
    }

    private static Attachment refMediaToAttachment(RefMedia media) {
        Attachment attachment = new Attachment();
        attachment.setFileUrl(media.getUri());
        attachment.setIsImage(FileManager.isImageUrl(media.getUri()));

        RefFile file = media.getFile();
        if (file != null) {
            attachment.setTitle(file.getName());
            attachment.setMimeType(file.getMediaType());
            attachment.setDuration(file.getDuration());
            attachment.setFileSize(file.getSize());
            if (file.getHeight() > 0) attachment.setImageHeight(file.getHeight());
            if (file.getWidth() > 0) attachment.setImageWidth(file.getWidth());
        }
        return attachment;
    }

    private static Attachment mediaToAttachment(MediaElement media, String title) {
        Attachment attachment = new Attachment();
        attachment.setTitle(title);
        if (media.getWidth() != null) attachment.setImageWidth(media.getWidth().intValue());
        if (media.getHeight() != null) attachment.setImageHeight(media.getHeight().intValue());
        MediaElement.Uri uri = media.getUris().get(0);
        attachment.setMimeType(uri.getType());
        attachment.setFileUrl(uri.getUri().toString());
        attachment.setIsImage(FileManager.isImageUrl(uri.getUri().toString()));
        return attachment;
    }

    public class UploadReceiver extends ResultReceiver {

        public UploadReceiver(Handler handler) {
            super(handler);
        }

        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            super.onReceiveResult(resultCode, resultData);

            int currentProgress = resultData.getInt(UploadService.KEY_PROGRESS);
            int fileCount = resultData.getInt(UploadService.KEY_FILE_COUNT);
            String messageId = resultData.getString(UploadService.KEY_MESSAGE_ID);
            String error = resultData.getString(UploadService.KEY_ERROR);

            switch (resultCode) {
                case UploadService.UPDATE_PROGRESS_CODE:
                    progressSubscribe.onNext(new ProgressData(fileCount, currentProgress, null, false, messageId));
                    break;
                case UploadService.ERROR_CODE:
                    progressSubscribe.onNext(new ProgressData(fileCount, 0, error, false, messageId));
                    isUploading = false;
                    break;
                case UploadService.COMPLETE_CODE:
                    progressSubscribe.onNext(new ProgressData(fileCount, 100, null, true, messageId));
                    isUploading = false;
                    break;
            }
        }
    }

    public class ProgressData {
        final int fileCount;
        final int progress;
        final String error;
        final boolean completed;
        final String messageId;

        public ProgressData(int fileCount, int progress, String error, boolean completed, String messageId) {
            this.fileCount = fileCount;
            this.progress = progress;
            this.error = error;
            this.completed = completed;
            this.messageId = messageId;
        }

        public int getProgress() {
            return progress;
        }

        @Nullable
        public String getError() {
            return error;
        }

        public boolean isCompleted() {
            return completed;
        }

        public String getMessageId() {
            return messageId;
        }

        public int getFileCount() {
            return fileCount;
        }
    }

    // Realm

    private void saveOrUpdateToRealm(final BareJid account, final Jid server) {
        Application.getInstance().runInBackgroundUserRequest(new Runnable() {
            @Override
            public void run() {
                Realm realm = RealmManager.getInstance().getNewRealm();
                UploadServer item = realm.where(UploadServer.class)
                        .equalTo(UploadServer.Fields.ACCOUNT, account.toString()).findFirst();
                realm.beginTransaction();
                if (item == null) item = new UploadServer(account, server);
                else item.setServer(server);
                realm.copyToRealmOrUpdate(item);
                realm.commitTransaction();
                realm.close();
            }
        });
    }

    private void removeFromRealm(final BareJid account) {
        Application.getInstance().runInBackgroundUserRequest(new Runnable() {
            @Override
            public void run() {
                Realm realm = RealmManager.getInstance().getNewRealm();
                UploadServer item = realm.where(UploadServer.class)
                        .equalTo(UploadServer.Fields.ACCOUNT, account.toString()).findFirst();
                realm.beginTransaction();
                if (item != null) item.deleteFromRealm();
                realm.commitTransaction();
                realm.close();
            }
        });
    }

    private void loadAllFromRealm(Map<BareJid, Jid> uploadServers) {
        uploadServers.clear();
        Realm realm = RealmManager.getInstance().getNewRealm();
        RealmResults<UploadServer> items = realm.where(UploadServer.class).findAll();
        for (UploadServer item : items) {
            uploadServers.put(item.getAccount(), item.getServer());
        }
        realm.close();
    }
}
