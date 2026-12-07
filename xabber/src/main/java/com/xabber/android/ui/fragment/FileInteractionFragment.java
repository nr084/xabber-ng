package com.xabber.android.ui.fragment;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import androidx.fragment.app.Fragment;
import androidx.core.content.FileProvider;
import androidx.appcompat.app.AlertDialog;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;
import androidx.appcompat.widget.PopupMenu;
import android.widget.Toast;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.file.FileManager;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.filedownload.DownloadManager;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.ui.activity.ChatActivity;
import com.xabber.android.ui.activity.ForwardedActivity;
import com.xabber.android.ui.activity.ImageViewerActivity;
import com.xabber.android.ui.adapter.chat.FileMessageVH;
import com.xabber.android.ui.adapter.chat.ForwardedAdapter;
import com.xabber.android.ui.dialog.AttachDialog;
import com.xabber.android.ui.helper.PermissionsRequester;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import io.realm.RealmList;

public class FileInteractionFragment extends Fragment implements FileMessageVH.FileListener,
        AttachDialog.Listener, ForwardedAdapter.ForwardListener {

    private static final String LOG_TAG = FileInteractionFragment.class.getSimpleName();

    private static final String SAVE_ACCOUNT = "com.xabber.android.ui.fragment.ARGUMENT_ACCOUNT";
    private static final String SAVE_USER = "com.xabber.android.ui.fragment.ARGUMENT_USER";
    private static final String SAVE_CURRENT_PICTURE_PATH = "com.xabber.android.ui.fragment.ARGUMENT_CURRENT_PICTURE_PATH";

    public static final int FILE_SELECT_ACTIVITY_REQUEST_CODE = 11;
    private static final int REQUEST_IMAGE_CAPTURE = 12;
    public static final int SHARE_ACTIVITY_REQUEST_CODE = 25;

    private static final int PERMISSIONS_REQUEST_CAMERA = 23;
    private static final int PERMISSIONS_REQUEST_DOWNLOAD_FILE = 24;

    private static final int REQUEST_MICROPHONE = 26;
    private android.media.MediaRecorder voiceRecorder;
    private File voiceFile;
    private AlertDialog voiceDialog;
    private AccountJid recordingAccount;
    private UserJid recordingUser;
    private boolean holdPermissionRequest;
    private AlertDialog playbackDialog;

    private final androidx.activity.result.ActivityResultLauncher<Intent> imageViewer = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK) return;
                String id = ImageViewerActivity.loadedMessageId(result.getData());
                if (id != null && this instanceof ChatFragment chat) chat.refreshPhotoPreview(id);
            });

    private int clickedAttachmentPos;
    private String clickedMessageUID;
    private String currentPicturePath;
    private AccountJid attachmentAccount;
    private UserJid attachmentUser;

    protected AccountJid account;
    protected UserJid user;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            account = savedInstanceState.getParcelable(SAVE_ACCOUNT);
            user = savedInstanceState.getParcelable(SAVE_USER);
            currentPicturePath = savedInstanceState.getString(SAVE_CURRENT_PICTURE_PATH);
            attachmentAccount = savedInstanceState.getParcelable("attachment_account");
            attachmentUser = savedInstanceState.getParcelable("attachment_user");
        }
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(SAVE_ACCOUNT, account);
        outState.putParcelable(SAVE_USER, user);
        outState.putParcelable("attachment_account", attachmentAccount);
        outState.putParcelable("attachment_user", attachmentUser);
        if (!TextUtils.isEmpty(currentPicturePath)) {
            outState.putString(SAVE_CURRENT_PICTURE_PATH, currentPicturePath);
        }
    }

    /** ActivityResult */

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode == REQUEST_IMAGE_CAPTURE || requestCode == FILE_SELECT_ACTIVITY_REQUEST_CODE) {
            boolean sameChat = account != null && account.equals(attachmentAccount)
                    && user != null && user.equals(attachmentUser);
            attachmentAccount = null;
            attachmentUser = null;
            if (!sameChat) {
                if (requestCode == REQUEST_IMAGE_CAPTURE) discardPendingPicture();
                return;
            }
        }
        if (requestCode == REQUEST_IMAGE_CAPTURE && resultCode != Activity.RESULT_OK) {
            discardPendingPicture();
            return;
        }
        if (resultCode != Activity.RESULT_OK) {
            return;
        }

        switch (requestCode) {
            case REQUEST_IMAGE_CAPTURE:
                if (currentPicturePath != null && new File(currentPicturePath).isFile()
                        && new File(currentPicturePath).length() > 0) {
                    uploadFile(currentPicturePath);
                } else {
                    discardPendingPicture();
                    Toast.makeText(getActivity(), R.string.could_not_get_path_to_file, Toast.LENGTH_SHORT).show();
                }
                currentPicturePath = null;
                break;

            case FILE_SELECT_ACTIVITY_REQUEST_CODE:
                if (result == null) return;
                ClipData clipData = null;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.JELLY_BEAN) {
                    clipData = result.getClipData();
                }

                final List<Uri> uris = new ArrayList<>();
                if (clipData != null) {
                    for (int i = 0; i < clipData.getItemCount(); i++) {
                        ClipData.Item item = clipData.getItemAt(i);
                        Uri uri = item.getUri();
                        if (uri != null && "content".equals(uri.getScheme())) uris.add(uri);
                    }
                } else {
                    Uri fileUri = result.getData();
                    if (fileUri != null && "content".equals(fileUri.getScheme())) uris.add(fileUri);
                }

                if (uris.size() == 0) {
                    Toast.makeText(getActivity(), R.string.could_not_get_path_to_file, Toast.LENGTH_SHORT).show();
                    return;
                }

                if (uris.size() > 10) {
                    Toast.makeText(getActivity(), R.string.too_many_files_at_once, Toast.LENGTH_SHORT).show();
                    return;
                }

                // Persist only the URI grants actually returned by the document picker.
                // This keeps a queued upload working if the Activity is recreated.
                if ((result.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
                        && (result.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                    for (Uri uri : uris) {
                        try {
                            requireContext().getContentResolver().takePersistableUriPermission(uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (SecurityException ignored) {
                            // Some providers offer transient grants only; immediate upload still works.
                        }
                    }
                }

                uploadSelectedAttachments(null, uris);
                break;
        }
    }

    /** Permissions */

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        switch (requestCode) {
            case REQUEST_MICROPHONE:
                boolean holdRequest = holdPermissionRequest;
                holdPermissionRequest = false;
                if (!isAdded() || requireActivity().isFinishing()) break;
                if (!PermissionsRequester.isPermissionGranted(grantResults)) {
                    Toast.makeText(requireContext(), R.string.ng_voice_permission, Toast.LENGTH_SHORT).show();
                } else if (holdRequest) {
                    Toast.makeText(requireContext(), R.string.ng_voice_hold_again, Toast.LENGTH_SHORT).show();
                } else {
                    startVoiceRecording();
                }
                break;
            case PERMISSIONS_REQUEST_CAMERA:
                if (PermissionsRequester.isPermissionGranted(grantResults))
                    startCamera();
                else Toast.makeText(getActivity(), R.string.no_permission_to_camera, Toast.LENGTH_SHORT).show();
                break;

            case PERMISSIONS_REQUEST_DOWNLOAD_FILE:
                if (PermissionsRequester.isPermissionGranted(grantResults))
                    openFileOrDownload(clickedMessageUID, clickedAttachmentPos);
                else Toast.makeText(getActivity(), R.string.no_permission_to_write_files, Toast.LENGTH_SHORT).show();
                break;
        }
    }

    /** FileMessageVH.FileListener */

    @Override
    public void onImageClick(int messagePosition, int attachmentPosition, String messageUID) {
        MessageItem messageItem = MessageDatabaseManager.getInstance().getRealmUiThread().where(MessageItem.class)
                .equalTo(MessageItem.Fields.UNIQUE_ID, messageUID).findFirst();

        if (messageItem == null) {
            LogManager.w(LOG_TAG, "onMessageFileClick: null message item. Position: " + messagePosition);
            return;
        }

        Intent intent = messageItem.haveAttachments()
                ? ImageViewerActivity.createIntent(requireContext(), messageUID, attachmentPosition)
                : ImageViewerActivity.createIntent(requireContext(), messageUID, messageItem.getText());
        try {
            imageViewer.launch(intent);
        } catch (ActivityNotFoundException e) {
            LogManager.exception(LOG_TAG, e);
        }
    }

    @Override
    public void onFileClick(int messagePosition, int attachmentPosition, String messageUID) {
        clickedAttachmentPos = attachmentPosition;
        clickedMessageUID = messageUID;
        if (PermissionsRequester.requestFileWritePermissionIfNeeded(
                this, PERMISSIONS_REQUEST_DOWNLOAD_FILE))
            openFileOrDownload(messageUID, attachmentPosition);
    }

    @Override
    public void onDownloadCancel() {
        DownloadManager.getInstance().cancelDownload(getActivity());
    }

    @Override
    public void onUploadCancel() {
        HttpFileUploadManager.getInstance().cancelUpload(getActivity());
    }

    @Override
    public void onDownloadError(String error) {
        Toast.makeText(getActivity(), error, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onFileLongClick(final Attachment attachment, View caller) {
        PopupMenu popupMenu = new PopupMenu(getActivity(), caller);
        popupMenu.inflate(R.menu.menu_file_attachment);
        if (attachment.getProtectedSource() != null) {
            popupMenu.getMenu().findItem(R.id.action_copy_link).setVisible(false);
        }
        popupMenu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                if ((item.getItemId()) == R.id.action_copy_link) {
                    onCopyFileLink(attachment);
                }
                else if ((item.getItemId()) == R.id.action_share) {
                    onShareClick(attachment);
                }
                return true;
            }
        });
        popupMenu.show();
    }

    /** AttachDialog.Listener */

    @Override
    public void onRecentPhotosSend(List<String> paths) {
        uploadFiles(paths);
    }

    @Override
    public void onGalleryClick() {
        rememberAttachmentChat();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Intent picker = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                    .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, 10);
            try {
                startActivityForResult(picker, FILE_SELECT_ACTIVITY_REQUEST_CODE);
                return;
            } catch (ActivityNotFoundException unavailable) {
                // Use the system document picker on devices without the photo picker.
            }
        }
        Intent intent = (new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, FILE_SELECT_ACTIVITY_REQUEST_CODE);
    }

    @Override
    public void onFilesClick() {
        rememberAttachmentChat();
        Intent intent = (new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, FILE_SELECT_ACTIVITY_REQUEST_CODE);
    }

    @Override
    public void onCameraClick() {
        if (PermissionsRequester.requestCameraPermissionIfNeeded(this,
                PERMISSIONS_REQUEST_CAMERA)) startCamera();
    }

    @Override public void onVoiceClick() {
        if (requireContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) startVoiceRecording();
        else requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
    }

    private void startVoiceRecording() {
        if (!beginVoiceCapture()) return;
        View indicator = getLayoutInflater().inflate(R.layout.dialog_voice_recording, null);
        android.widget.Chronometer timer = indicator.findViewById(R.id.voice_recording_timer);
        View dot = indicator.findViewById(R.id.voice_recording_dot);
        var pulse = new android.view.animation.AlphaAnimation(1f, 0.25f);
        pulse.setDuration(600);
        pulse.setRepeatMode(android.view.animation.Animation.REVERSE);
        pulse.setRepeatCount(android.view.animation.Animation.INFINITE);
        voiceDialog = new AlertDialog.Builder(requireContext())
                .setView(indicator)
                .setTitle(R.string.ng_recording_voice)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ng_send_voice, (dialog, which) -> finishVoiceCapture(true))
                .create();
        voiceDialog.setOnDismissListener(dialog -> {
            timer.stop();
            dot.clearAnimation();
            releaseVoiceRecording();
        });
        voiceDialog.show();
        timer.setBase(android.os.SystemClock.elapsedRealtime());
        timer.start();
        dot.startAnimation(pulse);
    }

    protected final boolean beginHeldVoiceCapture() {
        if (requireContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            holdPermissionRequest = true;
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
            return false;
        }
        return beginVoiceCapture();
    }

    private boolean beginVoiceCapture() {
        if (voiceRecorder != null || account == null || user == null) return false;
        recordingAccount = account;
        recordingUser = user;
        try {
            voiceFile = File.createTempFile("voice-", ".m4a", requireContext().getCacheDir());
            voiceRecorder = new android.media.MediaRecorder();
            voiceRecorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            voiceRecorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            voiceRecorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            voiceRecorder.setAudioSamplingRate(44100);
            voiceRecorder.setAudioEncodingBitRate(64000);
            voiceRecorder.setOutputFile(voiceFile.getPath());
            voiceRecorder.prepare();
            voiceRecorder.start();
            return true;
        } catch (java.io.IOException | RuntimeException error) {
            releaseVoiceRecording();
            showVoiceError();
            return false;
        }
    }

    protected final void finishVoiceCapture(boolean send) {
        try {
            if (voiceRecorder == null || !send || !recordingAccount.equals(account)
                    || !recordingUser.equals(user)) return;
            voiceRecorder.stop();
            uploadFile(voiceFile.getPath());
            voiceFile = null;
        } catch (RuntimeException error) {
            showVoiceError();
        } finally {
            releaseVoiceRecording();
        }
    }

    private void showVoiceError() {
        Toast.makeText(requireContext(), R.string.ng_voice_error, Toast.LENGTH_SHORT).show();
    }

    private void releaseVoiceRecording() {
        if (voiceRecorder != null) voiceRecorder.release();
        voiceRecorder = null;
        if (voiceFile != null) voiceFile.delete();
        voiceFile = null;
        voiceDialog = null;
        recordingAccount = null;
        recordingUser = null;
    }

    @Override public void onStop() {
        if (voiceDialog != null) voiceDialog.dismiss();
        releaseVoiceRecording();
        if (playbackDialog != null) playbackDialog.dismiss();
        super.onStop();
    }

    /** Forwarded Listener */

    @Override
    public void onForwardClick(String messageId) {
        startActivity(ForwardedActivity.createIntent(getActivity(), messageId, user, account));
    }

    protected void onAttachButtonPressed() {
        String mode = android.preference.PreferenceManager.getDefaultSharedPreferences(requireContext())
                .getString("file_transfer_method", "provider");
        if ("disabled".equals(mode)) {
            android.widget.Toast.makeText(requireContext(), R.string.ng_transfer_disabled,
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        boolean directPermitted = ("ask".equals(mode) || "direct".equals(mode))
                && com.xabber.android.data.extension.filetransfer.JingleAttachmentSender.permitted(account, user);
        if ("direct".equals(mode) && !directPermitted) {
            android.widget.Toast.makeText(requireContext(), R.string.ng_direct_transfer_chat_unavailable,
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!directPermitted && !HttpFileUploadManager.getInstance().isFileUploadSupported(account)) {
            // show notification
            String serverName = account.getFullJid().getDomain().toString();
            AlertDialog.Builder builder = new AlertDialog.Builder(getActivity());
            builder.setMessage(getActivity().getResources().getString(R.string.error_file_upload_not_support, serverName))
                    .setTitle(getString(R.string.error_sending_file, ""))
                    .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            dialog.dismiss();
                        }
                    });
            AlertDialog dialog = builder.create();
            dialog.show();
            return;
        }

        ((ChatActivity)getActivity()).showAttachDialog();
    }

    private void startCamera() {
        rememberAttachmentChat();
        Intent takePictureIntent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        File image = generatePicturePath();
        if (image == null) {
            Toast.makeText(getActivity(), R.string.could_not_get_path_to_file, Toast.LENGTH_SHORT).show();
            return;
        }
        Uri output = FileManager.getFileUri(image);
        takePictureIntent.putExtra(MediaStore.EXTRA_OUTPUT, output);
        takePictureIntent.setClipData(ClipData.newRawUri("Photo", output));
        takePictureIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        currentPicturePath = image.getAbsolutePath();
        try {
            startActivityForResult(takePictureIntent, REQUEST_IMAGE_CAPTURE);
        } catch (ActivityNotFoundException | SecurityException exception) {
            discardPendingPicture();
            Toast.makeText(getActivity(), R.string.no_permission_to_camera, Toast.LENGTH_SHORT).show();
        }
    }

    private void discardPendingPicture() {
        if (currentPicturePath != null) {
            new File(currentPicturePath).delete();
            currentPicturePath = null;
        }
    }

    private void rememberAttachmentChat() {
        attachmentAccount = account;
        attachmentUser = user;
    }

    private static File generatePicturePath() {
        try {
            File storageDir = getAlbumDir();
            if (storageDir == null) return null;
            return File.createTempFile("IMG_", ".jpg", storageDir);
        } catch (Exception e) {
            LogManager.exception(LOG_TAG, e);
        }
        return null;
    }

    private static File getAlbumDir() {
        File storageDir = new File(Application.getInstance().getCacheDir(), "camera");
        if (!storageDir.isDirectory() && !storageDir.mkdirs()) {
            LogManager.w(LOG_TAG, "Cannot create camera directory");
            return null;
        }

        return storageDir;
    }

    private void uploadFile(String path) {
        List<String> paths = new ArrayList<>();
        paths.add(path);
        uploadSelectedAttachments(paths, null);
    }

    private void uploadFiles(List<String> paths) {
        uploadSelectedAttachments(paths, null);
    }

    protected void uploadSelectedAttachments(List<String> paths, List<Uri> uris) {
        HttpFileUploadManager.getInstance().uploadFile(account, user, paths, uris, null, requireActivity());
    }

    private void onShareClick(Attachment attachment) {
        if (attachment == null) return;
        String path = attachment.getFilePath();

        if (path != null) {
            File file = new File(path);
            if (file.exists()) {
                startActivityForResult(FileManager.getIntentForShareFile(file),
                        SHARE_ACTIVITY_REQUEST_CODE);
                return;
            }
        }
        Toast.makeText(getActivity(), R.string.FILE_NOT_FOUND, Toast.LENGTH_SHORT).show();
    }

    private void onCopyFileLink(Attachment attachment) {
        if (attachment == null) return;
        String url = attachment.getFileUrl();

        ClipboardManager clipboardManager = ((ClipboardManager)
                getActivity().getSystemService(Context.CLIPBOARD_SERVICE));
        if (clipboardManager != null)
            clipboardManager.setPrimaryClip(ClipData.newPlainText(url, url));
        Toast.makeText(getActivity(), R.string.toast_link_copied, Toast.LENGTH_SHORT).show();
    }

    private void playAudioAttachment(File file) {
        if (playbackDialog != null) playbackDialog.dismiss();
        android.media.MediaPlayer player = new android.media.MediaPlayer();
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ng_play_audio)
                .setMessage(file.getName())
                .setNegativeButton(android.R.string.cancel, null).create();
        try (java.io.FileInputStream input = new java.io.FileInputStream(file)) {
            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            player.setDataSource(input.getFD());
            dialog.setOnDismissListener(ignored -> {
                player.release();
                if (playbackDialog == dialog) playbackDialog = null;
            });
            player.setOnPreparedListener(ready -> { if (dialog.isShowing()) ready.start(); });
            player.setOnCompletionListener(done -> dialog.dismiss());
            player.setOnErrorListener((failed, what, extra) -> {
                dialog.dismiss();
                if (isAdded()) Toast.makeText(requireContext(), R.string.toast_could_not_open_file, Toast.LENGTH_SHORT).show();
                return true;
            });
            playbackDialog = dialog;
            dialog.show();
            player.prepareAsync();
        } catch (java.io.IOException | RuntimeException error) {
            if (dialog.isShowing()) dialog.dismiss();
            else player.release();
            Toast.makeText(requireContext(), R.string.toast_could_not_open_file, Toast.LENGTH_SHORT).show();
        }
    }

    private void openFileOrDownload(String messageUID, int attachmentPosition) {
        MessageItem messageItem = MessageDatabaseManager.getInstance().getRealmUiThread().where(MessageItem.class)
                .equalTo(MessageItem.Fields.UNIQUE_ID, messageUID).findFirst();

        if (messageItem == null) {
            LogManager.w(LOG_TAG, "onMessageFileClick: null message item. UID: " + messageUID);
            return;
        }

        if (messageItem.haveAttachments()) {
            RealmList<Attachment> fileAttachments = new RealmList<>();
            for (Attachment attachment : messageItem.getAttachments()) {
                if (!attachment.isImage()) fileAttachments.add(attachment);
            }

            if (attachmentPosition < 0 || attachmentPosition >= fileAttachments.size()) return;
            Attachment attachment = fileAttachments.get(attachmentPosition);
            if (attachment == null) return;

            if (attachment.getFilePath() != null) {
                File file = new File(attachment.getFilePath());
                if (!file.exists()) {
                    MessageManager.setAttachmentLocalPathToNull(attachment.getUniqueId());
                    return;
                }

                String mime = attachment.getMimeType();
                if ((mime != null && mime.startsWith("audio/")) || file.getName().endsWith(".m4a")) {
                    playAudioAttachment(file);
                    return;
                }
                Intent i = new Intent(Intent.ACTION_VIEW);
                String path = attachment.getFilePath();
                i.setDataAndType(FileProvider.getUriForFile(getActivity(),
                        getActivity().getApplicationContext().getPackageName()
                                + ".provider", new File(path)), attachment.getMimeType());
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                try {
                    startActivity(i);
                } catch (ActivityNotFoundException e) {
                    LogManager.exception(LOG_TAG, e);
                    Toast.makeText(getActivity(), R.string.toast_could_not_open_file, Toast.LENGTH_SHORT).show();
                }

            } else DownloadManager.getInstance().downloadFile(attachment, account, getActivity());
        }
    }

}
