/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Parcelable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.appcompat.widget.AppCompatButton;
import com.google.android.material.tabs.TabLayout;
import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.ui.preferences.SecuritySettings;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.omemo.OmemoSessions;
import com.xabber.android.data.message.AbstractChat;
import com.xabber.android.data.message.MessageManager;
import org.jivesoftware.smackx.omemo.trust.TrustState;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Individual fingerprint decisions, never trust-on-first-use or a trust-all button. */
public final class OmemoDevicesActivity extends ManagedActivity {
    private static final String ACCOUNT="account", USER="user", SHOW_PQ="showPq";
    private static final int PQ_TAB = 0, MODERN_TAB = 1, LEGACY_TAB = 2;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private AccountJid account; private UserJid user;
    private TextView status;
    private LinearLayout legacySuggestion;
    private boolean modernPeerEmpty;
    private LinearLayout modernDevices;
    private LinearLayout legacyDevices;
    private TextView protocolDescription;
    private boolean openPqOnLoad;
    private LinearLayout pqDevices;
    private TabLayout protocolTabs;
    private boolean ownScreen;
    private AppCompatButton refreshButton;
    private int primaryColor;
    private int secondaryColor;
    private int accentColor;
    private int cardColor;
    private int dividerColor;
    public static Intent createIntent(Context context,AccountJid account,UserJid user) {
        return new Intent(context,OmemoDevicesActivity.class).putExtra(ACCOUNT,(Parcelable)account).putExtra(USER,(Parcelable)user);
    }
    public static Intent createOwnIntent(Context context, AccountJid account) {
        return new Intent(context, OmemoDevicesActivity.class).putExtra(ACCOUNT, (Parcelable) account);
    }

