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
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;
import androidx.appcompat.widget.AppCompatButton;
import com.google.android.material.tabs.TabLayout;
import com.xabber.android.R;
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
    private static final String ACCOUNT="account", USER="user";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private AccountJid account; private UserJid user;
    private SwitchCompat required;
    private TextView status;
    private LinearLayout modernDevices;
    private LinearLayout legacyDevices;
    private TabLayout protocolTabs;
    private boolean rendering;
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
        protocolTabs.addTab(protocolTabs.newTab().setText(R.string.ng_composer_modern));
        protocolTabs.addTab(protocolTabs.newTab().setText(R.string.ng_composer_legacy));
        root.addView(protocolTabs, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout overview = card(content);
        overview.addView(text(getString(ownScreen ? R.string.omemo_my_devices_explanation : R.string.omemo_explanation), 14));
        required = new SwitchCompat(this);
        required.setText(R.string.omemo_required);
        required.setMinHeight(dp(48));
        overview.addView(required);
        resetPolicy();
        required.setOnCheckedChangeListener((button, enabled) -> {
            if (rendering) return;
            if (enabled) savePolicy(true);
            else confirmDisable();
        });
        if (ownScreen) required.setVisibility(View.GONE);
        status = text(getString(R.string.omemo_loading), 14);
        overview.addView(status);
        refreshButton = button(R.string.omemo_refresh);
        refreshButton.setOnClickListener(v -> refresh());
        overview.addView(refreshButton);
        modernDevices = new LinearLayout(this);
        modernDevices.setOrientation(LinearLayout.VERTICAL);
        content.addView(modernDevices);
        legacyDevices = new LinearLayout(this);
        legacyDevices.setOrientation(LinearLayout.VERTICAL);
        content.addView(legacyDevices);
        protocolTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                showProtocol(tab.getPosition());
                scroll.scrollTo(0, 0);
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });
        int initialTab = state == null ? 0 : state.getInt("omemoProtocolTab");
        protocolTabs.selectTab(protocolTabs.getTabAt(initialTab));
        showProtocol(initialTab);
        setContentView(root);
        refresh();
    }

    private void showProtocol(int tab) {
        modernDevices.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        legacyDevices.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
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

    private void confirmDisable(){
        new AlertDialog.Builder(this).setTitle(R.string.omemo_disable_title).setMessage(R.string.omemo_disable_warning)
                .setPositiveButton(R.string.omemo_disable,(d,w)->savePolicy(false)).setNegativeButton(android.R.string.cancel,(d,w)->resetPolicy())
                .setOnCancelListener(d->resetPolicy()).show();
    }
    private void resetPolicy(){rendering=true;required.setChecked(OmemoSessions.getInstance().isRequired(account,user));rendering=false;}
    private void savePolicy(boolean enabled){
        required.setEnabled(false);
        if(enabled)OmemoSessions.getInstance().beginRequire(account,user);
        worker.execute(()->{
            boolean saved;try{OmemoSessions.getInstance().setRequired(account,user,enabled);saved=true;}catch(Exception e){saved=false;}
            final boolean ok=saved;show(()->{required.setEnabled(true);resetPolicy();if(!ok)status.setText(R.string.omemo_storage_error);else if(enabled)retryCurrentChat();});
        });
    }
    private void refresh(){
        if (!refreshButton.isEnabled()) return;
        refreshButton.setEnabled(false);
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.omemo_loading);
        modernDevices.removeAllViews();
        legacyDevices.removeAllViews();
        worker.execute(()->{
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
                OmemoSessions.Snapshot snapshot = OmemoSessions.getInstance().devices(account, user);
                show(() -> render(snapshot));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception | LinkageError e) {
                android.util.Log.w("OmemoDevices", "Legacy device refresh failed: " + e.getClass().getName());
                show(() -> {
                    status.setVisibility(View.GONE);
                    legacyDevices.addView(text(getString(R.string.omemo_legacy_refresh_error), 14));
                });
            } finally {
                show(() -> refreshButton.setEnabled(true));
            }
        });
    }

    private void loadModernDevices(boolean own) {
        int heading = own ? R.string.omemo_modern_own_devices : R.string.omemo_modern_contact_devices;
        try {
            OmemoSessions sessions = OmemoSessions.getInstance();
            java.util.List<OmemoSessions.Device> entries = own
                    ? sessions.modernOwnDevices(account) : sessions.modernDevices(account, user);
            show(() -> {
                sectionTitle(modernDevices, heading, entries.size());
                renderDevices(modernDevices, entries);
                if (entries.isEmpty()) {
                    modernDevices.addView(text(getString(own ? R.string.omemo_no_own_devices : R.string.omemo_no_devices), 14));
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
        status.setVisibility(View.GONE);
        LinearLayout own=card(legacyDevices);own.addView(text(getString(R.string.omemo_legacy_current_device, snapshot.deviceId), 18));fingerprint(own,snapshot.fingerprint);
        own.addView(text(getString(R.string.omemo_compare_own),14));
        String contact = legacyContactUri(account.getFullJid().asBareJid().toString(), snapshot.deviceId, snapshot.fingerprint);
        if (contact != null) addShareButton(own, contact);
        var ownEntries = new java.util.ArrayList<OmemoSessions.Device>();
        var peerEntries = new java.util.ArrayList<OmemoSessions.Device>();
        for (var device : snapshot.devices) {
            (account.getFullJid().asBareJid().equals(device.address.getJid()) ? ownEntries : peerEntries).add(device);
        }
        sectionTitle(legacyDevices, R.string.omemo_legacy_own_devices, ownEntries.size());
        renderDevices(legacyDevices, ownEntries);
        if (ownEntries.isEmpty()) legacyDevices.addView(text(getString(R.string.omemo_no_own_devices), 14));
        if (!ownScreen) {
            sectionTitle(legacyDevices, R.string.omemo_legacy_contact_devices, peerEntries.size());
            renderDevices(legacyDevices, peerEntries);
            if (peerEntries.isEmpty()) legacyDevices.addView(text(getString(R.string.omemo_no_devices), 14));
        }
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
                AppCompatButton remove = button(R.string.omemo_unpublish_device);
                remove.setOnClickListener(v -> confirmUnpublish(device));
                body.addView(remove);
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
    private void confirmUnpublish(OmemoSessions.Device device) {
        new AlertDialog.Builder(this).setTitle(R.string.omemo_unpublish_device)
                .setMessage(getString(R.string.omemo_unpublish_explanation, device.address.getDeviceId()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, button) -> {
                    status.setVisibility(View.VISIBLE);
        status.setText(R.string.omemo_loading);
                    worker.execute(() -> {
                        try {
                            OmemoSessions.getInstance().removeOwnDevice(account, device);
                            show(this::refresh);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                        } catch (Exception failure) {
                            show(() -> status.setText(R.string.omemo_unpublish_error));
                        }
                    });
                }).show();
    }

    private void confirmTrust(OmemoSessions.Device device,boolean trust){
        String warning=getString(trust?R.string.omemo_verify_warning:R.string.omemo_remove_warning)+"\n\n"+device.address+"\n\n"+groupedFingerprint(device.fingerprint.toString());
        new AlertDialog.Builder(this).setTitle(trust?R.string.omemo_verify:R.string.omemo_remove_trust).setMessage(warning)
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(trust?R.string.omemo_verified:R.string.omemo_remove_trust,(d,w)->{
                    status.setVisibility(View.VISIBLE);
        status.setText(R.string.omemo_loading);
                    worker.execute(()->{
                        try {
                            OmemoSessions.getInstance().setTrust(account, device, trust);
                            if (trust) retryMessages(device);
                            show(this::refresh);
                        }
                        catch(Exception e){show(()->status.setText(R.string.omemo_trust_error));}
                    });
                }).show();
    }
    private void retryCurrentChat() {
        AbstractChat chat = MessageManager.getInstance().getChat(account, user);
        if (chat != null) chat.sendMessages();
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
