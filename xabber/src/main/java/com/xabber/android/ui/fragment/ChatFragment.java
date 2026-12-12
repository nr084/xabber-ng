package com.xabber.android.ui.fragment;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.widget.Toolbar;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import androidx.appcompat.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.xabber.android.R;
import com.xabber.android.data.notification.NotificationChannelUtils;
import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.listeners.OnAccountChangedListener;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.BaseEntity;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.attention.AttentionManager;
import com.xabber.android.data.extension.capability.CapabilitiesManager;
import com.xabber.android.data.extension.capability.ClientInfo;
import com.xabber.android.data.extension.cs.ChatStateManager;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.extension.mam.LastHistoryLoadFinishedEvent;
import com.xabber.android.data.extension.mam.LastHistoryLoadStartedEvent;
import com.xabber.android.data.extension.mam.NextMamManager;
import com.xabber.android.data.extension.mam.PreviousHistoryLoadFinishedEvent;
import com.xabber.android.data.extension.mam.PreviousHistoryLoadStartedEvent;
import com.xabber.android.data.extension.muc.MUCManager;
import com.xabber.android.data.extension.muc.RoomChat;
import com.xabber.android.data.extension.muc.RoomState;
import com.xabber.android.data.extension.otr.AuthAskEvent;
import com.xabber.android.data.extension.otr.OTRManager;
import com.xabber.android.data.extension.otr.SecurityLevel;
import com.xabber.android.data.extension.omemo.OmemoPolicyChangedEvent;
import com.xabber.android.data.security.StorageSecurityException;
import com.xabber.android.data.extension.omemo.OmemoSessions;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.AbstractChat;
import com.xabber.android.data.message.ClipManager;
import com.xabber.android.data.message.ForwardManager;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.data.message.MessageReactions;
import com.xabber.android.data.message.MessageUpdateEvent;
import com.xabber.android.data.message.NewIncomingMessageEvent;
import com.xabber.android.data.message.NewMessageEvent;
import com.xabber.android.data.message.RegularChat;
import com.xabber.android.data.message.chat.ChatManager;
import com.xabber.android.data.notification.NotificationManager;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.ui.activity.ChatActivity;
import com.xabber.android.ui.activity.ContactActivity;
import com.xabber.android.ui.activity.ContactEditActivity;
import com.xabber.android.ui.activity.OmemoDevicesActivity;
import com.xabber.android.ui.activity.QuestionActivity;
import com.xabber.android.ui.adapter.CustomMessageMenuAdapter;
import com.xabber.android.ui.adapter.ResourceAdapter;
import com.xabber.android.ui.adapter.chat.IncomingMessageVH;
import com.xabber.android.ui.adapter.chat.MessageVH;
import com.xabber.android.ui.adapter.chat.MessagesAdapter;
import com.xabber.android.ui.color.ColorManager;
import com.xabber.android.ui.dialog.ChatExportDialogFragment;
import com.xabber.android.ui.dialog.ChatHistoryClearDialog;
import com.xabber.android.ui.helper.PermissionsRequester;
import com.xabber.android.ui.widget.CustomMessageMenu;
import com.xabber.android.ui.widget.ForwardPanel;
import com.xabber.android.utils.StringUtils;
import com.xabber.android.utils.Utils;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.jivesoftware.smack.packet.Presence;
import org.jxmpp.jid.Jid;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.jid.parts.Resourcepart;
import org.jxmpp.stringprep.XmppStringprepException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

import io.realm.RealmResults;