    public static Intent createOwnPqIntent(Context context, AccountJid account) {
        return createOwnIntent(context, account).putExtra(SHOW_PQ, true);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);if(isFinishing())return;
        account=getIntent().getParcelableExtra(ACCOUNT);user=getIntent().getParcelableExtra(USER);
        if (account == null) { finish(); return; }
        ownScreen = user == null;
        if (ownScreen) {
            try {
                user = UserJid.from(account.getFullJid().asBareJid());
            } catch (UserJid.UserJidCreateException invalid) {
                finish();
                return;
            }
        }
        AbstractChat chat=MessageManager.getInstance().getChat(account,user);
        if(chat!=null&&(chat.isPrivateMucChat()||chat.getType()!=org.jivesoftware.smack.packet.Message.Type.chat)){finish();return;}
        var colors = obtainStyledAttributes(new int[]{android.R.attr.textColorPrimary,
                android.R.attr.textColorSecondary, R.attr.colorAccent, R.attr.chat_input_background,
                R.attr.settings_separator_background_color});
        primaryColor = colors.getColor(0, 0xFF18233A);
        secondaryColor = colors.getColor(1, primaryColor);
        accentColor = colors.getColor(2, primaryColor);
        cardColor = colors.getColor(3, 0xFFF7F8FC);
        dividerColor = colors.getColor(4, secondaryColor);
        colors.recycle();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Toolbar toolbar = new Toolbar(this);
        toolbar.setTitle(ownScreen ? R.string.omemo_my_devices : R.string.omemo_title);
        toolbar.setSubtitle(user.toString());
        toolbar.setBackgroundColor(cardColor);
        toolbar.setTitleTextColor(primaryColor);
        toolbar.setSubtitleTextColor(secondaryColor);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_left);
        if (toolbar.getNavigationIcon() != null) toolbar.getNavigationIcon().mutate().setTint(primaryColor);
        toolbar.setNavigationContentDescription(R.string.omemo_close);
        toolbar.setNavigationOnClickListener(v -> finish());
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(64)));

        protocolTabs = new TabLayout(this);
        protocolTabs.setTabMode(TabLayout.MODE_FIXED);
        protocolTabs.setTabGravity(TabLayout.GRAVITY_FILL);
        protocolTabs.setBackgroundColor(cardColor);
        protocolTabs.setTabTextColors(secondaryColor, accentColor);
        protocolTabs.setSelectedTabIndicatorColor(accentColor);
        protocolTabs.addTab(protocolTabs.newTab().setText(R.string.ng_monocles_pq));
        protocolTabs.addTab(protocolTabs.newTab().setText(R.string.ng_composer_modern));
        protocolTabs.addTab(protocolTabs.newTab().setText(R.string.ng_composer_legacy));
        setPqTabEnabled(false);
        root.addView(protocolTabs, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout overview = card(content);
        protocolDescription = text("", 14);
        overview.addView(protocolDescription);
        overview.addView(text(getString(ownScreen ? R.string.omemo_my_devices_explanation : R.string.omemo_explanation), 14));
        status = text(getString(R.string.omemo_loading), 14);
        overview.addView(status);
        refreshButton = button(R.string.omemo_refresh);
        refreshButton.setOnClickListener(v -> refresh(true));
        overview.addView(refreshButton);
        modernDevices = new LinearLayout(this);
        modernDevices.setOrientation(LinearLayout.VERTICAL);
        content.addView(modernDevices);
        legacyDevices = new LinearLayout(this);
        legacyDevices.setOrientation(LinearLayout.VERTICAL);
        content.addView(legacyDevices);
        pqDevices = new LinearLayout(this);
        pqDevices.setOrientation(LinearLayout.VERTICAL);
        content.addView(pqDevices);
        protocolTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                openPqOnLoad = false;
                showProtocol(tab.getPosition());
                scroll.scrollTo(0, 0);
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });
        int savedTab = state == null ? MODERN_TAB : state.getInt("omemoProtocolTab", MODERN_TAB);
        int initialTab = savedTab == LEGACY_TAB ? LEGACY_TAB : MODERN_TAB;
        protocolTabs.selectTab(protocolTabs.getTabAt(initialTab));
        showProtocol(initialTab);
        openPqOnLoad = state == null ? getIntent().getBooleanExtra(SHOW_PQ, false) : savedTab == PQ_TAB;
        setContentView(root);
        refresh();
    }

    private void showProtocol(int tab) {
        protocolDescription.setText(switch (tab) {
            case PQ_TAB -> R.string.omemo_pq_description;
            case LEGACY_TAB -> R.string.omemo_legacy_description;
            default -> R.string.omemo_modern_description;
        });
        modernDevices.setVisibility(tab == MODERN_TAB ? View.VISIBLE : View.GONE);
        legacyDevices.setVisibility(tab == LEGACY_TAB ? View.VISIBLE : View.GONE);
        pqDevices.setVisibility(tab == PQ_TAB ? View.VISIBLE : View.GONE);
    }

    private void setPqTabEnabled(boolean enabled) {
        var tab = protocolTabs.getTabAt(PQ_TAB);
        if (tab == null) return;
        tab.view.setEnabled(enabled);
        tab.view.setAlpha(enabled ? 1f : 0.45f);
    }

    private void loadPqDevices() throws InterruptedException {
        try {
            var sessions = OmemoSessions.getInstance();
            var entries = ownScreen ? java.util.List.<OmemoSessions.MonoclesFingerprint>of()
                    : sessions.monoclesFingerprints(account, user);
            if (!ownScreen && entries.isEmpty()) {
                show(this::showPqUnavailable);
                return;
            }
            var local = sessions.localMonoclesFingerprint(account);
            show(() -> {
                var own = card(pqDevices);
                own.addView(text(getString(R.string.ng_monocles_own, local.device()), 18));
                fingerprint(own, local.fingerprint());
                if (ownScreen) {
                    own.addView(text(getString(R.string.ng_monocles_account_summary), 14));
                    var publish = button(R.string.ng_monocles_publish);
                    publish.setOnClickListener(view -> publishOwnPqDevice(publish));
                    own.addView(publish);
                    addShareButton(own, getString(R.string.ng_monocles_pq) + "\n"
                            + account.getFullJid().asBareJid() + "\n" + groupedFingerprint(local.fingerprint()));
                    showPqAvailable();
                    return;
                }
                sectionTitle(pqDevices, R.string.ng_monocles_contact_devices, entries.size());
                for (var entry : entries) {
                    var device = card(pqDevices);
                    device.addView(text(Integer.toString(entry.device()), 18));
                    fingerprint(device, entry.fingerprint());
                }
                showPqAvailable();
            });
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (Exception unavailable) {
            show(this::showPqUnavailable);
        }
    }

    private void showPqAvailable() {
        setPqTabEnabled(true);
        if (openPqOnLoad) protocolTabs.selectTab(protocolTabs.getTabAt(PQ_TAB));
    }

    private void showPqUnavailable() {
        openPqOnLoad = false;
        setPqTabEnabled(false);
        pqDevices.addView(text(getString(R.string.ng_monocles_unavailable), 14));
    }

    private void publishOwnPqDevice(AppCompatButton publish) {
        publish.setEnabled(false);
        worker.execute(() -> {
            int message = R.string.ng_monocles_published;
            try {
                OmemoSessions.getInstance().publishLocalMonoclesDevice(account);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception unavailable) {
                message = R.string.ng_monocles_unavailable;
            }
            int result = message;
            show(() -> {
                publish.setEnabled(true);
                android.widget.Toast.makeText(this, result, android.widget.Toast.LENGTH_LONG).show();
            });
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (protocolTabs != null) state.putInt("omemoProtocolTab", protocolTabs.getSelectedTabPosition());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int sp) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(sp >= 16 ? primaryColor : secondaryColor);
        view.setPadding(0, dp(4), 0, dp(4));
        if (sp >= 16) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private void sectionTitle(LinearLayout devices, int label, int count) {
        String heading = count < 0 ? getString(label)
                : getString(R.string.omemo_device_section_count, getString(label), count);
        TextView title = text(heading, 16);
        title.setTextColor(accentColor);
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        title.setPadding(dp(4), dp(16), dp(4), dp(4));
        devices.addView(title);
    }

    private AppCompatButton button(int label) {
        AppCompatButton button = new AppCompatButton(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(accentColor);
        button.setTextSize(14);
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        android.util.TypedValue ripple = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        if (ripple.resourceId != 0) button.setBackgroundResource(ripple.resourceId);
        return button;
    }

    private void refresh() {
        refresh(false);
    }

    private void refresh(boolean userRequested) {
        if (!refreshButton.isEnabled()) return;
        int tab = protocolTabs.getSelectedTabPosition();
        refreshButton.setEnabled(false);
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.omemo_loading);
        modernPeerEmpty = false;
        legacySuggestion = null;
        modernDevices.removeAllViews();
        legacyDevices.removeAllViews();
        pqDevices.removeAllViews();
        worker.execute(()->{
            if (userRequested && ownScreen && (tab == LEGACY_TAB || tab == MODERN_TAB)) {
                var mode = tab == LEGACY_TAB ? OmemoSessions.ChatRequirement.OMEMO
                        : OmemoSessions.ChatRequirement.OMEMO_2;
                try {
                    OmemoSessions.getInstance().republishOwnDevices(account, mode);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    show(() -> {
                        refreshButton.setEnabled(true);
                        status.setText(R.string.omemo_refresh_error);
                    });
                    return;
                } catch (Exception failure) {
                    android.util.Log.w("OmemoDevices", mode + " publication: " + failure.getClass().getSimpleName());
                    show(() -> android.widget.Toast.makeText(this, R.string.omemo_refresh_error,
                            android.widget.Toast.LENGTH_LONG).show());
                }
            }
            try {
                String ownFingerprint = OmemoSessions.getInstance().localModernFingerprint(account);
                long modernId = OmemoSessions.getInstance().localModernDeviceId(account);
                show(()->{
                    LinearLayout own = card(modernDevices);
                    own.addView(text(getString(R.string.omemo_modern_current_device, modernId),18));
                    own.addView(text(getString(R.string.omemo_compare_own),14));
                    fingerprint(own,ownFingerprint);
                    addShareButton(own, "OMEMO 2\n" + account.getFullJid().asBareJid() + "\n" + groupedFingerprint(ownFingerprint));
                });
            } catch(Exception e){show(()->modernDevices.addView(text(getString(R.string.omemo_storage_error),14)));}
            if (!account.getFullJid().asBareJid().equals(user.getJid().asBareJid())) {
                loadModernDevices(false);
            }
            if (!Thread.currentThread().isInterrupted()) loadModernDevices(true);
            if (Thread.currentThread().isInterrupted()) return;
            try {
                loadPqDevices();
                OmemoSessions.Snapshot snapshot = OmemoSessions.getInstance().devices(account, user);
                show(() -> render(snapshot));
            } catch (OmemoSessions.LegacyDeviceLoadException e) {
                show(() -> legacyDevices.addView(text(getString(legacyErrorMessage(e.status())), 14)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception | LinkageError e) {
                android.util.Log.w("OmemoDevices", "Legacy device refresh failed: " + e.getClass().getName());
                show(() -> {
                    legacyDevices.addView(text(getString(R.string.omemo_legacy_refresh_error), 14));
                });
            } finally {
                show(() -> {
                    refreshButton.setEnabled(true);
                    status.setText(getString(R.string.omemo_last_check,
                            android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date())));
                });
            }
        });
    }

    private void loadModernDevices(boolean own) {
        int heading = own ? R.string.omemo_modern_own_devices : R.string.omemo_modern_contact_devices;
        try {
            OmemoSessions sessions = OmemoSessions.getInstance();
            OmemoSessions.DeviceCheck check = sessions.checkModernDevices(account,
                    own ? UserJid.from(account.getFullJid().asBareJid()) : user);
            var entries = check.devices();
            show(() -> {
                sectionTitle(modernDevices, heading, entries.size() + check.unavailable().size());
                showDeviceSummary(modernDevices, entries);
                renderDevices(modernDevices, entries);
                for (long id : check.unavailable()) {
                    LinearLayout unavailable = card(modernDevices);
                    unavailable.addView(text(getString(R.string.omemo_device_id, id), 18));
                    unavailable.addView(text(getString(R.string.omemo_bundle_unavailable), 14));
                }
                if (entries.isEmpty() && check.unavailable().isEmpty()) {
                    modernDevices.addView(text(getString(own ? R.string.omemo_no_own_devices : R.string.omemo_no_modern_peer), 14));
                    if (!own) {
                        modernPeerEmpty = true;
                        legacySuggestion = card(modernDevices);
                        legacySuggestion.setVisibility(View.GONE);
                    }
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            show(() -> {
                sectionTitle(modernDevices, heading, -1);
                modernDevices.addView(text(getString(R.string.omemo_refresh_error), 14));
            });
        }
    }
    private void render(OmemoSessions.Snapshot snapshot){
        LinearLayout own = card(legacyDevices);
        own.addView(text(getString(R.string.omemo_legacy_current_device, snapshot.deviceId()), 18));
        fingerprint(own, snapshot.fingerprint());
        own.addView(text(getString(R.string.omemo_compare_own),14));
        String contact = legacyContactUri(account.getFullJid().asBareJid().toString(), snapshot.deviceId(), snapshot.fingerprint());
        if (contact != null) addShareButton(own, contact);
        renderLegacyList(snapshot.own(), true, R.string.omemo_legacy_own_devices, R.string.omemo_no_own_devices);
        if (!ownScreen) {
            renderLegacyList(snapshot.peer(), false, R.string.omemo_legacy_contact_devices, R.string.omemo_no_devices);
            if (modernPeerEmpty && !snapshot.peer().devices().isEmpty()) showLegacySuggestion();
        }
    }

    private void renderLegacyList(OmemoSessions.LegacyDeviceCheck check, boolean ownDevices, int heading, int empty) {
        var error = check.error();
        sectionTitle(legacyDevices, heading,
                error == null ? check.devices().size() + check.unavailable().size() : -1);
        if (error != null) {
            legacyDevices.addView(text(getString(legacyErrorMessage(error)), 14));
            return;
        }
        showDeviceSummary(legacyDevices, check.devices());
        renderDevices(legacyDevices, check.devices());
        for (int id : check.unavailable()) {
            LinearLayout unavailable = card(legacyDevices);
            unavailable.addView(text(getString(R.string.omemo_device_id, id), 18));
            int detail = check.missing().contains(id) ? R.string.ng_legacy_bundle_absent
                    : ownDevices ? R.string.omemo_legacy_missing_own_keys : R.string.omemo_legacy_missing_peer_keys;
            unavailable.addView(text(getString(detail), 14));
            if (ownDevices) {
                addUnpublishButton(unavailable, id,
                        () -> OmemoSessions.getInstance().removeOwnLegacyDevice(account, id));
            }
        }
        if (check.devices().isEmpty() && check.unavailable().isEmpty()) {
            legacyDevices.addView(text(getString(empty), 14));
        }
    }

    private static int legacyErrorMessage(OmemoSessions.LegacyListStatus status) {
        return switch (status) {
            case ACCESS_DENIED -> R.string.omemo_legacy_access_denied;
            case OFFLINE -> R.string.omemo_legacy_offline;
            case TIMEOUT -> R.string.omemo_legacy_timeout;
            case REQUEST_FAILED -> R.string.omemo_legacy_refresh_error;
            case INITIALIZATION_FAILED -> R.string.omemo_legacy_initialization_error;
        };
    }
    private void showDeviceSummary(LinearLayout parent, java.util.List<OmemoSessions.Device> entries) {
        if (entries.isEmpty()) return;
        int verified = 0;
        int pending = 0;
        for (OmemoSessions.Device device : entries) {
            if (device.trust == TrustState.trusted && !device.changed) verified++;
            if (device.trust == TrustState.undecided || device.changed) pending++;
        }
        parent.addView(text(getString(R.string.omemo_device_summary, verified, pending,
                entries.size() - verified - pending), 14));
    }

    private void showLegacySuggestion() {
        var policy = SettingsManager.requiredChatEncryption(account);
        var sessions = OmemoSessions.getInstance();
        if (sessions.outgoingProtocol(account, user) != SettingsManager.RequiredChatEncryption.omemo2) return;
        legacySuggestion.setVisibility(View.VISIBLE);
        if (policy != SettingsManager.RequiredChatEncryption.chat) {
            legacySuggestion.addView(text(getString(R.string.omemo_legacy_account_hint), 14));
            AppCompatButton settings = button(R.string.ng_settings_encryption);
            settings.setOnClickListener(v -> startActivity(SecuritySettings.createAccountIntent(this, account)));
            legacySuggestion.addView(settings);
            return;
        }
        AppCompatButton useLegacy = button(R.string.omemo_choose_legacy);
        useLegacy.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.omemo_choose_legacy)
                .setMessage(R.string.omemo_choose_legacy_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    useLegacy.setEnabled(false);
                    worker.execute(() -> {
                        try {
                            sessions.setRequired(account, user, OmemoSessions.ChatRequirement.OMEMO);
                            show(() -> {
                                protocolTabs.selectTab(protocolTabs.getTabAt(LEGACY_TAB));
                                refresh();
                            });
                        } catch (Exception failure) {
                            show(() -> {
                                useLegacy.setEnabled(true);
                                new AlertDialog.Builder(this).setMessage(R.string.omemo_storage_error)
                                        .setPositiveButton(android.R.string.ok, null).show();
                            });
                        }
                    });
                }).show());
        legacySuggestion.addView(useLegacy);
    }

    private void renderDevices(LinearLayout devices, java.util.List<OmemoSessions.Device> entries){
        for(OmemoSessions.Device device:entries){
            LinearLayout body = card(devices);
            String title = ownScreen ? getString(R.string.omemo_device_id, device.address.getDeviceId())
                    : device.address.getJid() + " · " + device.address.getDeviceId();
            body.addView(text(title, 18));
            int state=device.trust==TrustState.trusted?R.string.omemo_trusted:device.trust==TrustState.untrusted?R.string.omemo_blocked:R.string.omemo_undecided;
            body.addView(text(getString(state),14));
            if(device.changed)body.addView(text(getString(R.string.omemo_identity_changed),14));
            fingerprint(body,device.fingerprint.toString());
            boolean verified = device.trust == TrustState.trusted;
            AppCompatButton action = button(verified ? R.string.omemo_remove_trust : R.string.omemo_verify);
            action.setOnClickListener(v -> confirmTrust(device, !verified));
            body.addView(action);
            if (ownScreen && account.getFullJid().asBareJid().equals(device.address.getJid())) {
                addUnpublishButton(body, device.address.getDeviceId(),
                        () -> OmemoSessions.getInstance().removeOwnDevice(account, device));
            }
        }
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(10), dp(14), dp(8));
        var background = new android.graphics.drawable.GradientDrawable();
        background.setColor(cardColor);
        background.setStroke(dp(1), dividerColor);
        background.setCornerRadius(dp(18));
        content.setBackground(background);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(8);
        parent.addView(content, layout);
        return content;
    }
    private static String groupedFingerprint(String value){
        StringBuilder grouped=new StringBuilder();for(int i=0;i<value.length();i++){if(i>0&&i%8==0)grouped.append(' ');grouped.append(value.charAt(i));}
        return grouped.toString();
    }
    private void fingerprint(LinearLayout body,String value){
        TextView view=text(groupedFingerprint(value),15);view.setTypeface(Typeface.MONOSPACE);view.setTextIsSelectable(true);body.addView(view);
    }
    static String legacyContactUri(String jid, int device, String fingerprint) {
        String hex = fingerprint.toLowerCase(java.util.Locale.ROOT);
        if (hex.length() == 66 && hex.startsWith("05")) hex = hex.substring(2);
        if (device <= 0 || !hex.matches("[0-9a-f]{64}")) return null;
        return "xmpp:" + android.net.Uri.encode(jid, "@") + "?omemo-sid-" + device + "=" + hex;
    }

    private void addShareButton(LinearLayout card, String contact) {
        AppCompatButton share = button(R.string.omemo_share_contact);
        share.setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, contact);
            startActivity(Intent.createChooser(send, getString(R.string.omemo_share_contact)));
        });
        card.addView(share);
    }
    @FunctionalInterface
    private interface UnpublishDevice {
        void run() throws Exception;
    }

    private void addUnpublishButton(LinearLayout card, int deviceId, UnpublishDevice action) {
        AppCompatButton button = button(R.string.omemo_unpublish_device);
        button.setOnClickListener(view -> confirmUnpublish(deviceId, action));
        card.addView(button);
    }

    private void confirmUnpublish(int deviceId, UnpublishDevice action) {
        new AlertDialog.Builder(this).setTitle(R.string.omemo_unpublish_device)
                .setMessage(getString(R.string.omemo_unpublish_explanation, deviceId))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, button) -> {
                    status.setVisibility(View.VISIBLE);
                    status.setText(R.string.omemo_loading);
                    worker.execute(() -> {
                        try {
                            action.run();
                            show(this::refresh);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                        } catch (Exception failure) {
                            show(() -> status.setText(R.string.omemo_unpublish_error));
                        }
                    });
                }).show();
    }

    private void confirmTrust(OmemoSessions.Device device, boolean trust) {
        var panel = new com.xabber.android.ui.helper.FingerprintPanel(this,
                getString(trust ? R.string.omemo_verify_warning : R.string.omemo_remove_warning));
        panel.addKey("🔑", device.address.toString(), groupedFingerprint(device.fingerprint.toString()));
        new AlertDialog.Builder(this)
                .setTitle(trust ? R.string.omemo_verify : R.string.omemo_remove_trust)
                .setView(panel.view())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(trust ? R.string.omemo_verified : R.string.omemo_remove_trust, (dialog, button) -> {
                    status.setVisibility(View.VISIBLE);
                                status.setText(R.string.omemo_loading);
                    worker.execute(() -> {
                        try {
                            OmemoSessions.getInstance().setTrust(account, device, trust);
                            if (trust) retryMessages(device);
                            show(this::refresh);
                        } catch (Exception failure) {
                            show(() -> status.setText(R.string.omemo_trust_error));
                        }
                    });
                }).show();
    }
    private void retryMessages(OmemoSessions.Device device) {
        var owner = device.address.getJid();
        boolean ownDevice = account.getFullJid().asBareJid().equals(owner);
        for (AbstractChat chat : MessageManager.getInstance().getChats(account)) {
            if (OmemoSessions.getInstance().isRequired(account, chat.getUser())
                    && (ownDevice || chat.getUser().getBareJid().equals(owner))) {
                chat.sendMessages();
            }
        }
    }
    private void show(Runnable action){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())action.run();});}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
