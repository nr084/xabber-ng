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
import androidx.cardview.widget.CardView;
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
    private SwitchCompat required; private TextView status; private LinearLayout devices;
    private boolean rendering;
    private boolean ownScreen;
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
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        Toolbar toolbar=new Toolbar(this);toolbar.setTitle(ownScreen ? R.string.omemo_my_devices : R.string.omemo_title);toolbar.setSubtitle(user.toString());
        toolbar.setNavigationIcon(R.drawable.ic_clear_white_24dp);toolbar.setNavigationContentDescription(R.string.omemo_close);
        toolbar.setNavigationOnClickListener(v->finish());root.addView(toolbar,new LinearLayout.LayoutParams(-1,dp(64)));
        ScrollView scroll=new ScrollView(this);LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),dp(12),dp(20),dp(24));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView intro=text(getString(ownScreen ? R.string.omemo_my_devices_explanation : R.string.omemo_explanation),16);content.addView(intro);
        required=new SwitchCompat(this);required.setText(R.string.omemo_required);required.setPadding(0,dp(18),0,dp(18));content.addView(required);
        rendering=true;required.setChecked(OmemoSessions.getInstance().isRequired(account,user));rendering=false;
        required.setOnCheckedChangeListener((button,enabled)->{if(rendering)return;if(enabled)savePolicy(true);else confirmDisable();});
        if (ownScreen) required.setVisibility(View.GONE);
        status=text(getString(R.string.omemo_loading),14);status.setPadding(0,dp(12),0,dp(12));content.addView(status);
        AppCompatButton refresh=new AppCompatButton(this);refresh.setAllCaps(false);refresh.setText(R.string.omemo_refresh);refresh.setOnClickListener(v->refresh());content.addView(refresh);
        devices=new LinearLayout(this);devices.setOrientation(LinearLayout.VERTICAL);content.addView(devices);
        setContentView(root);refresh();
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int sp){TextView view=new TextView(this);view.setText(value);view.setTextSize(sp);view.setPadding(0,dp(4),0,dp(4));return view;}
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
        status.setText(R.string.omemo_loading);
        devices.removeAllViews();
        worker.execute(()->{
            try {
                String ownFingerprint = OmemoSessions.getInstance().localModernFingerprint(account);
                long modernId = OmemoSessions.getInstance().localModernDeviceId(account);
                show(()->{
                    LinearLayout own = card();
                    own.addView(text(getString(R.string.omemo_modern_current_device, modernId),18));
                    own.addView(text(getString(R.string.omemo_compare_own),14));
                    fingerprint(own,ownFingerprint);
                    addShareButton(own, "OMEMO 2\n" + account.getFullJid().asBareJid() + "\n" + groupedFingerprint(ownFingerprint));
                });
            } catch(Exception e){show(()->devices.addView(text(getString(R.string.omemo_storage_error),14)));}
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
                show(() -> status.setText(R.string.omemo_legacy_refresh_error));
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
                devices.addView(text(getString(heading), 18));
                renderDevices(entries);
                if (entries.isEmpty()) {
                    devices.addView(text(getString(own ? R.string.omemo_no_own_devices : R.string.omemo_no_devices), 14));
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            show(() -> {
                devices.addView(text(getString(heading), 18));
                devices.addView(text(getString(R.string.omemo_refresh_error), 14));
            });
        }
    }
    private void render(OmemoSessions.Snapshot snapshot){
        status.setText(getString(R.string.omemo_device_count,snapshot.devices.size()));
        LinearLayout own=card();own.addView(text(getString(R.string.omemo_own_device,snapshot.deviceId),18));fingerprint(own,snapshot.fingerprint);
        own.addView(text(getString(R.string.omemo_compare_own),14));
        String contact = legacyContactUri(account.getFullJid().asBareJid().toString(), snapshot.deviceId, snapshot.fingerprint);
        if (contact != null) addShareButton(own, contact);
        var ownEntries = new java.util.ArrayList<OmemoSessions.Device>();
        var peerEntries = new java.util.ArrayList<OmemoSessions.Device>();
        for (var device : snapshot.devices) {
            (account.getFullJid().asBareJid().equals(device.address.getJid()) ? ownEntries : peerEntries).add(device);
        }
        devices.addView(text(getString(R.string.omemo_legacy_own_devices), 18));
        renderDevices(ownEntries);
        if (ownEntries.isEmpty()) devices.addView(text(getString(R.string.omemo_no_own_devices), 14));
        if (!ownScreen) {
            devices.addView(text(getString(R.string.omemo_legacy_contact_devices), 18));
            renderDevices(peerEntries);
            if (peerEntries.isEmpty()) devices.addView(text(getString(R.string.omemo_no_devices), 14));
        }
    }
    private void renderDevices(java.util.List<OmemoSessions.Device> entries){
        for(OmemoSessions.Device device:entries){
            LinearLayout body=card();body.addView(text(device.address.getJid().toString()+" · "+device.address.getDeviceId(),18));
            int state=device.trust==TrustState.trusted?R.string.omemo_trusted:device.trust==TrustState.untrusted?R.string.omemo_blocked:R.string.omemo_undecided;
            body.addView(text(getString(state),14));
            if(device.changed)body.addView(text(getString(R.string.omemo_identity_changed),14));
            fingerprint(body,device.fingerprint.toString());
            AppCompatButton action=new AppCompatButton(this);action.setAllCaps(false);boolean verified=device.trust==TrustState.trusted;
            action.setText(verified?R.string.omemo_remove_trust:R.string.omemo_verify);
                        action.setOnClickListener(v->confirmTrust(device,!verified));body.addView(action);
            if (ownScreen && account.getFullJid().asBareJid().equals(device.address.getJid())) {
                AppCompatButton remove = new AppCompatButton(this);
                remove.setAllCaps(false);
                remove.setText(R.string.omemo_unpublish_device);
                remove.setOnClickListener(v -> confirmUnpublish(device));
                body.addView(remove);
            }
        }
    }
    private LinearLayout card(){
        CardView card=new CardView(this);card.setRadius(dp(16));card.setCardElevation(dp(1));
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,-2);layout.setMargins(0,dp(16),0,0);devices.addView(card,layout);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(18),dp(14),dp(18),dp(14));card.addView(content);return content;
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
        AppCompatButton share = new AppCompatButton(this);
        share.setAllCaps(false);
        share.setText(R.string.omemo_share_contact);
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