public class ChatFragment extends FileInteractionFragment implements PopupMenu.OnMenuItemClickListener,
        View.OnClickListener, Toolbar.OnMenuItemClickListener, MessageVH.MessageClickListener,
        MessagesAdapter.Listener, AdapterView.OnItemClickListener, PopupWindow.OnDismissListener,
        OnAccountChangedListener, ForwardPanel.OnCloseListener, MessagesAdapter.AnchorHolder,
        IncomingMessageVH.BindListener {

    public static final String ARGUMENT_ACCOUNT = "ARGUMENT_ACCOUNT";
    public static final String ARGUMENT_USER = "ARGUMENT_USER";
    private static final String LOG_TAG = ChatFragment.class.getSimpleName();
    private final long STOP_TYPING_DELAY = 4000; // in ms
    private static final int PERMISSIONS_REQUEST_EXPORT_CHAT = 22;

    private EditText inputView;
    private ImageButton sendButton;
    private TextView sendTimerBadge;
    private boolean restoreChatPosition;
    private boolean textFormattingEnabled;
    private TextView ephemeralNotice;
    private final Runnable hideEphemeralNotice = () -> ephemeralNotice.setVisibility(View.GONE);
    private int sendMode;

    private static final long[] SEND_DURATIONS = {0, 30, 300, 3600, 86400, 0};
    private static final int SEND_SPOILER = 5;
    private static final int[] SEND_MODE_LABELS = {R.string.ng_send_immediately,
            R.string.ng_ephemeral_30_seconds, R.string.ng_ephemeral_5_minutes,
            R.string.ng_ephemeral_1_hour, R.string.ng_ephemeral_1_day, R.string.ng_spoiler};
    private static final int[] SEND_TIMER_LABELS = {0, R.string.ng_ephemeral_badge_seconds,
            R.string.ng_ephemeral_badge_minutes, R.string.ng_ephemeral_badge_hour, R.string.ng_ephemeral_badge_day, R.string.ng_spoiler_badge};
    private View editBanner;
    private View cancelEditButton;
    private android.widget.FrameLayout emojiPanel;
    private String editingMessageId;
    private boolean savingEdit;
    private View messageMenuAnchor;
    private View voiceRecordingRow;
    private TextView voiceRecordingTime;
    private int voicePointer = -1;
    private float voiceStartX;
    private long voiceStartTime;
    private boolean voiceGestureConsumed;
    private final Runnable voiceTimer = this::refreshVoiceTime;
    private ImageButton attachButton;
    private Boolean modernComposerProtocol;
    private int protocolLookup;
    private View composerSecurityRow;
    private ImageView composerSecurityIcon;
    private TextView composerSecurityTitle;
    private View lastHistoryProgressBar;
    private View roomHistoryNotice;
    private final Runnable showRoomHistoryNotice = () -> roomHistoryNotice.setVisibility(View.VISIBLE);
    private View previousHistoryProgressBar;

    private ViewStub stubNotify;
    private View notifyLayout;
    private TextView tvNotifyTitle;
    private TextView tvNotifyAction;

    private RecyclerView realmRecyclerView;
    private MessagesAdapter chatMessageAdapter;
    private LinearLayoutManager layoutManager;
    private View placeholder;
    private LinearLayout inputLayout;
    private ViewStub stubJoin;
    private LinearLayout joinLayout;
    private RelativeLayout btnScrollDown;
    private TextView tvNewReceivedCount;
    private View interactionView;
    private TextView tvCount;
    private ImageView ivClose;
    private ImageView ivDelete;
    private ImageView ivCopy;
    private View selectionEdit;
    private android.widget.FrameLayout selectionReactions;
    private final java.util.Set<String> sendingReactions = new java.util.HashSet<>();
    private TextView tvTopDate;

    boolean isInputEmpty = true;
    private boolean skipOnTextChanges = false;


    private ChatViewerFragmentListener listener;

    private MessageItem clickedMessageItem;

    private Timer stopTypingTimer = new Timer();

    private boolean historyIsLoading = false;
    private RealmResults<MessageItem> messageItems;

    private List<HashMap<String, String>> menuItems = null;


    private Intent notifyIntent;

    private ForwardPanel forwardPanel;
    private List<String> forwardIds = new ArrayList<>();
    private String pendingReplyId;
    private String pendingReplyTo;

    public static ChatFragment newInstance(AccountJid account, UserJid user) {
        ChatFragment fragment = new ChatFragment();

        Bundle arguments = new Bundle();
        arguments.putParcelable(ARGUMENT_ACCOUNT, account);
        arguments.putParcelable(ARGUMENT_USER, user);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public void onAttach(Activity activity) {
        super.onAttach(activity);

        try {
            listener = (ChatViewerFragmentListener) activity;
            listener.registerChatFragment(this);
        } catch (ClassCastException e) {
            throw new ClassCastException(activity.toString()
                    + " must implement ChatViewerFragmentListener");
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            ArrayList<String> restored = savedInstanceState.getStringArrayList("joinedConferences");
            if (restored != null) joinedConferences.addAll(restored);
            ArrayList<String> restoredForwardIds = savedInstanceState.getStringArrayList("forwardIds");
            if (restoredForwardIds != null) forwardIds = restoredForwardIds;
            pendingReplyId = savedInstanceState.getString("pendingReplyId");
            pendingReplyTo = savedInstanceState.getString("pendingReplyTo");
        }

        Bundle args = getArguments();
        account = args.getParcelable(ARGUMENT_ACCOUNT);
        user = args.getParcelable(ARGUMENT_USER);
        restoreSendMode();

        LogManager.i(this, "onCreate " + user);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        super.onCreateView(inflater, container, savedInstanceState);

        View view = inflater.inflate(R.layout.fragment_chat, container, false);

        ephemeralNotice = view.findViewById(R.id.ng_ephemeral_notice);
        tvNewReceivedCount = view.findViewById(R.id.tvNewReceivedCount);
        btnScrollDown = view.findViewById(R.id.btnScrollDown);
        btnScrollDown.setOnClickListener(this);

        sendButton = (ImageButton) view.findViewById(R.id.button_send_message);
        sendTimerBadge = view.findViewById(R.id.ng_send_timer_badge);
        restoreChatPosition = true;
        sendButton.setColorFilter(ColorManager.getInstance().getAccountPainter().getGreyMain());

        View emojiButton = view.findViewById(R.id.button_emoji);
        emojiButton.setContentDescription(getString(R.string.ng_emoji_and_stickers));
        emojiPanel = view.findViewById(R.id.ng_emoji_panel);
        emojiButton.setOnClickListener(anchor -> toggleEmojiPanel());
        emojiButton.setOnLongClickListener(anchor -> {
            openStickerPicker();
            return true;
        });
        editBanner = view.findViewById(R.id.ng_edit_banner);
        cancelEditButton = view.findViewById(R.id.ng_cancel_edit);
        cancelEditButton.setOnClickListener(v -> finishEditing());
        view.findViewById(R.id.ng_chat_subscription_accept).setOnClickListener(clicked -> answerSubscription(view, true));
        view.findViewById(R.id.ng_chat_subscription_decline).setOnClickListener(clicked -> answerSubscription(view, false));
        composerSecurityRow = view.findViewById(R.id.ng_composer_security_row);
        composerSecurityIcon = view.findViewById(R.id.ng_composer_security_icon);
        composerSecurityTitle = view.findViewById(R.id.ng_composer_security_title);
        composerSecurityRow.setOnClickListener(this::showSecurityMenu);

        attachButton = (ImageButton) view.findViewById(R.id.button_attach);
        attachButton.setOnClickListener(v -> openAttachmentPicker());


        lastHistoryProgressBar = view.findViewById(R.id.chat_last_history_progress_bar);
        roomHistoryNotice = view.findViewById(R.id.ng_room_history_notice);
        previousHistoryProgressBar = view.findViewById(R.id.chat_previous_history_progress_bar);


        // to avoid strange bug on some 4.x androids
        inputLayout = (LinearLayout) view.findViewById(R.id.input_layout);
        inputLayout.setBackgroundColor(ColorManager.getInstance().getChatInputBackgroundColor());

        // interaction view
        interactionView = view.findViewById(R.id.interactionView);
        tvCount = view.findViewById(R.id.tvCount);
        ivClose = view.findViewById(R.id.ivClose);
        ivClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeInteractionPanel();
            }
        });
        selectionEdit = view.findViewById(R.id.ivSelectionEdit);
        selectionReactions = view.findViewById(R.id.selection_reaction_panel);
        selectionEdit.setOnClickListener(viewToEdit -> {
            MessageItem message = singleSelectedMessage();
            if (message != null) {
                closeInteractionPanel();
                editSelectedMessage(message);
            }
        });
        view.findViewById(R.id.ivSelectionMore).setOnClickListener(anchor -> {
            PopupMenu popup = new PopupMenu(requireContext(), anchor);
            popup.getMenu().add(R.string.ng_composer_forward_selected);
            popup.setOnMenuItemClickListener(item -> {
                ArrayList<String> selection = new ArrayList<>(chatMessageAdapter.getCheckedItemIds());
                closeInteractionPanel();
                if (!selection.isEmpty()) openChooserForForward(selection);
                return true;
            });
            popup.show();
        });
        ivDelete = view.findViewById(R.id.ivDelete);
        ivDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MessageManager.getInstance()
                        .removeMessage(new ArrayList<>(chatMessageAdapter.getCheckedItemIds()));
                closeInteractionPanel();
            }
        });
        ivCopy = view.findViewById(R.id.ivCopy);
        ivCopy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipManager.copyMessagesToClipboard(new ArrayList<>(chatMessageAdapter.getCheckedItemIds()));
                closeInteractionPanel();
            }
        });

        sendButton.setOnClickListener(v -> {
            if (!isInputEmpty && voiceStartTime == 0) sendMessage();
        });
        sendButton.setOnLongClickListener(v -> {
            if (editingMessageId != null || voiceStartTime != 0) return false;
            showSendOptions();
            return true;
        });
        voiceRecordingRow = view.findViewById(R.id.ng_voice_recording_row);
        voiceRecordingTime = view.findViewById(R.id.ng_voice_recording_time);
        attachButton.setOnTouchListener((button, event) -> onAttachmentButtonTouch(event));
        attachButton.setOnLongClickListener(v -> {
            if (editingMessageId != null) return false;
            if (voicePointer == -1) {
                onVoiceClick();
            } else {
                voiceGestureConsumed = true;
                if (beginHeldVoiceCapture()) showHeldVoiceRecording();
            }
            return true;
        });

        setUpInputView(view);
        inputView.setOnClickListener(v -> hideEmojiPanel());

        realmRecyclerView = (RecyclerView) view.findViewById(R.id.chat_messages_recycler_view);
        attachQuoteSwipe();

        layoutManager = new LinearLayoutManager(getActivity());
        realmRecyclerView.setLayoutManager(layoutManager);

        layoutManager.setStackFromEnd(true);


        realmRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);

                if (dy < 0) loadHistoryIfNeed();
                showScrollDownButtonIfNeed();

                /** Necessary for
                 *  @see MessageVH#bind ()
                 *  and set DATE alpha */
                updateTopDateIfNeed();
            }
        });

        stubNotify = (ViewStub) view.findViewById(R.id.stubNotify);
        stubJoin = (ViewStub) view.findViewById(R.id.stubJoin);

        setChat(account, user);

        if (SettingsManager.chatsShowBackground()) {
            if (SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark) {
                view.setBackgroundResource(R.drawable.chat_background_repeat_dark);
            } else {
                view.setBackgroundResource(R.drawable.chat_background_repeat);
            }
        } else {
            view.setBackgroundColor(ColorManager.getInstance().getChatBackgroundColor());
        }

        placeholder = view.findViewById(R.id.placeholder);
        placeholder.setOnClickListener(this);

        tvTopDate = view.findViewById(R.id.tvTopDate);

        updateComposerSecurity();

        return view;
    }

    private void openAttachmentPicker() {
        var sessions = OmemoSessions.getInstance();
        var protocol = sessions.outgoingProtocol(account, user);
        if (protocol == SettingsManager.RequiredChatEncryption.monocles_pq) {
            showPqAttachmentUnavailable();
            return;
        }
        if (pendingReplyId != null && !allowsPlainReactions()) {
            Toast.makeText(requireContext(), R.string.ng_reply_encrypted, Toast.LENGTH_LONG).show();
            return;
        }
        if (!requiresOmemo()) {
            onAttachButtonPressed();
            return;
        }
        AccountJid owner = account;
        UserJid peer = user;
        attachButton.setEnabled(false);
        Application.getInstance().runInBackgroundUserRequest(() -> {
            int error = sessions.attachmentReadinessError(owner, peer);
            Application.getInstance().runOnUiThread(() -> {
                if (!isAdded() || getView() == null) return;
                attachButton.setEnabled(true);
                if (!isResumed() || !owner.equals(account) || !peer.equals(user)) return;
                if (sessions.outgoingProtocol(owner, peer) == SettingsManager.RequiredChatEncryption.monocles_pq) {
                    showPqAttachmentUnavailable();
                    return;
                }
                if (error == 0) {
                    modernComposerProtocol = true;
                    updateComposerSecurity();
                    onAttachButtonPressed();
                } else {
                    new AlertDialog.Builder(requireContext())
                            .setMessage(error)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.ng_composer_open_devices,
                                    (dialog, button) -> openOmemoDevices())
                            .show();
                }
            });
        });
    }

    private void showPqAttachmentUnavailable() {
        new AlertDialog.Builder(requireContext())
                .setMessage(R.string.ng_monocles_attachments_unavailable)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private boolean onAttachmentButtonTouch(android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                voicePointer = event.getPointerId(0);
                voiceStartX = event.getRawX();
                voiceGestureConsumed = false;
                break;
            case android.view.MotionEvent.ACTION_MOVE:
                if (voiceStartTime != 0 && voiceStartX - event.getRawX() >= Utils.dipToPx(64, requireContext()))
                    endHeldVoiceRecording(false);
                break;
            case android.view.MotionEvent.ACTION_POINTER_DOWN:
            case android.view.MotionEvent.ACTION_CANCEL:
            case android.view.MotionEvent.ACTION_UP:
                if (voiceGestureConsumed) {
                    endHeldVoiceRecording(event.getActionMasked() == android.view.MotionEvent.ACTION_UP);
                    attachButton.setPressed(false);
                    attachButton.cancelLongPress();
                    voicePointer = -1;
                    voiceGestureConsumed = false;
                    return true;
                }
                voicePointer = -1;
                break;
            default:
        }
        return voiceGestureConsumed;
    }

    private void showHeldVoiceRecording() {
        voiceStartTime = android.os.SystemClock.elapsedRealtime();
        updateSendTimerBadge();
        hideEmojiPanel();
        voiceRecordingRow.setVisibility(View.VISIBLE);
        voiceRecordingTime.setTextColor(voiceRecordingColor());
        inputView.setAlpha(0f);
        inputView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        requireView().findViewById(R.id.button_emoji).setVisibility(View.GONE);
        attachButton.getParent().requestDisallowInterceptTouchEvent(true);
        animateVoiceIcon(R.drawable.ng_voice_mic, true);
        refreshVoiceTime();
    }

    private void refreshVoiceTime() {
        if (voiceStartTime == 0) return;
        long tenths = (android.os.SystemClock.elapsedRealtime() - voiceStartTime) / 100;
        voiceRecordingTime.setText(getString(R.string.ng_voice_elapsed, tenths / 600, (tenths / 10) % 60, tenths % 10));
        voiceRecordingTime.postDelayed(voiceTimer, 100);
    }

    private void endHeldVoiceRecording(boolean released) {
        if (voiceStartTime == 0) return;
        boolean longEnough = android.os.SystemClock.elapsedRealtime() - voiceStartTime >= 3000;
        voiceStartTime = 0;
        voiceRecordingTime.removeCallbacks(voiceTimer);
        voiceRecordingRow.setVisibility(View.GONE);
        inputView.setAlpha(1f);
        inputView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        requireView().findViewById(R.id.button_emoji).setVisibility(View.VISIBLE);
        attachButton.getParent().requestDisallowInterceptTouchEvent(false);
        animateVoiceIcon(R.drawable.ic_send, false);
        finishVoiceCapture(released && longEnough);
    }

    private int voiceRecordingColor() {
        return SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? 0xFFFF8189 : 0xFFAE2631;
    }

    private void animateVoiceIcon(int drawable, boolean recording) {
        sendButton.animate().cancel();
        sendButton.animate().alpha(.15f).scaleX(.88f).scaleY(.88f).setDuration(80)
                .withEndAction(() -> {
                    sendButton.setImageResource(drawable);
                    if (recording) {
                        sendButton.setColorFilter(voiceRecordingColor());
                        sendButton.setContentDescription(getString(R.string.ng_recording_voice));
                    } else {
                        updateSendButtonSecurityLevel();
                        updateComposerSecurity();
                        setUpInputViewButtons();
                    }
                    sendButton.animate().alpha(1).scaleX(1).scaleY(1).setDuration(120).start();
                }).start();
    }

    private void toggleEmojiPanel() {
        if (emojiPanel.getVisibility() == View.VISIBLE) {
            hideEmojiPanel();
            return;
        }

        Context context = requireContext();
        ChatActivity.hideKeyboard(requireActivity());
        var content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(ColorManager.getInstance().getChatInputBackgroundColor());

        var footer = new LinearLayout(context);
        footer.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        footer.setPadding(Utils.dipToPx(12f, context), 0, Utils.dipToPx(12f, context), 0);
        var keyboard = new androidx.appcompat.widget.AppCompatButton(context, null,
                androidx.appcompat.R.attr.borderlessButtonStyle);
        keyboard.setText(R.string.ng_emoji_keyboard);
        keyboard.setAllCaps(false);
        keyboard.setMinHeight(Utils.dipToPx(48f, context));
        keyboard.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_keyboard_black_24dp, 0, 0, 0);
        keyboard.setCompoundDrawableTintList(keyboard.getTextColors());
        keyboard.setCompoundDrawablePadding(Utils.dipToPx(8f, context));
        keyboard.setOnClickListener(view -> openKeyboard());
        footer.addView(keyboard, new LinearLayout.LayoutParams(-2, -2));
        var picker = new androidx.emoji2.emojipicker.EmojiPickerView(context, null);
        int height = Math.min(Utils.dipToPx(300f, context),
                Math.max(Utils.dipToPx(116f, context), requireView().getHeight() / 2));
        content.addView(picker, new LinearLayout.LayoutParams(-1, height));
        picker.setOnEmojiPickedListener(item -> setInputTextAtCursor(item.getEmoji()));
        content.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        emojiPanel.addView(content);
        emojiPanel.setVisibility(View.VISIBLE);
    }

    private com.xabber.android.ui.dialog.StickerPickerDialog stickerPicker;

    private void openStickerPicker() {
        if (stickerPicker != null && stickerPicker.isShowing()) return;
        hideEmojiPanel();
        ChatActivity.hideKeyboard(requireActivity());
        stickerPicker = new com.xabber.android.ui.dialog.StickerPickerDialog(requireContext(), sticker -> {
            if (!isAdded() || getView() == null) return;
            if (!supportsOmemo(getChat()) || !allowsPlainReactions()) {
                Toast.makeText(requireContext(), R.string.ng_stickers_unavailable, Toast.LENGTH_LONG).show();
                return;
            }
            AccountJid owner = account;
            UserJid recipient = user;
            Context context = requireContext().getApplicationContext();
            Application.getInstance().runInBackgroundUserRequest(() -> {
                try {
                    java.io.File file = sticker.writeTo(context.getCacheDir());
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        if (!isAdded() || getView() == null || !owner.equals(account) || !recipient.equals(user)) {
                            file.delete();
                            return;
                        }
                        HttpFileUploadManager.getInstance().uploadSticker(owner, recipient,
                                java.util.Collections.singletonList(file.getPath()), sticker.description(), null,
                                requireActivity());
                    });
                } catch (java.io.IOException error) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                            Toast.makeText(context, R.string.ng_sticker_create_failed, Toast.LENGTH_SHORT).show());
                }
            });
        });
        stickerPicker.show();
    }

    @Override public void onDestroyView() {
        ++supportRequest;
        notifyLayout = null;
        tvNotifyTitle = null;
        tvNotifyAction = null;
        notifyIntent = null;
        ephemeralNotice.removeCallbacks(hideEphemeralNotice);
        roomHistoryNotice.removeCallbacks(showRoomHistoryNotice);
        if (stickerPicker != null) {
            stickerPicker.dismiss();
            stickerPicker = null;
        }
        super.onDestroyView();
    }

    private void hideEmojiPanel() {
        if (emojiPanel == null) return;
        emojiPanel.setVisibility(View.GONE);
        emojiPanel.removeAllViews();
    }

    private void openKeyboard() {
        hideEmojiPanel();
        inputView.requestFocus();
        var keyboard = requireContext().getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) keyboard.showSoftInput(inputView,
                android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    private void attachQuoteSwipe() {
        final float density = getResources().getDisplayMetrics().density;
        final float maxOffset = 58 * density;
        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(0,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public int getSwipeDirs(RecyclerView recycler, RecyclerView.ViewHolder holder) {
                if (chatMessageAdapter == null || chatMessageAdapter.isSelectingMessages()
                        || !(holder instanceof com.xabber.android.ui.adapter.chat.MessageVH)) return 0;
                MessageItem message = chatMessageAdapter.getMessageItem(holder.getBindingAdapterPosition());
                return canQuote(message) || protocolReplyReference(message) != null ? ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT : ItemTouchHelper.RIGHT;
            }

            @Override
            public boolean onMove(RecyclerView recycler, RecyclerView.ViewHolder source,
                                  RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public float getSwipeThreshold(RecyclerView.ViewHolder holder) {
                return Math.min(1f, 64 * density / holder.itemView.getWidth());
            }

            @Override
            public float getSwipeEscapeVelocity(float defaultValue) {
                return defaultValue * 2;
            }

            @Override
            public void onChildDraw(android.graphics.Canvas canvas, RecyclerView recycler,
                                    RecyclerView.ViewHolder holder, float dx, float dy, int state, boolean active) {
                float offset = Math.copySign(Math.min(Math.abs(dx), maxOffset), dx);
                super.onChildDraw(canvas, recycler, holder, offset, dy, state, active);
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder holder, int direction) {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION || chatMessageAdapter == null) return;
                MessageItem message = chatMessageAdapter.getMessageItem(position);
                chatMessageAdapter.notifyItemChanged(position);
                if (direction == ItemTouchHelper.RIGHT) {
                    requireActivity().finish();
                } else {
                    replyOrQuote(message);
                }
            }
        };
        var emptyAreaSwipe = new android.view.GestureDetector(requireContext(),
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(android.view.MotionEvent event) {
                        View row = realmRecyclerView.findChildViewUnder(event.getX(), event.getY());
                        return row == null || !(realmRecyclerView.getChildViewHolder(row)
                                instanceof com.xabber.android.ui.adapter.chat.MessageVH);
                    }

                    @Override public boolean onFling(android.view.MotionEvent start, android.view.MotionEvent end,
                                                     float velocityX, float velocityY) {
                        if (start == null || chatMessageAdapter == null || chatMessageAdapter.isSelectingMessages())
                            return false;
                        View row = realmRecyclerView.findChildViewUnder(start.getX(), start.getY());
                        if (row != null && realmRecyclerView.getChildViewHolder(row)
                                instanceof com.xabber.android.ui.adapter.chat.MessageVH) return false;
                        float dx = end.getX() - start.getX();
                        if (dx < 64 * density || dx < 1.5f * Math.abs(end.getY() - start.getY())) return false;
                        requireActivity().finish();
                        return true;
                    }
                });
        realmRecyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override public boolean onInterceptTouchEvent(RecyclerView view, android.view.MotionEvent event) {
                return emptyAreaSwipe.onTouchEvent(event) && event.getActionMasked() == android.view.MotionEvent.ACTION_UP;
            }
        });
        new ItemTouchHelper(callback).attachToRecyclerView(realmRecyclerView);
    }

    private static boolean canQuote(MessageItem message) {
        return message != null && message.isValid() && !message.isRetracted()
                && message.getEphemeralSeconds() == 0 && !MessageItem.isUploadFileMessage(message)
                && ((message.getText() != null && !message.getText().isBlank()) || isPhotoMessage(message));
    }

    private static boolean isPhotoMessage(MessageItem message) {
        if (message.isImage()) return true;
        if (!message.haveAttachments()) return false;
        for (var attachment : message.getAttachments()) {
            if (attachment.isImage()) return true;
        }
        return false;
    }

    private void replyOrQuote(MessageItem message) {
        String[] reference = protocolReplyReference(message);
        if (reference != null) {
            startReply(message, reference);
        } else if (canQuote(message)) {
            if (pendingReplyId != null) hideForwardPanel();
            quoteMessage(message);
        }
    }

    private void startReply(MessageItem message, String[] reference) {
        if (savingEdit) return;
        finishEditing();
        setForwardIds(new ArrayList<>(java.util.Collections.singletonList(message.getUniqueId())));
        pendingReplyId = reference[0];
        pendingReplyTo = reference[1];
        setUpInputViewButtons();
        inputView.requestFocus();
    }

    private String[] protocolReplyReference(MessageItem message) {
        return message != null && message.isValid() && !message.isRetracted()
                && !message.isEncrypted() && allowsPlainReactions() ? replyReference(message) : null;
    }

    private void quoteMessage(MessageItem message) {
        String text = message.getText();
        if (text == null || text.isBlank()) text = getString(R.string.ng_chat_preview_photo);
        setInputTextAtCursor("> " + text + "\n");
        inputView.requestFocus();
    }

    public void setChat(AccountJid accountJid, UserJid userJid) {
        boolean changed = !java.util.Objects.equals(account, accountJid) || !java.util.Objects.equals(user, userJid);
        if (!changed && realmRecyclerView.getAdapter() == chatMessageAdapter && chatMessageAdapter != null) return;
        if (changed) {
            saveScrollState();
            finishEditing();
            hideEmojiPanel();
        }
        endHeldVoiceRecording(false);
        this.account = accountJid;
        this.user = userJid;
        if (changed) {
            restoreSendMode();
            restoreChatPosition = true;
        }

        AbstractChat abstractChat = getChat();

        if (abstractChat != null) {
            messageItems = abstractChat.getMessages();
        }

        chatMessageAdapter = new MessagesAdapter(getActivity(), messageItems, abstractChat,
                this, this, this, this, this,
                this);
        realmRecyclerView.setAdapter(chatMessageAdapter);

        restoreInputState();

        if (changed && isResumed()) {
            restoreScrollState(((ChatActivity) requireActivity()).needScrollToUnread());
            restoreChatPosition = false;
        }
        if (changed) refreshComposerProtocol();
        updateRoomHistoryNotice();
        updateContact();
    }

    @Override
    public void onStart() {
        super.onStart();
        EventBus.getDefault().register(this);
        updateRoomHistoryNotice();
        NextMamManager.getInstance().onChatOpen(getChat());
    }

    @Override
    public void onResume() {
        super.onResume();

        LogManager.i(this, "onResume");
        boolean formattingEnabled = SettingsManager.chatsFormatText();
        if (formattingEnabled != textFormattingEnabled) {
            textFormattingEnabled = formattingEnabled;
            com.xabber.android.ui.adapter.chat.XmppMessageStyling.preview(inputView.getText());
            chatMessageAdapter.notifyItemRangeChanged(0, chatMessageAdapter.getItemCount());
        }
        refreshComposerProtocol();
        updateContact();
        boolean fromNotification = ((ChatActivity) requireActivity()).needScrollToUnread();
        if (restoreChatPosition) restoreInputState();
        if (restoreChatPosition || fromNotification) {
            restoreScrollState(fromNotification);
            restoreChatPosition = false;
        }

        showHideNotifyIfNeed();

        showJoinButtonIfNeed();

        Application.getInstance().addUIListener(OnAccountChangedListener.class, this);
    }

    private void refreshComposerProtocol() {
        modernComposerProtocol = null;
        final int request = ++protocolLookup;
        if (requiresOmemo() && OmemoSessions.getInstance().outgoingProtocol(account, user)
                == SettingsManager.RequiredChatEncryption.chat) {
            AccountJid owner = account;
            UserJid peer = user;
            Application.getInstance().runInBackground(() -> {
                boolean modern;
                try {
                    modern = OmemoSessions.getInstance().usesModernProtocol(owner, peer);
                } catch (Exception unavailable) {
                    return;
                }
                Application.getInstance().runOnUiThread(() -> {
                    if (request == protocolLookup && isResumed() && owner.equals(account) && peer.equals(user)) {
                        modernComposerProtocol = modern;
                        updateComposerSecurity();
                    }
                });
            });
        }

    }

    @Override
    public void onPause() {
        endHeldVoiceRecording(false);
        super.onPause();

        ChatStateManager.getInstance().onPaused(account, user);

        saveInputState();
        saveScrollState();

        Application.getInstance().removeUIListener(OnAccountChangedListener.class, this);
    }

    @Override
    public void onStop() {
        super.onStop();
        EventBus.getDefault().unregister(this);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        chatMessageAdapter.release();
    }

    @Override
    public void onDetach() {
        super.onDetach();
        if (listener != null) {
            listener.unregisterChatFragment();
            listener = null;
        }
    }

    private void setUpInputView(View view) {
        inputView = (EditText) view.findViewById(R.id.chat_input);
        textFormattingEnabled = SettingsManager.chatsFormatText();
        inputView.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback() {
            @Override public boolean onCreateActionMode(android.view.ActionMode mode, Menu menu) {
                if (textFormattingEnabled) {
                    menu.add(Menu.NONE, R.id.ng_format_selection, 0, R.string.ng_message_formatting)
                            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
                }
                return true;
            }

            @Override public boolean onPrepareActionMode(android.view.ActionMode mode, Menu menu) {
                return false;
            }

            @Override public boolean onActionItemClicked(android.view.ActionMode mode, MenuItem item) {
                if (!textFormattingEnabled || item.getItemId() != R.id.ng_format_selection) return false;
                int anchor = inputView.getSelectionStart();
                int focus = inputView.getSelectionEnd();
                if (anchor < 0 || focus < 0 || anchor == focus) return true;
                showMessageFormatting(Math.min(anchor, focus), Math.max(anchor, focus));
                return true;
            }

            @Override public void onDestroyActionMode(android.view.ActionMode mode) {}
        });

        inputView.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View view, int keyCode, KeyEvent event) {
                if (SettingsManager.chatsSendByEnter()
                        && event.getAction() == KeyEvent.ACTION_DOWN
                        && keyCode == KeyEvent.KEYCODE_ENTER) {
                    sendMessage();
                    return true;
                }
                return false;
            }
        });

        inputView.addTextChangedListener(new TextWatcher() {

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!skipOnTextChanges && stopTypingTimer != null) {
                    stopTypingTimer.cancel();
                }
            }

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                ChatFragment.this.afterTextChanged(text);
            }

        });
    }

    private void afterTextChanged(Editable text) {
        com.xabber.android.ui.adapter.chat.XmppMessageStyling.preview(text);
        setUpInputViewButtons();

        if (skipOnTextChanges) {
            return;
        }

        ChatStateManager.getInstance().onComposing(account, user, text);

        stopTypingTimer = new Timer();
        stopTypingTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                Application.getInstance().runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        ChatStateManager.getInstance().onPaused(account, user);
                    }
                });
            }

        }, STOP_TYPING_DELAY);
    }

    private void loadHistoryIfNeed() {
        if (!historyIsLoading) {
            int invisibleMessagesCount = layoutManager.findFirstVisibleItemPosition();
            if (invisibleMessagesCount <= 15) {
                AbstractChat chat = getChat();
                if (chat != null) NextMamManager.getInstance().onScrollInChat(chat);
            }
        }
    }

    @Nullable
    private AbstractChat getChat() {
        return MessageManager.getInstance().getOrCreateChat(account, user);
    }


    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(RoomChat.HistoryRecoveryChanged event) {
        if (event.room() == getChat()) updateRoomHistoryNotice();
    }

    private void updateRoomHistoryNotice() {
        roomHistoryNotice.removeCallbacks(showRoomHistoryNotice);
        if (getChat() instanceof RoomChat room && room.isRecoveringHistory()) {
            if (roomHistoryNotice.getVisibility() != View.VISIBLE) {
                roomHistoryNotice.postDelayed(showRoomHistoryNotice, 500);
            }
        } else {
            roomHistoryNotice.setVisibility(View.GONE);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(LastHistoryLoadStartedEvent event) {
        if (event.getAccount().equals(account) && event.getUser().equals(user)) {
            lastHistoryProgressBar.setVisibility(View.VISIBLE);
            historyIsLoading = true;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(LastHistoryLoadFinishedEvent event) {
        if (event.getAccount().equals(account) && event.getUser().equals(user)) {
            lastHistoryProgressBar.setVisibility(View.GONE);
            historyIsLoading = false;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(PreviousHistoryLoadStartedEvent event) {
        if (event.getAccount().equals(account) && event.getUser().equals(user)) {
            LogManager.i(this, "PreviousHistoryLoadStartedEvent");
            previousHistoryProgressBar.setVisibility(View.VISIBLE);
            historyIsLoading = true;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(PreviousHistoryLoadFinishedEvent event) {
        if (event.getAccount().equals(account) && event.getUser().equals(user)) {
            LogManager.i(this, "PreviousHistoryLoadFinishedEvent");
            historyIsLoading = false;
            previousHistoryProgressBar.setVisibility(View.GONE);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(MessageUpdateEvent event) {
        if (account.equals(event.getAccount()) && user.equals(event.getUser())) {
            updateUnread();
            updateComposerSecurity();
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(NewIncomingMessageEvent event) {
        if (event.getAccount().equals(account) && event.getUser().equals(user)) {
            updateContact();
            listener.playIncomingAnimation();
            playIncomingMessageSound();
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(NewMessageEvent event) {
        updateUnread();
        updateContact();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(OmemoPolicyChangedEvent event) {
        if (event.account.equals(account) && user != null && event.user.getBareJid().equals(user.getBareJid())) {
            refreshComposerProtocol();
            updateContact();
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(AuthAskEvent event) {
        if (event.getAccount() == getAccount() && event.getUser() == getUser()) {
            showHideNotifyIfNeed();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        switch (requestCode) {
            case PERMISSIONS_REQUEST_EXPORT_CHAT:
                if (PermissionsRequester.isPermissionGranted(grantResults)) showExportChatDialog();
                else Toast.makeText(getActivity(), R.string.no_permission_to_write_files, Toast.LENGTH_SHORT).show();
                break;
        }
    }


    private void showSecurityMenu(View anchor) {
        PopupMenu popup = new PopupMenu(getActivity(), anchor);
        popup.inflate(R.menu.security);
        popup.setOnMenuItemClickListener(this);

        Menu menu = popup.getMenu();
        SecurityLevel securityLevel = OTRManager.getInstance().getSecurityLevel(account, user);

        boolean activeOtr = securityLevel == SecurityLevel.encrypted || securityLevel == SecurityLevel.verified;
        var encryption = menu.addSubMenu(R.string.ng_encryption_submenu);
        if (supportsOmemo(getChat())) {
            boolean required = requiresOmemo();
            var requirement = OmemoSessions.getInstance().chatRequirement(account, user);
            int policyLabel = switch (requirement) {
                case OMEMO -> R.string.ng_require_omemo;
                case OMEMO_2 -> R.string.ng_require_omemo2;
                case MONOCLES_PQ -> R.string.ng_monocles_pq;
                default -> required ? R.string.omemo_policy_on : R.string.omemo_policy_off;
            };
            boolean showPolicy = !activeOtr && SettingsManager.requiredChatEncryption(account)
                    == SettingsManager.RequiredChatEncryption.chat;
            boolean canChangePolicy = required || !OTRManager.getInstance().blocksOmemo(account, user);
            if ((showPolicy && canChangePolicy) || SettingsManager.requiredChatEncryption(account)
                    == SettingsManager.RequiredChatEncryption.monocles_pq) {
                var support = encryption;
                if (showPolicy && canChangePolicy) {
                    support.add(R.string.ng_compare_keys).setOnMenuItemClickListener(item -> {
                        compareOmemo();
                        return true;
                    });
                }
                support.add(R.string.ng_monocles_pq).setOnMenuItemClickListener(item -> {
                    checkMonoclesDevices();
                    return true;
                });
                if (showPolicy && canChangePolicy) {
                    support.add(R.string.ng_composer_modern).setOnMenuItemClickListener(item -> {
                        checkOmemoSupport(OmemoSessions.ChatRequirement.OMEMO_2);
                        return true;
                    });
                    support.add(R.string.ng_composer_legacy).setOnMenuItemClickListener(item -> {
                        checkOmemoSupport(OmemoSessions.ChatRequirement.OMEMO);
                        return true;
                    });
                }
            }
            var settings = menu.addSubMenu(R.string.ng_composer_open_devices);
            MenuItem policy = settings.add(Menu.NONE, Menu.NONE, 0, policyLabel);
            policy.setVisible(showPolicy);
            policy.setEnabled(canChangePolicy);
            policy.setOnMenuItemClickListener(item -> {
                showOmemoModeDialog(requirement);
                return true;
            });
            settings.add(Menu.NONE, R.id.action_omemo_devices, 0, R.string.ng_omemo_device_menu);
        }

        boolean canStartOtr = !requiresOmemo()
                && SettingsManager.securityOtrMode(account) != SettingsManager.SecurityOtrMode.disabled;
        menu.removeItem(R.id.action_start_encryption);
        if (!activeOtr && canStartOtr) {
            encryption.add(Menu.NONE, R.id.action_start_encryption, 0, R.string.otr_start);
        }
        boolean canDisableOmemo = supportsOmemo(getChat())
                && SettingsManager.requiredChatEncryption(account) == SettingsManager.RequiredChatEncryption.chat;
        encryption.add(R.string.ng_encryption_off).setEnabled(activeOtr
                || securityLevel == SecurityLevel.finished || canDisableOmemo && requiresOmemo())
                .setOnMenuItemClickListener(item -> {
                    if (canDisableOmemo && requiresOmemo()) {
                        new AlertDialog.Builder(requireContext())
                                .setTitle(R.string.omemo_disable_title)
                                .setMessage(R.string.omemo_disable_warning)
                                .setPositiveButton(R.string.omemo_disable,
                                        (dialog, button) -> saveOmemoPolicy(OmemoSessions.ChatRequirement.OFF))
                                .setNegativeButton(android.R.string.cancel, null).show();
                        return true;
                    }
                    return onMenuItemClick(menu.findItem(R.id.action_stop_encryption));
                });
        menu.findItem(R.id.action_restart_encryption).setVisible(activeOtr && canStartOtr);
        menu.findItem(R.id.action_stop_encryption).setVisible(false);
        menu.findItem(R.id.action_verify_with_fingerprint).setVisible(activeOtr);
        menu.findItem(R.id.action_verify_with_question).setVisible(activeOtr);
        menu.findItem(R.id.action_verify_with_shared_secret).setVisible(activeOtr);

        if (menu.hasVisibleItems()) popup.show();
    }

    private void showOmemoModeDialog(OmemoSessions.ChatRequirement current) {
        var options = new OmemoSessions.ChatRequirement[]{
                OmemoSessions.ChatRequirement.MONOCLES_PQ, OmemoSessions.ChatRequirement.OMEMO_2,
                OmemoSessions.ChatRequirement.OMEMO,
                OmemoSessions.ChatRequirement.OFF};
        CharSequence[] labels = {getText(R.string.ng_monocles_pq), getText(R.string.ng_composer_modern),
                getText(R.string.ng_composer_legacy),
                getText(R.string.omemo_disable)};
        int selected = java.util.Arrays.asList(options).indexOf(
                current == OmemoSessions.ChatRequirement.DEFAULT ? OmemoSessions.ChatRequirement.OFF : current);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ng_chat_omemo_policy)
                .setSingleChoiceItems(labels, selected, (dialog, position) -> {
                    dialog.dismiss();
                    var choice = options[position];
                    if (choice == OmemoSessions.ChatRequirement.MONOCLES_PQ) {
                        checkMonoclesDevices();
                        return;
                    }
                    if (choice == current) return;
                    if (choice == OmemoSessions.ChatRequirement.OFF && requiresOmemo()) {
                        new AlertDialog.Builder(requireContext())
                                .setTitle(R.string.omemo_disable_title)
                                .setMessage(R.string.omemo_disable_warning)
                                .setPositiveButton(R.string.omemo_disable, (confirm, button) -> saveOmemoPolicy(choice))
                                .setNegativeButton(android.R.string.cancel, null).show();
                    } else {
                        saveOmemoPolicy(choice);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private int supportRequest;

    private int keyStatus(OmemoSessions.Availability status) {
        return switch (status) {
            case VERIFIED -> R.string.ng_keys_verified;
            case REVIEW -> R.string.ng_keys_review;
            case PARTIAL -> R.string.ng_keys_partial;
            case DENIED -> R.string.ng_keys_denied;
            case EMPTY -> R.string.ng_keys_empty;
            case FAILED -> R.string.ng_keys_failed;
        };
    }

    private boolean currentRequest(int request, View view, AccountJid owner, UserJid peer) {
        return request == supportRequest && isAdded() && view != null && getView() == view
                && owner.equals(account) && peer.equals(user)
                && SettingsManager.requiredChatEncryption(owner) == SettingsManager.RequiredChatEncryption.chat
                && !OTRManager.getInstance().blocksOmemo(owner, peer);
    }

    private void compareOmemo() {
        int request = ++supportRequest;
        View view = getView();
        AccountJid owner = account;
        UserJid peer = user;
        var modes = new OmemoSessions.ChatRequirement[]{OmemoSessions.ChatRequirement.MONOCLES_PQ,
                OmemoSessions.ChatRequirement.OMEMO_2, OmemoSessions.ChatRequirement.OMEMO};
        String[] names = {getString(R.string.ng_monocles_pq), getString(R.string.ng_composer_modern),
                getString(R.string.ng_composer_legacy)};
        var results = new OmemoSessions.Availability[modes.length];
        var adapter = new android.widget.ArrayAdapter<String>(requireContext(), android.R.layout.simple_list_item_1, names) {
            @Override public View getView(int i, View recycled, android.view.ViewGroup parent) {
                var row = (android.widget.TextView) super.getView(i, recycled, parent);
                var result = results[i];
                var label = new android.text.SpannableStringBuilder(names[i]);
                label.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0,
                        label.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                label.append("\n");
                int start = label.length();
                String icon = result == null ? "⏳" : switch (result) {
                    case VERIFIED -> "✅";
                    case REVIEW -> "🔑";
                    case PARTIAL -> "⚠️";
                    case EMPTY -> "⚪";
                    case FAILED -> "❗";
                    case DENIED -> "⛔";
                };
                label.append(icon).append("  ").append(getString(
                        result == null ? R.string.ng_keys_checking : keyStatus(result)));
                boolean dark = SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark;
                int color = result == null ? row.getCurrentTextColor() : switch (result) {
                    case VERIFIED -> dark ? 0xFF81DCA5 : 0xFF176B3D;
                    case REVIEW -> dark ? 0xFF9ECCFF : 0xFF205D99;
                    case PARTIAL -> dark ? 0xFFFFCF78 : 0xFF805400;
                    case EMPTY -> android.graphics.Color.GRAY;
                    case FAILED, DENIED -> dark ? 0xFFFFAAA7 : 0xFFAA302D;
                };
                label.setSpan(new android.text.style.ForegroundColorSpan(color), start, label.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setText(label);
                row.setSingleLine(false);
                row.setTextSize(15);
                row.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
                int pad = Math.round(10 * row.getResources().getDisplayMetrics().density);
                row.setPadding(2 * pad, pad, 2 * pad, pad);
                row.setEnabled(isEnabled(i));
                return row;
            }
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int i) {
                return results[i] == OmemoSessions.Availability.VERIFIED
                        || results[i] == OmemoSessions.Availability.REVIEW
                        || results[i] == OmemoSessions.Availability.PARTIAL;
            }
        };
        var heading = new android.widget.LinearLayout(requireContext());
        heading.setOrientation(android.widget.LinearLayout.VERTICAL);
        float density = getResources().getDisplayMetrics().density;
        int inset = Math.round(24 * density);
        heading.setPadding(inset, Math.round(20 * density), inset, Math.round(8 * density));
        var title = new android.widget.TextView(requireContext());
        title.setText(R.string.ng_compare_keys);
        title.setTextAppearance(android.R.style.TextAppearance_Material_Title);
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        heading.addView(title);
        var hint = new android.widget.TextView(requireContext());
        hint.setText(R.string.ng_keys_select_hint);
        hint.setTextSize(13);
        hint.setPadding(0, Math.round(6 * density), 0, 0);
        heading.addView(hint);
        var dialog = new AlertDialog.Builder(requireContext()).setCustomTitle(heading)
                .setAdapter(adapter, null).setNegativeButton(android.R.string.cancel, null).show();
        dialog.getListView().setOnItemClickListener((parent, row, i, id) -> {
            if (!currentRequest(request, view, owner, peer) || !adapter.isEnabled(i)) return;
            boolean review = results[i] == OmemoSessions.Availability.REVIEW;
            if (review && modes[i] != OmemoSessions.ChatRequirement.MONOCLES_PQ) {
                results[i] = null;
                adapter.notifyDataSetChanged();
                verifyOmemoFingerprints(owner, peer, modes[i],
                        () -> dialog.isShowing() && currentRequest(request, view, owner, peer),
                        () -> refreshOmemoResult(owner, peer, modes[i], dialog, adapter, results, i,
                                request, view));
                return;
            }
            dialog.dismiss();
            if (modes[i] == OmemoSessions.ChatRequirement.MONOCLES_PQ) checkMonoclesDevices(review);
            else checkOmemoSupport(modes[i]);
        });
        for (int i = 0; i < modes.length; i++) {
            refreshOmemoResult(owner, peer, modes[i], dialog, adapter, results, i, request, view);
        }
    }

    private void refreshOmemoResult(AccountJid owner, UserJid peer, OmemoSessions.ChatRequirement mode,
            AlertDialog dialog, android.widget.ArrayAdapter<String> adapter,
            OmemoSessions.Availability[] results, int index, int request, View view) {
        Application app = Application.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                var status = OmemoSessions.getInstance().availability(owner, peer, mode);
                app.runOnUiThread(() -> {
                    if (!dialog.isShowing() || !currentRequest(request, view, owner, peer)) return;
                    results[index] = status;
                    adapter.notifyDataSetChanged();
                });
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void verifyOmemoFingerprints(AccountJid owner, UserJid peer, OmemoSessions.ChatRequirement mode,
            java.util.function.BooleanSupplier isCurrent, Runnable refresh) {
        var app = Application.getInstance();
        var sessions = OmemoSessions.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                var devices = mode == OmemoSessions.ChatRequirement.OMEMO_2
                        ? sessions.checkModernDevices(owner, peer).devices()
                        : sessions.checkLegacyPeerDevices(owner, peer).devices();
                var pending = devices.stream().filter(device -> device.changed
                        || device.trust != org.jivesoftware.smackx.omemo.trust.TrustState.trusted).toList();
                app.runOnUiThread(() -> {
                    if (!isCurrent.getAsBoolean()) return;
                    if (pending.isEmpty()) {
                        refresh.run();
                        return;
                    }
                    var panel = new com.xabber.android.ui.helper.FingerprintPanel(requireContext(),
                            getString(R.string.ng_monocles_verify));
                    for (var device : pending) {
                        panel.addKey("🔑", getString(R.string.ng_contact_fingerprint_device,
                                device.address.getDeviceId()), groupFingerprint(device.fingerprint.toString()));
                    }
                    var confirmation = new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.omemo_verify)
                            .setView(panel.view())
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.omemo_verified, (dialog, button) -> {
                                if (!isCurrent.getAsBoolean()) return;
                                app.runInBackgroundUserRequest(() -> {
                                    try {
                                        for (var device : pending) sessions.setTrust(owner, device, true);
                                    } catch (InterruptedException stopped) {
                                        Thread.currentThread().interrupt();
                                    } catch (Exception failure) {
                                        app.onError(R.string.omemo_trust_error);
                                    } finally {
                                        app.runOnUiThread(refresh);
                                    }
                                });
                            }).create();
                    confirmation.setOnCancelListener(dialog -> refresh.run());
                    confirmation.show();
                    confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(button -> confirmation.cancel());
                });
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception failure) {
                app.runOnUiThread(refresh);
            }
        });
    }

    private void checkOmemoSupport(OmemoSessions.ChatRequirement mode) {
        int request = ++supportRequest;
        View view = getView();
        AccountJid owner = account;
        UserJid peer = user;
        Application app = Application.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                var sessions = OmemoSessions.getInstance();
                var status = sessions.availability(owner, peer, mode);
                app.runOnUiThread(() -> {
                    if (!currentRequest(request, view, owner, peer)) return;
                    if (status == OmemoSessions.Availability.VERIFIED) saveOmemoPolicy(mode);
                    else if (status == OmemoSessions.Availability.REVIEW
                            || status == OmemoSessions.Availability.PARTIAL) {
                        var confirmation = new AlertDialog.Builder(requireContext())
                                .setTitle(mode == OmemoSessions.ChatRequirement.OMEMO_2
                                        ? R.string.ng_composer_modern : R.string.ng_composer_legacy)
                                .setMessage(getString(keyStatus(status)) + "\n\n" + getString(R.string.ng_keys_hint))
                                .setPositiveButton(status == OmemoSessions.Availability.PARTIAL
                                        ? R.string.ng_keys_continue_anyway : R.string.ng_keys_require, (d, which) -> {
                                    if (currentRequest(request, view, owner, peer)) saveOmemoPolicy(mode);
                                }).setNegativeButton(android.R.string.cancel, null).show();
                        if (status == OmemoSessions.Availability.PARTIAL) {
                            confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setSingleLine(false);
                        }
                    } else app.onError(keyStatus(status));
                });
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                app.onError(R.string.omemo_refresh_error);
            }
        });
    }

    private void checkMonoclesDevices() {
        checkMonoclesDevices(false);
    }

    private void checkMonoclesDevices(boolean reopenComparison) {
        int request = ++supportRequest;
        AccountJid selectedAccount = account;
        UserJid selectedUser = user;
        Application app = Application.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                var sessions = OmemoSessions.getInstance();
                if (sessions.enableVerifiedMonoclesPq(selectedAccount, selectedUser)) {
                    if (reopenComparison) app.runOnUiThread(() -> reopenOmemoComparison(request, selectedAccount, selectedUser));
                    return;
                }
                var devices = sessions.monoclesFingerprints(selectedAccount, selectedUser);
                if (devices.isEmpty()) {
                    app.runOnUiThread(() -> {
                        if (request == supportRequest) showMonoclesPublication(selectedAccount, selectedUser);
                    });
                    return;
                }
                var local = sessions.localMonoclesFingerprint(selectedAccount);
                app.runOnUiThread(() -> {
                    if (request != supportRequest || !isAdded() || getView() == null
                            || !selectedAccount.equals(account) || !selectedUser.equals(user)) return;
                    var panel = new com.xabber.android.ui.helper.FingerprintPanel(requireContext(),
                            getString(R.string.ng_monocles_verify));
                    panel.addKey("📱", getString(R.string.ng_monocles_own, local.device()),
                            groupFingerprint(local.fingerprint()));
                    for (var device : devices) {
                        panel.addKey("🔑", getString(R.string.ng_contact_fingerprint_device, device.device()),
                                groupFingerprint(device.fingerprint()));
                    }
                    var verificationDialog = new AlertDialog.Builder(requireContext()).setTitle(R.string.ng_monocles_pq)
                            .setView(panel.view())
                            .setNeutralButton(R.string.ng_monocles_copy_own, null)
                            .setPositiveButton(R.string.ng_monocles_enable, (dialog, button) ->
                                    app.runInBackgroundUserRequest(() -> {
                                        try {
                                            sessions.enableMonoclesPq(selectedAccount, selectedUser, devices);
                                            if (reopenComparison) app.runOnUiThread(
                                                    () -> reopenOmemoComparison(request, selectedAccount, selectedUser));
                                        } catch (Exception failure) {
                                            logMonoclesFailure("enable", failure);
                                            app.onError(R.string.ng_monocles_unavailable);
                                        }
                                    }))
                            .setNegativeButton(android.R.string.cancel, null)
                            .create();
                    verificationDialog.show();
                    verificationDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(button -> {
                        var clipboard = requireContext().getSystemService(android.content.ClipboardManager.class);
                        if (clipboard != null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                                getString(R.string.ng_monocles_own, local.device()), local.fingerprint()));
                    });
                });
            } catch (Exception failure) {
                logMonoclesFailure("lookup", failure);
                app.onError(R.string.ng_monocles_unavailable);
            }
        });
    }

    private static String groupFingerprint(String fingerprint) {
        return fingerprint.replaceAll("(.{8})(?!$)", "$1 ");
    }

    private void showMonoclesPublication(AccountJid selectedAccount, UserJid selectedUser) {
        if (!isAdded() || !selectedAccount.equals(account) || !selectedUser.equals(user)) return;
        Application app = Application.getInstance();
        new AlertDialog.Builder(requireContext()).setTitle(R.string.ng_monocles_pq)
                .setMessage(R.string.ng_monocles_publish_detail)
                .setPositiveButton(R.string.ng_monocles_publish, (dialog, button) ->
                        app.runInBackgroundUserRequest(() -> {
                            try {
                                OmemoSessions.getInstance().publishLocalMonoclesDevice(selectedAccount);
                                app.runOnUiThread(() -> {
                                    if (isAdded()) android.widget.Toast.makeText(requireContext(),
                                            R.string.ng_monocles_published, android.widget.Toast.LENGTH_LONG).show();
                                });
                            } catch (Exception failure) {
                                logMonoclesFailure("publish", failure);
                                app.onError(R.string.ng_monocles_unavailable);
                            }
                        }))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void reopenOmemoComparison(int request, AccountJid owner, UserJid peer) {
        if (currentRequest(request, getView(), owner, peer)) compareOmemo();
    }

    private static void logMonoclesFailure(String step, Exception failure) {
        String condition = failure instanceof org.jivesoftware.smack.XMPPException.XMPPErrorException stanzaError
                ? " (" + stanzaError.getStanzaError().getCondition() + ")" : "";
        var frames = failure.getStackTrace();
        String location = java.util.Arrays.stream(frames).limit(4)
                .map(StackTraceElement::toString)
                .collect(java.util.stream.Collectors.joining("\n    at ", "\n    at ", ""));
        android.util.Log.w("MonoclesPQ", step + ": " + failure.getClass().getSimpleName() + condition + location);
    }

    private void saveOmemoPolicy(OmemoSessions.ChatRequirement requirement) {
        ++supportRequest;
        AccountJid selectedAccount = account;
        UserJid selectedUser = user;
        AbstractChat chat = getChat();
        Application app = Application.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                OmemoSessions.getInstance().setRequired(selectedAccount, selectedUser, requirement);
                if (requirement != OmemoSessions.ChatRequirement.OFF && chat != null) chat.sendMessages();
            } catch (IOException | StorageSecurityException e) {
                app.onError(R.string.omemo_storage_error);
            }
        });
    }

    private void setUpInputViewButtons() {
        boolean empty = inputView.getText().toString().trim().isEmpty();
        if (empty) empty = forwardIds.isEmpty();

        if (empty != isInputEmpty) {
            isInputEmpty = empty;
        }

        if (isInputEmpty) {
            sendButton.setColorFilter(ColorManager.getInstance().getAccountPainter().getGreyMain());
        } else {
            sendButton.setColorFilter(ColorManager.getInstance().getAccountPainter().getAccountSendButtonColor(account));
        }
        attachButton.setVisibility(editingMessageId == null ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void uploadSelectedAttachments(List<String> paths, List<android.net.Uri> uris) {
        if (pendingReplyId == null) {
            super.uploadSelectedAttachments(paths, uris);
            return;
        }
        if (!allowsPlainReactions()) {
            Toast.makeText(requireContext(), R.string.ng_reply_encrypted, Toast.LENGTH_LONG).show();
            return;
        }
        var reply = new com.xabber.android.data.message.AttachmentReply(pendingReplyId, pendingReplyTo,
                inputView.getText().toString().trim());
        HttpFileUploadManager.getInstance().uploadReply(account, user, paths, uris, requireActivity(), reply, () -> {
            if (!isAdded() || getView() == null || !reply.id().equals(pendingReplyId)) return;
            if (reply.caption().equals(inputView.getText().toString().trim())) clearInputText();
            hideForwardPanel();
            scrollDown();
        });
    }


    public void restoreInputState() {
        if (editingMessageId != null) return;
        skipOnTextChanges = true;

        inputView.setText(ChatManager.getInstance().getTypedMessage(account, user));
        inputView.setSelection(ChatManager.getInstance().getSelectionStart(account, user),
                ChatManager.getInstance().getSelectionEnd(account, user));

        skipOnTextChanges = false;

        if (!inputView.getText().toString().isEmpty()) {
            inputView.requestFocus();
        }
    }

    public void saveInputState() {
        if (editingMessageId != null) return;
        ChatManager.getInstance().setTyped(account, user, inputView.getText().toString(),
                inputView.getSelectionStart(), inputView.getSelectionEnd());
    }

    private void sendMessage() {
        sendMessage(editingMessageId == null ? SEND_DURATIONS[sendMode] : 0);
    }

    private boolean canSendEphemeralText() {
        return isAdded() && editingMessageId == null && pendingReplyId == null
                && (forwardIds == null || forwardIds.isEmpty())
                && supportsOmemo(getChat()) && allowsPlainReactions()
                && OTRManager.getInstance().getSecurityLevel(account, user) == SecurityLevel.plain;
    }

    private android.content.SharedPreferences sendModePreferences() {
        return requireContext().getSharedPreferences("chat_send_modes", Context.MODE_PRIVATE);
    }

    private String sendModeKey() {
        return account + "\n" + user;
    }

    private void restoreSendMode() {
        int savedMode = sendModePreferences().getInt(sendModeKey(), 0);
        sendMode = savedMode >= 0 && savedMode < SEND_MODE_LABELS.length ? savedMode : 0;
    }

    private void selectSendMode(int option) {
        sendMode = option;
        sendModePreferences().edit().putInt(sendModeKey(), option).apply();
        updateComposerSecurity();
    }

    private void showSendOptions() {
        int[] modes = {0, SEND_SPOILER, -1, 1, 2, 3, 4};
        int selected = 0;
        CharSequence[] labels = new CharSequence[modes.length];
        for (int row = 0; row < modes.length; row++) {
            int mode = modes[row];
            labels[row] = getText(mode < 0 ? R.string.ng_send_disappears_after : SEND_MODE_LABELS[mode]);
            if (mode == sendMode) selected = row;
        }
        var adapter = new android.widget.ArrayAdapter<CharSequence>(requireContext(),
                android.R.layout.simple_list_item_single_choice, labels) {
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int position) { return modes[position] >= 0; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                if (modes[position] >= 0) return super.getView(position,
                        recycled instanceof android.widget.CheckedTextView ? recycled : null, parent);
                var heading = new TextView(parent.getContext());
                heading.setText(labels[position]);
                heading.setTextSize(13);
                heading.setPaddingRelative(Utils.dipToPx(20, heading.getContext()), 0, 0, 0);
                heading.setMinHeight(Utils.dipToPx(30, heading.getContext()));
                heading.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                androidx.core.view.ViewCompat.setAccessibilityHeading(heading, true);
                return heading;
            }
        };
        int checked = selected;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ng_send_options)
                .setSingleChoiceItems(adapter, checked, (dialog, row) -> {
                    int option = modes[row];
                    if (option < 0) return;
                    if (option != 0 && !canSendEphemeralText()) {
                        ((AlertDialog) dialog).getListView().setItemChecked(checked, true);
                        Toast.makeText(requireContext(), R.string.ng_ephemeral_unavailable, Toast.LENGTH_LONG).show();
                        return;
                    }
                    selectSendMode(option);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showMessageFormatting(int start, int end) {
        int[] names = {R.string.ng_format_bold, R.string.ng_format_italic,
                R.string.ng_format_strike, R.string.ng_format_code};
        char[] markers = {'*', '_', '~', (char) 96};
        Object[] spans = {
                new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC),
                new android.text.style.StrikethroughSpan(),
                new android.text.style.TypefaceSpan("monospace")
        };
        Context context = requireContext();
        int width = Utils.dipToPx(184, context);
        int rowHeight = Utils.dipToPx(44, context);
        var choices = new android.widget.LinearLayout(context);
        choices.setOrientation(android.widget.LinearLayout.VERTICAL);
        var background = new android.graphics.drawable.GradientDrawable();
        var colors = context.obtainStyledAttributes(new int[]{R.attr.chat_input_background});
        background.setColor(colors.getColor(0, 0xff202838));
        colors.recycle();
        background.setCornerRadius(Utils.dipToPx(12, context));
        var popup = new PopupWindow(choices, width, rowHeight * names.length, true);
        popup.setBackgroundDrawable(background);
        popup.setElevation(Utils.dipToPx(8, context));
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        var draft = inputView.getText().toString();
        for (int index = 0; index < names.length; index++) {
            var label = new android.text.SpannableString(getText(names[index]));
            label.setSpan(spans[index], 0, label.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            var row = new TextView(context);
            row.setText(label);
            row.setTextSize(14);
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            int padding = Utils.dipToPx(14, context);
            row.setPaddingRelative(padding, 0, padding, 0);
            var selectable = new android.util.TypedValue();
            if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)) {
                row.setBackgroundResource(selectable.resourceId);
            }
            char marker = markers[index];
            row.setOnClickListener(clicked -> {
                popup.dismiss();
                if (!draft.contentEquals(inputView.getText())) return;
                inputView.requestFocus();
                inputView.beginBatchEdit();
                try {
                    applyMessageStyle(marker, start, end);
                } finally {
                    inputView.endBatchEdit();
                }
                inputView.invalidate();
            });
            choices.addView(row, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight));
        }
        var bounds = new android.graphics.Rect();
        inputView.getWindowVisibleDisplayFrame(bounds);
        int[] location = new int[2];
        inputView.getLocationOnScreen(location);
        var layout = inputView.getLayout();
        int x = location[0] + inputView.getTotalPaddingLeft();
        int y = location[1] + inputView.getTotalPaddingTop();
        if (layout != null) {
            x += Math.round(layout.getPrimaryHorizontal(start)) - inputView.getScrollX();
            y += layout.getLineTop(layout.getLineForOffset(start)) - inputView.getScrollY();
        }
        x = Math.max(bounds.left, Math.min(x, bounds.right - width));
        y = Math.max(bounds.top, y - popup.getHeight() - Utils.dipToPx(6, context));
        popup.showAtLocation(inputView, Gravity.TOP | Gravity.LEFT, x, y);
    }

    private void applyMessageStyle(char marker, int start, int end) {
        android.text.Editable draft = inputView.getText();
        if (end > draft.length()) return;
        while (start < end && Character.isWhitespace(draft.charAt(start))) start++;
        while (end > start && Character.isWhitespace(draft.charAt(end - 1))) end--;
        if (start == end) return;
        if (com.xabber.android.ui.adapter.chat.XmppMessageStyling.isHiddenDirectiveAt(draft, start)) start++;
        if (com.xabber.android.ui.adapter.chat.XmppMessageStyling.isHiddenDirectiveAt(draft, end - 1)) end--;
        if (start >= end) return;
        if (com.xabber.android.ui.adapter.chat.XmppMessageStyling.isHiddenDirectiveAt(draft, start - 1)
                && com.xabber.android.ui.adapter.chat.XmppMessageStyling.isHiddenDirectiveAt(draft, end)
                && draft.charAt(start - 1) == draft.charAt(end)) {
            String selected = draft.subSequence(start, end).toString();
            boolean remove = draft.charAt(start - 1) == marker;
            draft.replace(start - 1, end + 1, remove ? selected : marker + selected + marker);
            if (remove) {
                inputView.setSelection(start - 1, end - 1);
            } else {
                inputView.setSelection(start, end);
            }
            return;
        }
        // XEP-0393 starts inline directives at a word boundary and scopes them to one line.
        while (start > 0 && !Character.isWhitespace(draft.charAt(start - 1))) start--;
        String selection = draft.subSequence(start, end).toString();
        if (selection.indexOf('\n') == -1) {
            draft.replace(start, end, marker + selection + marker);
            inputView.setSelection(start + 1, end + 1);
            return;
        }
        String[] lines = selection.split("\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            if (line.isBlank()) continue;
            int opening = 0;
            int closing = line.length();
            while (Character.isWhitespace(line.charAt(opening))) opening++;
            while (Character.isWhitespace(line.charAt(closing - 1))) closing--;
            lines[index] = line.substring(0, opening) + marker + line.substring(opening, closing)
                    + marker + line.substring(closing);
        }
        String formatted = String.join("\n", lines);
        draft.replace(start, end, formatted);
        inputView.setSelection(start, start + formatted.length());
    }

    private boolean updateSendTimerBadge() {
        boolean visible = sendMode != 0 && editingMessageId == null && voiceStartTime == 0;
        sendTimerBadge.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) sendTimerBadge.setText(SEND_TIMER_LABELS[sendMode]);
        return visible;
    }

    private void sendMessage(long ephemeralSeconds) {
        boolean spoiler = sendMode == SEND_SPOILER && editingMessageId == null;
        if ((ephemeralSeconds > 0 || spoiler) && !canSendEphemeralText()) {
            Toast.makeText(requireContext(), R.string.ng_ephemeral_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        updateComposerSecurity();
        String text = inputView.getText().toString().trim();
        if (editingMessageId != null) {
            saveEditing(text);
            return;
        }
        if (pendingReplyId != null && text.isEmpty()) return;
        clearInputText();
        scrollDown();
        if (!text.isEmpty() || (forwardIds != null && !forwardIds.isEmpty())) {
            playMessageSound(SettingsManager.messageSendSound());
        }

        if (pendingReplyId != null) {
            MessageManager.getInstance().sendMessage(account, user, text, pendingReplyId, pendingReplyTo);
            hideForwardPanel();
            setFirstUnreadMessageId(null);
        } else if (forwardIds != null && !forwardIds.isEmpty()) {
            sendForwardMessage(forwardIds, text);
        } else if (!text.isEmpty()) {
            MessageManager.getInstance().sendMessage(account, user, text, null, null, ephemeralSeconds, spoiler ? "" : null);
            setFirstUnreadMessageId(null);
        } else {
            return;
        }

        listener.onMessageSent();

        if (SettingsManager.chatsHideKeyboard() == SettingsManager.ChatsHideKeyboard.always
                || (getActivity().getResources().getBoolean(R.bool.landscape)
                && SettingsManager.chatsHideKeyboard() == SettingsManager.ChatsHideKeyboard.landscape)) {
            ChatActivity.hideKeyboard(getActivity());
        }
    }


    public void updateContact() {
        updateSendButtonSecurityLevel();
        updateComposerSecurity();
    }

    private boolean supportsOmemo(AbstractChat chat) {
        return chat != null && chat.getType() == org.jivesoftware.smack.packet.Message.Type.chat
                && !chat.isPrivateMucChat() && !chat.isGroupchat();
    }

    private boolean requiresOmemo() {
        return supportsOmemo(getChat()) && OmemoSessions.getInstance().isRequired(account, user);
    }

    private void openOmemoDevices() {
        if (isAdded() && supportsOmemo(getChat())) {
            startActivity(OmemoDevicesActivity.createIntent(requireContext(), account, user));
        }
    }

    private void answerSubscription(View chatView, boolean accept) {
        AccountJid owner = account;
        UserJid contact = user;
        var presence = com.xabber.android.data.roster.PresenceManager.getInstance();
        if (owner == null || contact == null || !presence.hasSubscriptionRequest(owner, contact)) return;
        View allow = chatView.findViewById(R.id.ng_chat_subscription_accept);
        View decline = chatView.findViewById(R.id.ng_chat_subscription_decline);
        allow.setEnabled(false);
        decline.setEnabled(false);
        Application app = Application.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                presence.answerSubscription(owner, contact, accept);
            } catch (com.xabber.android.data.NetworkException failure) {
                app.onError(failure);
            } finally {
                app.runOnUiThread(() -> {
                    allow.setEnabled(true);
                    decline.setEnabled(true);
                    if (getView() == chatView) updateComposerSecurity();
                });
            }
        });
    }

    /** Shows the next-send policy, never a promise that an unsent message is already protected. */
    private void updateComposerSecurity() {
        if (composerSecurityRow == null || !isAdded()) return;
        View content = getView();
        if (content != null) {
            var subscription = content.findViewById(R.id.ng_chat_subscription);
            var pending = account == null || user == null ? null
                    : com.xabber.android.data.roster.PresenceManager.getInstance().getSubscriptionRequest(account, user);
            subscription.setVisibility(pending == null ? View.GONE : View.VISIBLE);
            if (pending != null) {
                ((TextView) subscription.findViewById(R.id.ng_chat_subscription_prompt))
                        .setText(pending.getConfirmation());
            }
        }
        boolean timed = updateSendTimerBadge();
        AbstractChat chat = getChat();
        if (chat == null || chat instanceof RoomChat
                || (!supportsOmemo(chat) && SettingsManager.securityOtrMode(account) == SettingsManager.SecurityOtrMode.disabled)) {
            composerSecurityRow.setVisibility(View.GONE);
            if (sendButton != null) sendButton.setContentDescription(getString(R.string.chat_send));
            return;
        }

        boolean required = requiresOmemo();
        var protocol = OmemoSessions.getInstance().outgoingProtocol(account, user);
        boolean pq = required && protocol == SettingsManager.RequiredChatEncryption.monocles_pq;
        Boolean modern = required ? switch (protocol) {
            case omemo2 -> Boolean.TRUE;
            case omemo -> Boolean.FALSE;
            default -> modernComposerProtocol;
        } : null;
        SecurityLevel otr = OTRManager.getInstance().getSecurityLevel(account, user);
        boolean otrRequired = SettingsManager.securityOtrMode(account) == SettingsManager.SecurityOtrMode.required;
        int title;
        int detail;
        int sendDescription;
        boolean protectedMode;
        if (required) {
            title = R.string.ng_composer_omemo_required;
            detail = R.string.ng_composer_omemo_detail;
            if (pq) {
                title = R.string.ng_monocles_pq;
                detail = R.string.ng_monocles_composer_detail;
            } else if (modern != null) {
                title = modern ? R.string.ng_composer_modern : R.string.ng_composer_legacy;
                detail = modern ? R.string.ng_composer_modern_detail : R.string.ng_composer_legacy_detail;
            }
            sendDescription = R.string.ng_composer_send_omemo;
            protectedMode = true;
        } else if (otr == SecurityLevel.verified || otr == SecurityLevel.encrypted) {
            title = otr == SecurityLevel.verified ? R.string.ng_composer_otr_verified : R.string.ng_composer_otr_encrypted;
            detail = R.string.ng_composer_otr_detail;
            sendDescription = R.string.ng_composer_send_otr;
            protectedMode = true;
        } else if (otrRequired) {
            title = R.string.ng_composer_otr_required;
            detail = R.string.ng_composer_otr_required_detail;
            sendDescription = R.string.ng_composer_send_otr;
            protectedMode = true;
        } else {
            title = R.string.ng_composer_plain;
            detail = R.string.ng_composer_plain_detail;
            sendDescription = otr == SecurityLevel.finished ? R.string.chat_send : R.string.ng_composer_send_plain;
            protectedMode = false;
        }

        boolean dark = SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark;
        var colorProtocol = pq ? com.xabber.android.data.message.MessageEncryption.OMEMO_2_PQ
                : modern != null ? (modern ? com.xabber.android.data.message.MessageEncryption.OMEMO_2
                : com.xabber.android.data.message.MessageEncryption.OMEMO)
                : !required && protectedMode
                ? com.xabber.android.data.message.MessageEncryption.OTR : null;
        int color = com.xabber.android.ui.helper.EncryptionColors.forProtocol(colorProtocol, dark);
        int tint = ContextCompat.getColor(requireContext(), color);
        composerSecurityIcon.setImageResource(protectedMode ? R.drawable.ng_lock_closed : R.drawable.ng_lock_open);
        composerSecurityIcon.setColorFilter(tint);
        composerSecurityTitle.setText(title);
        composerSecurityTitle.setTextColor(tint);
        composerSecurityRow.setTooltipText(getString(detail));
        composerSecurityRow.setContentDescription(getString(title) + ". " + getString(detail)
                + ". " + getString(R.string.ng_composer_open_options));
        composerSecurityRow.setVisibility(View.VISIBLE);
        if (sendButton != null) sendButton.setContentDescription(getString(
                editingMessageId == null ? sendDescription : R.string.ng_edit_save));
        if (timed && sendMode == SEND_SPOILER) sendButton.setContentDescription(getString(R.string.ng_spoiler_send));
        else if (timed) sendButton.setContentDescription(getString(R.string.ng_send_timer_description,
                getString(SEND_MODE_LABELS[sendMode])));
    }

    private void onScrollDownClick() {
        AbstractChat chat = getChat();
        if (chat != null) {
            int unread = chat.getUnreadMessageCount();
            int lastVisiblePosition = layoutManager.findLastVisibleItemPosition();
            if (unread == 0 || lastVisiblePosition + 2 >= chatMessageAdapter.getItemCount() - unread) {
                // scroll down
                scrollDown();

                // scroll to unread
            } else scrollToFirstUnread(unread);
        }
    }

    private void scrollDown() {

        realmRecyclerView.scrollToPosition(chatMessageAdapter.getItemCount() - 1);
    }

    private void scrollToFirstUnread(int unreadCount) {
        layoutManager.scrollToPositionWithOffset(
                chatMessageAdapter.getItemCount() - unreadCount, 200);
    }

    private void updateSendButtonSecurityLevel() {
        SecurityLevel securityLevel = OTRManager.getInstance().getSecurityLevel(account, user);
        if (sendButton != null && editingMessageId == null)
            sendButton.setImageLevel(supportsOmemo(getChat()) ? 0 : securityLevel.getImageLevel());
    }

    public boolean isEqual(BaseEntity chat) {
        return chat != null && this.account.equals(chat.getAccount()) && this.user.equals(chat.getUser());
    }

    public void setInputText(String additional) {
        skipOnTextChanges = true;
        inputView.setText(additional);
        inputView.setSelection(additional.length());
        skipOnTextChanges = false;
    }

    public void setInputTextAtCursor(String additional) {
        skipOnTextChanges = true;
        String currentText = inputView.getText().toString();
        if (currentText.isEmpty()) {
            inputView.setText(additional);
            inputView.setSelection(additional.length());
        } else {
            int cursorPosition = inputView.getSelectionStart();
            String first = currentText.substring(0, cursorPosition);
            String second = currentText.substring(cursorPosition);
            inputView.setText(first.concat(additional).concat(second));
            inputView.setSelection(first.length() + additional.length());
        }
        skipOnTextChanges = false;
    }

    public AccountJid getAccount() {
        return account;
    }

    public UserJid getUser() {
        return user;
    }

    private void clearInputText() {
        skipOnTextChanges = true;
        inputView.getText().clear();
        skipOnTextChanges = false;
    }

    @Override
    public boolean onMenuItemClick(MenuItem item) {
        return ((ChatActivity)getActivity()).onMenuItemClick(item);
    }

    public void onExportChatClick() {
        if (PermissionsRequester.requestFileWritePermissionIfNeeded(this, PERMISSIONS_REQUEST_EXPORT_CHAT)) {
            showExportChatDialog();
        }

    }

    private void showExportChatDialog() {
        ChatExportDialogFragment.newInstance(account, user).show(getFragmentManager(), "CHAT_EXPORT");
    }

    public void stopEncryption(AccountJid account, UserJid user) {
        try {
            OTRManager.getInstance().endSession(account, user);
        } catch (NetworkException e) {
            Application.getInstance().onError(e);
        }
    }

    public void showResourceChoiceAlert(final AccountJid account, final UserJid user, final boolean restartSession) {
        final List<Presence> allPresences = RosterManager.getInstance().getPresences(account, user.getJid());

        final List<Map<String, String>> items = new ArrayList<>();
        for (Presence presence : allPresences) {
            Jid fromJid = presence.getFrom();
            Resourcepart resource = fromJid == null ? null : fromJid.getResourceOrNull();
            if (resource == null) continue;
            ClientInfo clientInfo = CapabilitiesManager.getInstance().getCachedClientInfo(fromJid);

            String client = "";
            if (clientInfo == null) {
                CapabilitiesManager.getInstance().requestClientInfoByUser(account, fromJid);
            } else if (clientInfo == ClientInfo.INVALID_CLIENT_INFO) {
                client = getString(R.string.unknown);
            } else {
                String name = clientInfo.getName();
                if (name != null) {
                    client = name;
                }

                String type = clientInfo.getType();
                if (type != null) {
                    if (client.isEmpty()) {
                        client = type;
                    } else {
                        client = client + "/" + type;
                    }
                }
            }

            Map<String, String> map = new HashMap<>();
            if (!client.isEmpty()) {
                map.put(ResourceAdapter.KEY_CLIENT, client);
            }

            map.put(ResourceAdapter.KEY_RESOURCE, resource.toString());
            items.add(map);
        }
        AbstractChat chat = getChat();
        if (!(chat instanceof RegularChat regular)) {
            Toast.makeText(requireContext(), R.string.otr_select_toast_error, Toast.LENGTH_SHORT).show();
            return;
        }
        if (items.isEmpty()) {
            beginOtr(regular.getOTRresource(), account, user, restartSession);
            return;
        }
        if (items.size() == 1) {
            beginOtr(items.get(0), account, user, restartSession);
            return;
        }
        final ResourceAdapter adapter = new ResourceAdapter(getActivity(), items);
        int initial = 0;
        if (regular.getOTRresource() != null) {
            for (int i = 0; i < items.size(); i++) {
                if (regular.getOTRresource().toString().equals(items.get(i).get(ResourceAdapter.KEY_RESOURCE))) {
                    initial = i;
                    break;
                }
            }
        }
        adapter.setCheckedItem(initial);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.otr_select_resource)
                .setSingleChoiceItems(adapter, initial, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, button) -> {
                    int checkedResource = adapter.getCheckedItem();
                    if (checkedResource >= 0 && checkedResource < items.size()) {
                        beginOtr(items.get(checkedResource), account, user, restartSession);
                    }
                }).show();
    }

    private void beginOtr(Map<String, String> item,
                          AccountJid account, UserJid user, boolean restartSession) {
        try {
            beginOtr(Resourcepart.from(item.get(ResourceAdapter.KEY_RESOURCE)), account, user, restartSession);
        } catch (XmppStringprepException invalidResource) {
            Toast.makeText(requireContext(), R.string.otr_select_toast_error, Toast.LENGTH_SHORT).show();
        }
    }

    private void beginOtr(@Nullable Resourcepart resource,
                          AccountJid account, UserJid user, boolean restartSession) {
        if (requiresOmemo()) return;
        try {
            OTRManager.getInstance().startSessionOnResource(account, user, resource, restartSession);
        } catch (NetworkException e) {
            Application.getInstance().onError(e);
        }
    }

    @Override
    public void onClick(View v) {
        if (v.getId() == R.id.avatar) {
            showContactInfo();
        }
        if (v.getId() == R.id.placeholder) {
            ((ChatActivity)getActivity()).selectPage(1, true);
        }
        if (v.getId() == R.id.actionJoin) {
            ((ChatActivity)getActivity()).onJoinConferenceClick();
            showJoinButtonIfNeed();
        }
        if (v.getId() == R.id.btnScrollDown) {
            onScrollDownClick();
        }
    }

    public void showContactInfo() {
        Intent intent;
        if (MUCManager.getInstance().hasRoom(account, user)) {
            intent = ContactActivity.createIntent(getActivity(), account, user);
        } else {
            intent = ContactEditActivity.createIntent(getActivity(), account, user);
        }
        startActivity(intent);
    }

    public void closeChat(AccountJid account, UserJid user) {
        MessageManager.getInstance().closeChat(account, user);
        NotificationManager.getInstance().removeMessageNotification(account, user);
        listener.onCloseChat();
    }

    public void clearHistory(AccountJid account, UserJid user) {
        ChatHistoryClearDialog.newInstance(account, user).show(getFragmentManager(), ChatHistoryClearDialog.class.getSimpleName());
    }

    public void leaveConference(AccountJid account, UserJid user) {
        MUCManager.getInstance().leaveRoom(account, user.getJid().asEntityBareJidIfPossible());
        closeChat(account, user);
    }

    public void callAttention() {
        try {
            AttentionManager.getInstance().sendAttention(account, user);
        } catch (NetworkException e) {
            Application.getInstance().onError(e);
        }
    }

    @Override
    public void onMessageClick(View caller, int position) {
        int itemViewType = chatMessageAdapter.getItemViewType(position);

        if (itemViewType == MessagesAdapter.VIEW_TYPE_INCOMING_MESSAGE
                || itemViewType == MessagesAdapter.VIEW_TYPE_OUTGOING_MESSAGE
                || itemViewType == MessagesAdapter.VIEW_TYPE_INCOMING_MESSAGE_NOFLEX
                || itemViewType== MessagesAdapter.VIEW_TYPE_OUTGOING_MESSAGE_NOFLEX) {

            clickedMessageItem = chatMessageAdapter.getMessageItem(position);
            if (clickedMessageItem == null) {
                LogManager.w(LOG_TAG, "onMessageClick null message item. Position: " + position);
                return;
            }
            if (!showEphemeralNotice(clickedMessageItem)) showCustomMenu(caller);
        }
    }

    private boolean showEphemeralNotice(MessageItem item) {
        long deadline = item.getEphemeralDeadline();
        if (item.getEphemeralSeconds() <= 0 || deadline < 0) return false;
        long remaining = deadline == 0 ? item.getEphemeralSeconds()
                : Math.max(0, (deadline - System.currentTimeMillis() + 999) / 1000);
        ephemeralNotice.removeCallbacks(hideEphemeralNotice);
        if (remaining == 0) {
            ephemeralNotice.setText(R.string.ng_ephemeral_expired);
        } else {
            int unit = R.string.ng_ephemeral_remaining_seconds;
            long scale = 1;
            if (remaining >= 86400) {
                unit = R.string.ng_ephemeral_remaining_days;
                scale = 86400;
            } else if (remaining >= 3600) {
                unit = R.string.ng_ephemeral_remaining_hours;
                scale = 3600;
            } else if (remaining >= 60) {
                unit = R.string.ng_ephemeral_remaining_minutes;
                scale = 60;
            }
            ephemeralNotice.setText(getString(unit, (remaining + scale - 1) / scale));
        }
        ephemeralNotice.setVisibility(View.VISIBLE);
        ephemeralNotice.postDelayed(hideEphemeralNotice, 3000);
        return true;
    }


    @Override
    public void onChangeCheckedItems(int checkedItems) {
        if (checkedItems > 0) {
            interactionView.setVisibility(View.VISIBLE);
            tvCount.setText(String.valueOf(checkedItems));
            AbstractChat chat = getChat();
            MessageItem selected = checkedItems == 1 ? singleSelectedMessage() : null;
            selectionEdit.setVisibility(chat != null && chat.canEditMessage(selected) ? View.VISIBLE : View.GONE);
            selectionReactions.removeAllViews();
            boolean reactionsAvailable = supportsReactions(selected);
            selectionReactions.setVisibility(reactionsAvailable ? View.VISIBLE : View.GONE);
            if (reactionsAvailable) {
                selectionReactions.addView(createReactionStrip(selected, this::closeInteractionPanel));
            }
        } else interactionView.setVisibility(View.GONE);
    }

    private String[] replyReference(MessageItem item) {
        boolean room = getChat() instanceof RoomChat;
        if (item.getOriginalStanza() != null) {
            try {
                org.jivesoftware.smack.packet.Message original =
                        org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
                String id = room ? com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(original)
                        : com.xabber.xmpp.sid.UniqStanzaHelper.getOriginId(original);
                if (id == null && !room) id = original.getStanzaId();
                if (id != null && !id.isEmpty()) {
                    org.jxmpp.jid.Jid author = original.getFrom();
                    if (author == null && !room && !item.isIncoming()) author = account.getFullJid().asBareJid();
                    return new String[]{id, author == null ? null : author.toString()};
                }
            } catch (Exception ignored) {
                // Older local history can still have the original packet ID.
            }
        }
        String packetId = item.getPacketId();
        if (room || packetId == null || packetId.isEmpty()) return null;
        var author = item.isIncoming() ? user.getBareJid() : account.getFullJid().asBareJid();
        return new String[]{packetId, author.toString()};
    }

    private boolean allowsPlainReactions() {
        AbstractChat chat = getChat();
        if (chat == null) return false;
        var mode = SettingsManager.securityOtrMode(account);
        var level = OTRManager.getInstance().getSecurityLevel(account, user);
        boolean plain = level == SecurityLevel.plain || (level == SecurityLevel.finished
                && mode == SettingsManager.SecurityOtrMode.disabled);
        return !chat.isPrivateMucChat() && !requiresOmemo()
                && (chat instanceof RoomChat || !chat.isGroupchat())
                && mode != SettingsManager.SecurityOtrMode.required && plain;
    }

    private boolean supportsReactions(MessageItem item) {
        if (item == null || !item.isValid() || item.isEncrypted() || item.isRetracted() || !allowsPlainReactions()
                || MessageReactions.targetId(item, getChat() instanceof RoomChat) == null) return false;
        // A missing discovery result can mean that the contact is offline.
        return !(getChat() instanceof RoomChat room) || room.getNickname() != null;
    }

    private void chooseReactions(MessageItem item, View anchor) {
        if (anchor == null || !anchor.isAttachedToWindow() || !supportsReactions(item)) return;
        var popup = new android.widget.PopupWindow(requireContext());
        popup.setContentView(createReactionStrip(item, popup::dismiss));
        popup.setWidth(ViewGroup.LayoutParams.MATCH_PARENT);
        popup.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setElevation(6 * getResources().getDisplayMetrics().density);
        var bounds = new android.graphics.Rect();
        anchor.getWindowVisibleDisplayFrame(bounds);
        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        int panelHeight = Utils.dipToPx(56f, requireContext());
        int top = location[1] - panelHeight;
        if (top < bounds.top) top = Math.min(location[1] + anchor.getHeight(), bounds.bottom - panelHeight);
        popup.showAtLocation(inputLayout, Gravity.TOP | Gravity.START, 0, Math.max(top, bounds.top));
    }

    private View createReactionStrip(MessageItem item, Runnable closePanel) {
        Context context = requireContext();
        float density = getResources().getDisplayMetrics().density;
        var rail = new android.widget.HorizontalScrollView(context);
        rail.setHorizontalScrollBarEnabled(false);
        rail.setFillViewport(true);
        var emojis = new LinearLayout(context);
        emojis.setGravity(Gravity.CENTER_HORIZONTAL);
        int inset = Math.round(8 * density);
        emojis.setPadding(inset, Math.round(4 * density), inset, Math.round(4 * density));
        var surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(ColorManager.getInstance().getChatInputBackgroundColor());
        surface.setCornerRadius(24 * density);
        rail.setBackground(surface);
        rail.addView(emojis);
        String author = reactionAuthor(getChat(), account, user);
        var selected = MessageReactions.selectedBy(item.getReactions(), author);
        var choices = new java.util.LinkedHashSet<>(List.of("👍", "❤️", "😂", "🎉", "😮", "😢", "👎"));
        choices.addAll(selected);
        for (String emoji : choices) {
            var button = new TextView(context);
            button.setText(emoji);
            button.setTextSize(25);
            button.setGravity(Gravity.CENTER);
            button.setContentDescription(emoji);
            button.setSelected(selected.contains(emoji));
            if (button.isSelected()) {
                var outline = new android.graphics.drawable.GradientDrawable();
                outline.setCornerRadius(20 * density);
                outline.setStroke(Math.round(2 * density), ColorManager.getInstance()
                        .getThemeColor(context, R.attr.ng_chat_preview_self_color));
                button.setBackground(outline);
            }
            int size = Math.round(43 * density);
            emojis.addView(button, new LinearLayout.LayoutParams(size, size));
            button.setOnClickListener(v -> {
                toggleReaction(item, emoji);
                closePanel.run();
            });
        }
        return rail;
    }

    private static String reactionAuthor(AbstractChat chat, AccountJid sender, UserJid recipient) {
        return chat instanceof RoomChat room ? recipient.getBareJid() + "/" + room.getNickname()
                : sender.getFullJid().asBareJid().toString();
    }

    private void toggleReaction(MessageItem item, String emoji) {
        if (!supportsReactions(item) || !sendingReactions.add(item.getUniqueId())) return;
        String uniqueId = item.getUniqueId();
        AbstractChat chat = getChat();
        boolean room = chat instanceof RoomChat;
        String id = MessageReactions.targetId(item, room);
        AccountJid sender = account;
        UserJid recipient = user;
        String author = reactionAuthor(chat, sender, recipient);
        var selected = MessageReactions.selectedBy(item.getReactions(), author);
        if (!selected.add(emoji)) selected.remove(emoji);
        var stanza = MessageReactions.create(recipient.getBareJid(), chat.getType(), id, selected,
                MessageReactions.allowsStorage(item));
        Application app = Application.getInstance();
        app.runInBackground(() -> {
            try {
                com.xabber.android.data.connection.StanzaSender.sendStanza(sender, stanza);
                if (!room) app.runOnUiThread(() -> MessageReactions.store(sender, recipient, id, author, selected, false));
            } catch (com.xabber.android.data.NetworkException error) {
                app.runOnUiThread(() -> Toast.makeText(app, R.string.ng_reaction_failed, Toast.LENGTH_SHORT).show());
            } finally {
                app.runOnUiThread(() -> sendingReactions.remove(uniqueId));
            }
        });
    }
    private org.jivesoftware.smack.packet.Message conferenceMessage(MessageItem item) {
        if (!item.isFromMUC() || item.getOriginalStanza() == null) return null;
        try {
            org.jivesoftware.smack.packet.Message invitation = org.jivesoftware.smack.util.PacketParserUtils
                    .parseStanza(item.getOriginalStanza());
            if (invitation.getFrom() == null
                    || !item.getUser().getBareJid().equals(invitation.getFrom().asBareJid())
                    || com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(invitation) == null
                    || com.xabber.android.data.call.ConferenceInvitation.conferenceAddress(invitation) == null) {
                return null;
            }
            return invitation;
        } catch (Exception malformed) {
            return null;
        }
    }

    private final java.util.Set<String> joinedConferences = new java.util.HashSet<>();

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList("joinedConferences", new ArrayList<>(joinedConferences));
        outState.putStringArrayList("forwardIds", new ArrayList<>(forwardIds));
        outState.putString("pendingReplyId", pendingReplyId);
        outState.putString("pendingReplyTo", pendingReplyTo);
        if (editingMessageId != null) {
            outState.putString("editingMessageId", editingMessageId);
            outState.putString("editingMessageText", inputView.getText().toString());
        }
    }

    @Override public void onViewStateRestored(Bundle state) {
        super.onViewStateRestored(state);
        if (state == null || !state.containsKey("editingMessageId")) return;
        editingMessageId = state.getString("editingMessageId");
        inputView.setText(state.getString("editingMessageText"));
        inputView.setSelection(inputView.length());
        updateEditControls();
    }

    private void updateConference(MessageItem item, boolean leave) {
        var invitation = conferenceMessage(item);
        if (invitation == null) return;
        AccountJid sender = item.getAccount();
        String id = item.getUniqueId();
        try {
            var response = leave
                    ? com.xabber.android.data.call.ConferenceInvitation.left(invitation)
                    : com.xabber.android.data.call.ConferenceInvitation.accept(invitation);
            if (!leave) {
                var address = com.xabber.android.data.call.ConferenceInvitation.conferenceAddress(invitation);
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(address.toASCIIString())));
                joinedConferences.add(id);
            }
            com.xabber.android.data.connection.StanzaSender.sendStanza(sender, response);
            if (leave) joinedConferences.remove(id);
        } catch (android.content.ActivityNotFoundException unavailable) {
            Toast.makeText(requireContext(), R.string.ng_conference_no_browser, Toast.LENGTH_SHORT).show();
        } catch (com.xabber.android.data.NetworkException unavailable) {
            Application.getInstance().onError(unavailable);
        }
    }

    private void confirmRetraction() {
        AbstractChat chat = getChat();
        if (chat == null || !chat.canRetractMessage(clickedMessageItem)) return;
        String id = clickedMessageItem.getUniqueId();
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ng_message_retract_action)
                .setMessage(R.string.ng_message_retract_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ng_message_retract_short, (dialog, button) ->
                        chat.retractMessage(id, sent -> {
                            if (!sent && isAdded()) Toast.makeText(requireContext(),
                                    R.string.ng_message_retract_failed, Toast.LENGTH_SHORT).show();
                        }))
                .show();
    }

    private MessageItem singleSelectedMessage() {
        var ids = chatMessageAdapter.getCheckedItemIds();
        if (ids.size() != 1) return null;
        return com.xabber.android.data.database.MessageDatabaseManager.getInstance().getRealmUiThread()
                .where(MessageItem.class).equalTo(MessageItem.Fields.UNIQUE_ID, ids.iterator().next()).findFirst();
    }

    private void editSelectedMessage(MessageItem selected) {
        AbstractChat chat = getChat();
        if (savingEdit || chat == null || !chat.canEditMessage(selected)) return;
        saveInputState();
        editingMessageId = selected.getUniqueId();
        inputView.setText(selected.getText());
        inputView.setSelection(inputView.length());
        updateEditControls();
        openKeyboard();
    }

    private void updateEditControls() {
        if (editBanner == null) return;
        editBanner.setVisibility(editingMessageId == null ? View.GONE : View.VISIBLE);
        sendButton.setImageResource(editingMessageId == null ? R.drawable.ic_send : R.drawable.ic_done);
        sendButton.setEnabled(!savingEdit);
        cancelEditButton.setEnabled(!savingEdit);
        updateComposerSecurity();
        setUpInputViewButtons();
    }

    private void finishEditing() {
        if (editingMessageId == null) return;
        editingMessageId = null;
        savingEdit = false;
        inputView.setError(null);
        restoreInputState();
        updateEditControls();
    }

    private void saveEditing(String text) {
        if (savingEdit || text.isEmpty()) return;
        String id = editingMessageId;
        AbstractChat chat = getChat();
        if (chat == null) return;
        savingEdit = true;
        updateEditControls();
        chat.editMessage(id, text, sent -> {
            if (!isAdded() || getView() == null || chat != getChat() || !id.equals(editingMessageId)) return;
            savingEdit = false;
            if (sent) finishEditing();
            else {
                inputView.setError(getString(R.string.ng_message_edit_failed));
                updateEditControls();
            }
        });
    }

    private void confirmModeration() {
        if (!(getChat() instanceof com.xabber.android.data.extension.muc.RoomChat)) return;
        var room = (com.xabber.android.data.extension.muc.RoomChat) getChat();
        MessageItem selected = clickedMessageItem;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ng_room_moderate)
                .setMessage(R.string.ng_room_moderate_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, button) -> {
                    if (!selected.isValid()) return;
                    room.moderate(selected, accepted -> {
                        if (!accepted && isAdded()) Toast.makeText(requireContext(),
                                R.string.ng_room_moderate_failed, Toast.LENGTH_SHORT).show();
                    });
                }).show();
    }

    public void showCustomMenu(View anchor) {
        messageMenuAnchor = anchor;
        menuItems = new ArrayList<HashMap<String, String>>();
        AbstractChat chat = getChat();
        if (chat instanceof com.xabber.android.data.extension.muc.RoomChat
                && ((com.xabber.android.data.extension.muc.RoomChat) chat).canModerate(clickedMessageItem)) {
            CustomMessageMenu.addMenuItem(menuItems, "action_room_moderate", getString(R.string.ng_room_moderate));
        }
        if (chat != null && chat.canEditMessage(clickedMessageItem)) {
            CustomMessageMenu.addMenuItem(menuItems, "action_edit_text", getString(R.string.ng_message_edit_action));
        }
        if (chat != null && chat.canRetractMessage(clickedMessageItem)) {
            CustomMessageMenu.addMenuItem(menuItems, "action_retract_text", getString(R.string.ng_message_retract_action));
        }
        if (conferenceMessage(clickedMessageItem) != null) {
            if (joinedConferences.contains(clickedMessageItem.getUniqueId())) {
                CustomMessageMenu.addMenuItem(menuItems, "action_conference_left", getString(R.string.ng_conference_left));
            } else {
                CustomMessageMenu.addMenuItem(menuItems, "action_conference_join", getString(R.string.ng_conference_join));
            }
        }
        if (protocolReplyReference(clickedMessageItem) != null || canQuote(clickedMessageItem)) {
            CustomMessageMenu.addMenuItem(menuItems, "action_message_quote", getString(R.string.message_quote));
        }
        if (supportsReactions(clickedMessageItem))
            CustomMessageMenu.addMenuItem(menuItems, "action_reactions", getString(R.string.ng_reactions));
        if (chatMessageAdapter.findReplyTarget(clickedMessageItem) >= 0) {
            CustomMessageMenu.addMenuItem(menuItems, "action_reply_original", getString(R.string.ng_reply_original));
        }

        if (clickedMessageItem.isError() && !clickedMessageItem.isIncoming()) {
            CustomMessageMenu.addMenuItem(menuItems, "action_message_repeat", getString(R.string.message_repeat));
        }

        if (clickedMessageItem.isIncoming() && MUCManager.getInstance()
                .hasRoom(account, user.getJid().asEntityBareJidIfPossible())) {
            CustomMessageMenu.addMenuItem(menuItems, "action_message_appeal", getString(R.string.message_appeal));
        }

        if (!MessageItem.isUploadFileMessage(clickedMessageItem)) {
            CustomMessageMenu.addMenuItem(menuItems, "action_message_copy", getString(R.string.message_copy));
            CustomMessageMenu.addMenuItem(menuItems, "action_message_remove", getString(R.string.message_remove));
        }

        if (clickedMessageItem.isIncoming() && MUCManager.getInstance()
                .hasRoom(account, user.getJid().asEntityBareJidIfPossible())) {
            CustomMessageMenu.addMenuItem(menuItems, "action_message_open_muc_private_chat", getString(R.string.message_open_private_chat));
        }

        if (OTRManager.getInstance().isEncrypted(clickedMessageItem.getText())) {
            CustomMessageMenu.addMenuItem(menuItems, "action_message_show_original_otr", getString(R.string.message_otr_show_original));
        }

        if (!clickedMessageItem.isIncoming()) {
            if (clickedMessageItem.isError()) {
                CustomMessageMenu.addMenuItem(menuItems, "action_message_status", CustomMessageMenuAdapter.STATUS_ERROR);
            } else if (!clickedMessageItem.isSent()) {
                CustomMessageMenu.addMenuItem(menuItems, "action_message_status", CustomMessageMenuAdapter.STATUS_NOT_SEND);
            } else if (clickedMessageItem.isDisplayed()) {
                CustomMessageMenu.addMenuItem(menuItems, "action_message_status", CustomMessageMenuAdapter.STATUS_DISPLAYED);
            } else if (clickedMessageItem.isDelivered()) {
                CustomMessageMenu.addMenuItem(menuItems, "action_message_status", CustomMessageMenuAdapter.STATUS_DELIVERED);
            } else {
                CustomMessageMenu.addMenuItem(menuItems, "action_message_status", CustomMessageMenuAdapter.STATUS_ACK);
            }
        }

        CustomMessageMenu.showMenu(getActivity(), anchor, menuItems, this, this);
    }

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
        if (menuItems != null && menuItems.size() > position) {
            HashMap<String, String> menuItem = menuItems.get(position);

            switch (menuItem.get(CustomMessageMenuAdapter.KEY_ID)) {
                case "action_room_moderate":
                    confirmModeration();
                    break;
                case "action_retract_text":
                    confirmRetraction();
                    break;
                case "action_edit_text":
                    editSelectedMessage(clickedMessageItem);
                    break;
                case "action_conference_join":
                    updateConference(clickedMessageItem, false);
                    break;
                case "action_conference_left":
                    updateConference(clickedMessageItem, true);
                    break;
                case "action_message_repeat":
                    if (clickedMessageItem.haveAttachments()) {
                        HttpFileUploadManager.getInstance()
                                .retrySendFileMessage(clickedMessageItem, getActivity());
                    } else {
                        AccountJid retryAccount = clickedMessageItem.getAccount();
                        UserJid retryUser = clickedMessageItem.getUser();
                        String retryId = clickedMessageItem.getUniqueId();
                        Application.getInstance().runInBackgroundUserRequest(() ->
                                MessageManager.getInstance().removeErrorAndResendMessage(retryAccount, retryUser, retryId));
                    }
                    break;
                case "action_message_copy":
                    Spannable spannable = MessageItem.getSpannable(clickedMessageItem);
                    ((ClipboardManager) getActivity().getSystemService(Context.CLIPBOARD_SERVICE))
                            .setPrimaryClip(ClipData.newPlainText(spannable, spannable));
                    break;
                case "action_message_appeal":
                    mentionUser(clickedMessageItem.getResource().toString());
                    break;
                case "action_message_quote":
                    replyOrQuote(clickedMessageItem);
                    break;
                case "action_reactions":
                    chooseReactions(clickedMessageItem, messageMenuAnchor);
                    break;
                case "action_reply_original":
                    int target = chatMessageAdapter.findReplyTarget(clickedMessageItem);
                    if (target >= 0) realmRecyclerView.post(() -> {
                        realmRecyclerView.stopScroll();
                        realmRecyclerView.requestFocus();
                        layoutManager.scrollToPositionWithOffset(target, 0);
                    });
                    break;
                case "action_message_remove":
                    MessageManager.getInstance().removeMessage(clickedMessageItem.getUniqueId());
                    break;
                case "action_message_open_muc_private_chat":
                    UserJid occupantFullJid = null;
                    try {
                        occupantFullJid = UserJid.from(
                                JidCreate.domainFullFrom(user.getJid().asDomainBareJid(),
                                        clickedMessageItem.getResource()));
                        MessageManager.getInstance().openChat(account, occupantFullJid);
                        startActivity(ChatActivity.createSpecificChatIntent(getActivity(), account, occupantFullJid));

                    } catch (UserJid.UserJidCreateException e) {
                        LogManager.exception(this, e);
                    }
                    break;
                case "action_message_show_original_otr":
                    chatMessageAdapter.addOrRemoveItemNeedOriginalText(clickedMessageItem.getUniqueId());
                    chatMessageAdapter.notifyDataSetChanged();
                    break;
                case "action_message_status":
                    if (clickedMessageItem.isError())
                        showError(clickedMessageItem);
                    break;
                default:
                    break;
            }
        }
    }

    @Override
    public void onDismiss() {
        menuItems = null;
    }

    public void mentionUser(String username) {
        setInputTextAtCursor(username + ", ");
    }

    private void showError(MessageItem message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(getActivity());
        builder.setTitle(R.string.error_description_title)
                .setMessage(message.getErrorDescription())
                .setPositiveButton(android.R.string.ok, null);
        if (message.isError() && !message.isIncoming() && message.haveAttachments()) {
            builder.setNegativeButton(R.string.message_repeat, (dialog, button) ->
                    HttpFileUploadManager.getInstance().retrySendFileMessage(message, requireActivity()));
        }
        if (message.isOmemoRequired()) {
            builder.setNeutralButton(R.string.omemo_title, (dialog, button) ->
                    startActivity(OmemoDevicesActivity.createIntent(requireContext(), account, user)));
        }
        builder.show();
    }

    @Override
    public void onAccountsChanged(Collection<AccountJid> accounts) {
        chatMessageAdapter.notifyDataSetChanged();
    }

    void refreshPhotoPreview(String messageId) {
        if (getView() == null || chatMessageAdapter == null) return;
        int position = chatMessageAdapter.findMessagePosition(messageId);
        if (position != RecyclerView.NO_POSITION) chatMessageAdapter.notifyItemChanged(position);
    }

    private void playIncomingMessageSound() {
        if (!SettingsManager.eventsInChatSounds() || !isAdded()) return;
        var type = getChat() instanceof RoomChat
                ? NotificationChannelUtils.ChannelType.groupChat : NotificationChannelUtils.ChannelType.privateChat;
        var manager = requireContext().getSystemService(android.app.NotificationManager.class);
        var channel = manager == null ? null : NotificationChannelUtils.getMessageChannel(manager, type);
        var sound = channel == null
                ? (type == NotificationChannelUtils.ChannelType.groupChat ? SettingsManager.eventsSoundMuc() : SettingsManager.eventsSound())
                : channel.getSound();
        playMessageSound(sound);
    }

    private void playMessageSound(android.net.Uri sound) {
        if (sound == null || !isAdded()) return;
        AudioManager audio = requireContext().getSystemService(AudioManager.class);
        if (audio == null || audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL
                || audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0
                || audio.isStreamMute(AudioManager.STREAM_NOTIFICATION)
                || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
                || audio.isStreamMute(AudioManager.STREAM_MUSIC)) return;

        AudioAttributes attributes = new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION).build();
        MediaPlayer player = MediaPlayer.create(requireContext(), sound, null,
                attributes, AudioManager.AUDIO_SESSION_ID_GENERATE);
        if (player == null) return;
        player.setOnCompletionListener(MediaPlayer::release);
        player.setOnErrorListener((failed, what, extra) -> {
            failed.release();
            return true;
        });
        player.start();
    }
    @Override
    public int getLastVisiblePosition() {
        return layoutManager.findLastVisibleItemPosition();
    }

    @Override
    public void scrollTo(int position) {
        layoutManager.scrollToPosition(position);
    }

    @Override public boolean keepReadingPosition(int previousBottom) {
        if (layoutManager.findLastCompletelyVisibleItemPosition() == previousBottom) return false;
        View row = layoutManager.findViewByPosition(readingAnchorPosition());
        if (row == null || !(row.getTag(R.id.chat_messages_recycler_view) instanceof String id)) return false;
        int position = chatMessageAdapter.findMessagePosition(id);
        if (position == RecyclerView.NO_POSITION) return false;
        layoutManager.scrollToPositionWithOffset(position, readingAnchorOffset(row));
        return true;
    }

    private int readingAnchorPosition() {
        int first = layoutManager.findFirstCompletelyVisibleItemPosition();
        return first == RecyclerView.NO_POSITION ? layoutManager.findFirstVisibleItemPosition() : first;
    }

    private int readingAnchorOffset(View row) {
        var orientation = androidx.recyclerview.widget.OrientationHelper.createVerticalHelper(layoutManager);
        return orientation.getDecoratedStart(row) - orientation.getStartAfterPadding();
    }

    @Override public void scrollToQuotedMessage(int position) {
        if (realmRecyclerView == null || layoutManager == null) return;
        layoutManager.scrollToPositionWithOffset(position, realmRecyclerView.getHeight() / 4);
    }

    public void saveScrollState() {
        if (layoutManager == null || chatMessageAdapter == null) return;
        int position = layoutManager.findLastCompletelyVisibleItemPosition();
        AbstractChat chat = getChat();

        int first = readingAnchorPosition();
        if (first == RecyclerView.NO_POSITION) return;
        boolean atBottom = !realmRecyclerView.canScrollVertically(1);
        var anchor = chatMessageAdapter.getMessageItem(first);
        View row = layoutManager.findViewByPosition(first);
        String key = sendModeKey();
        var editor = readingPositionPreferences().edit();
        if (atBottom) {
            position = 0;
            editor.remove(key).remove(key + ":offset");
        } else if (anchor != null && row != null) {
            editor.putString(key, anchor.getUniqueId()).putInt(key + ":offset", readingAnchorOffset(row));
        }
        editor.apply();
        if (chat != null) chat.saveLastPosition(position);
    }

    private android.content.SharedPreferences readingPositionPreferences() {
        return requireContext().getSharedPreferences("chat_reading_positions", Context.MODE_PRIVATE);
    }

    public void restoreScrollState(boolean fromNotification) {
        AbstractChat chat = getChat();
        if (chat != null) {
            int position = chat.getLastPosition();
            int unread = chat.getUnreadMessageCount();
            var preferences = readingPositionPreferences();
            String key = sendModeKey();
            String id = preferences.getString(key, null);
            int anchor = fromNotification || id == null ? RecyclerView.NO_POSITION
                    : chatMessageAdapter.findMessagePosition(id);
            if (anchor != RecyclerView.NO_POSITION)
                layoutManager.scrollToPositionWithOffset(anchor, preferences.getInt(key + ":offset", 0));
            else if ((position == 0 || fromNotification) && unread > 0)
                scrollToFirstUnread(unread);
            else if (position > 0)
                layoutManager.scrollToPosition(position);
            setFirstUnreadMessageId(chat.getFirstUnreadMessageId());
            updateNewReceivedMessageCounter(unread);
        }
    }

    @Override
    public void onMessagesUpdated() {
        loadHistoryIfNeed();
    }

    public interface ChatViewerFragmentListener {
        void onCloseChat();
        void onMessageSent();

        void registerChatFragment(ChatFragment chatFragment);
        void unregisterChatFragment();

        void playIncomingAnimation();
    }

    public void showHideNotifyIfNeed() {
        AbstractChat chat = getChat();
        if (chat != null && chat instanceof RegularChat) {
            notifyIntent = ((RegularChat)chat).getIntent();
            if (notifyIntent != null) {
                setupNotifyLayout(notifyIntent);
            } else if (notifyLayout != null)
                notifyLayout.setVisibility(View.GONE);
        }
    }

    public void showPlaceholder(boolean show) {
        if (show) placeholder.setVisibility(View.VISIBLE);
        else placeholder.setVisibility(View.GONE);
    }

    private void inflateJoinLayout() {
        View view = stubJoin.inflate();
        joinLayout = (LinearLayout) view.findViewById(R.id.joinLayout);
        view.findViewById(R.id.actionJoin).setOnClickListener(this);
    }

    public void showJoinButtonIfNeed() {
        AbstractChat chat = getChat();
        if (chat != null && chat instanceof RoomChat) {
            RoomState chatState = ((RoomChat) chat).getState();
            if (chatState == RoomState.unavailable) {
                if (joinLayout == null)
                    inflateJoinLayout();
                joinLayout.setVisibility(View.VISIBLE);
                inputView.setVisibility(View.GONE);
            } else {
                if (joinLayout != null)
                    joinLayout.setVisibility(View.GONE);
                inputView.setVisibility(View.VISIBLE);
            }
        }
    }

    private void setupNotifyLayout(Intent notifyIntent) {
        if (notifyLayout == null || tvNotifyTitle == null || tvNotifyAction == null) {
            inflateNotifyLayout();
        }

        boolean checking = notifyIntent.getBooleanExtra(QuestionActivity.EXTRA_FIELD_CANCEL, false);
        tvNotifyTitle.setText(checking ? R.string.otr_verification_progress_title
                : R.string.otr_verification_notify_title);
        tvNotifyAction.setText(checking ? R.string.otr_verification_notify_button_cancel
                : R.string.otr_verification_notify_button);
        tvNotifyAction.setBackgroundResource(checking ? R.drawable.ng_secondary_button : R.drawable.ng_primary_button);
        tvNotifyAction.setTextColor(checking ? tvNotifyTitle.getCurrentTextColor() : android.graphics.Color.WHITE);
        notifyLayout.setVisibility(View.VISIBLE);
    }

    private void inflateNotifyLayout() {
        View view = stubNotify.inflate();
        tvNotifyTitle = (TextView) view.findViewById(R.id.tvNotifyTitle);
        tvNotifyAction = (TextView) view.findViewById(R.id.tvNotifyAction);
        notifyLayout = view;
        tvNotifyAction.setOnClickListener(v -> {
            if (notifyIntent == null) return;
            startActivity(notifyIntent);
            notifyLayout.setVisibility(View.GONE);
        });
    }

    private void updateTopDateIfNeed() {
        int position = layoutManager.findFirstVisibleItemPosition();
        MessageItem message = chatMessageAdapter.getMessageItem(position);
        if (message != null)
            tvTopDate.setText(StringUtils.getDateStringForMessage(message.getTimestamp()));
    }

    @Override
    public void onBind(MessageItem message) {
        if (message != null && message.isValid() && !message.isRead()) {
            AbstractChat chat = getChat();
            if (chat != null) chat.markAsRead(message, true);
        }
    }

    private void updateUnread() {
        AbstractChat chat = getChat();
        if (chat != null) updateNewReceivedMessageCounter(chat.getUnreadMessageCount());
    }

    private void showScrollDownButtonIfNeed() {
        int pastVisibleItems = layoutManager.findLastVisibleItemPosition();
        boolean isBottom = pastVisibleItems >= chatMessageAdapter.getItemCount() - 1;

        if (isBottom) {
            btnScrollDown.setVisibility(View.GONE);
        } else btnScrollDown.setVisibility(View.VISIBLE);
    }

    private void updateNewReceivedMessageCounter(int count) {
        tvNewReceivedCount.setText(String.valueOf(count));
        if (count > 0)
            tvNewReceivedCount.setVisibility(View.VISIBLE);
        else tvNewReceivedCount.setVisibility(View.GONE);
    }

    private void setFirstUnreadMessageId(String id) {
        chatMessageAdapter.setFirstUnreadMessageId(id);
        chatMessageAdapter.notifyDataSetChanged();
    }

    private void closeInteractionPanel() {
        chatMessageAdapter.resetCheckedItems();
        setUpInputViewButtons();
    }

    /** Forward Panel */

    @Override
    public void onClose() {
        hideForwardPanel();
    }

    private void hideForwardPanel() {
        pendingReplyId = pendingReplyTo = null;
        forwardIds.clear();
        if (getView() != null) setUpInputViewButtons();

        androidx.fragment.app.Fragment panel = forwardPanel;
        forwardPanel = null;
        if (!isAdded()) return;
        FragmentManager manager = getChildFragmentManager();
        if (panel == null) panel = manager.findFragmentById(R.id.secondBottomPanel);
        if (panel instanceof ForwardPanel && !manager.isDestroyed()) {
            manager.beginTransaction().remove(panel).commitAllowingStateLoss();
        }
    }

    public void setForwardIds(List<String> forwardIds) {
        if (savingEdit) return;
        finishEditing();
        pendingReplyId = pendingReplyTo = null;
        this.forwardIds = new ArrayList<>(forwardIds);
        setUpInputViewButtons();
        showForwardPanel(forwardIds);
    }

    private void showForwardPanel(List<String> forwardIds) {
        List<String> ids = new ArrayList<>(forwardIds);
        Activity activity = getActivity();
        if (activity != null && !activity.isFinishing()) {
            FragmentManager fragmentManager = getChildFragmentManager();
            forwardPanel = ForwardPanel.newInstance(ids);
            FragmentTransaction fTrans = fragmentManager.beginTransaction();
            fTrans.replace(R.id.secondBottomPanel, forwardPanel);
            fTrans.commit();
        }
    }

    private void sendForwardMessage(List<String> messages, String text) {
        ForwardManager.forwardMessage(messages, account, user, text);
        hideForwardPanel();
        setFirstUnreadMessageId(null);
    }

    private void openChooserForForward(ArrayList<String> forwardIds) {
        ((ChatActivity)getActivity()).forwardMessages(forwardIds);
    }

    /** Anchor Holder */

    @Override
    public View getAnchor() {
        return tvTopDate;
    }
}
