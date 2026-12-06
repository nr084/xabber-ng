package com.xabber.android.ui.activity;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import androidx.appcompat.app.AlertDialog;
import android.os.Bundle;
import android.os.PersistableBundle;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.widget.Toolbar;
import android.view.View;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.extension.bookmarks.BookmarksManager;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.intent.AccountIntentBuilder;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.service.UnifiedPushService;
import com.xabber.android.service.XmppPushRegistration;
import com.xabber.android.ui.adapter.ServerInfoAdapter;
import com.xabber.android.ui.color.BarPainter;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.roster.Roster;
import com.xabber.xmpp.smack.XMPPTCPConnection;
import org.jivesoftware.smackx.blocking.BlockingCommandManager;
import org.jivesoftware.smackx.csi.ClientStateIndicationManager;
import org.jivesoftware.smackx.disco.ServiceDiscoveryManager;
import org.jivesoftware.smackx.disco.packet.DiscoverInfo;
import org.jivesoftware.smackx.disco.packet.DiscoverItems;
import org.jivesoftware.smackx.mam.MamManager;
import org.jivesoftware.smackx.muc.MultiUserChatManager;
import org.jivesoftware.smackx.muclight.MultiUserChatLightManager;
import org.jivesoftware.smackx.pep.PepManager;
import org.jxmpp.jid.DomainBareJid;

import org.unifiedpush.android.connector.UnifiedPush;

import java.util.ArrayList;
import java.util.List;

public class ServerInfoActivity extends ManagedActivity {

    static final String LOG_TAG = ServerInfoActivity.class.getSimpleName();
    AccountItem accountItem;
    ServerInfoAdapter serverInfoAdapter;
    View progressBar;

    public static Intent createIntent(Context context, AccountJid account) {
        return new AccountIntentBuilder(context, ServerInfoActivity.class).setAccount(account).build();
    }

    private static AccountJid getAccount(Intent intent) {
        return AccountIntentBuilder.getAccount(intent);
    }


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        setContentView(R.layout.activity_server_info);

        final Intent intent = getIntent();

        AccountJid account = getAccount(intent);
        if (account == null) {
            finish();
            return;
        }

        accountItem = AccountManager.getInstance().getAccount(account);
        if (accountItem == null) {
            Application.getInstance().onError(R.string.NO_SUCH_ACCOUNT);
            finish();
            return;
        }

        Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar_default);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_left_white_24dp);
        toolbar.setNavigationOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        toolbar.setTitle(accountItem.getConnection().getXMPPServiceDomain());
        toolbar.getMenu().add(R.string.ng_push_settings).setOnMenuItemClickListener(item -> {
            showPushSettings();
            return true;
        });

        BarPainter barPainter = new BarPainter(this, toolbar);
        barPainter.updateWithAccountName(account);

        RecyclerView recyclerView = (RecyclerView) findViewById(R.id.server_info_recycler_view);

        serverInfoAdapter = new ServerInfoAdapter();


        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(serverInfoAdapter);


        progressBar = findViewById(R.id.server_info_progress_bar);

        requestServerInfo();
    }

    private int pushRegistrationStatus() {
        return switch (UnifiedPushService.getRegistrationState(this)) {
            case OFF -> R.string.ng_push_distributor_off;
            case WAITING -> R.string.ng_push_distributor_waiting;
            case AVAILABLE -> R.string.ng_push_distributor_available;
            case FAILED -> R.string.ng_push_distributor_failed;
            case DISTRIBUTOR_UNAVAILABLE -> R.string.ng_push_distributor_unavailable;
        };
    }

    private void showPushSettings() {
        List<String> distributors = UnifiedPush.getDistributors(this);
        String account = accountItem.getAccount().toString();
        boolean hasRoute = XmppPushRegistration.hasRoute(this, account);
        String endpoint = UnifiedPushService.getEndpoint(this);
        int guidance = distributors.isEmpty() ? R.string.ng_push_no_distributor : R.string.ng_push_gateway_required;
        if (hasRoute && !distributors.isEmpty()) {
            guidance = XmppPushRegistration.isCurrentRoute(this, account)
                    ? R.string.ng_push_gateway_added : R.string.ng_push_gateway_endpoint_changed;
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.ng_push_settings)
                .setMessage(getString(pushRegistrationStatus()) + "\n\n"
                        + getString(guidance));
        if (endpoint != null) {
            dialog.setNeutralButton(R.string.ng_push_copy_endpoint, (d, which) -> copyPushEndpoint());
        } else if (hasRoute && !distributors.isEmpty()) {
            dialog.setNeutralButton(R.string.ng_push_choose_distributor, (d, which) -> chooseDistributor(distributors));
        } else {
            dialog.setNeutralButton(android.R.string.cancel, null);
        }
        if (hasRoute) {
            dialog.setPositiveButton(R.string.ng_push_remove_gateway, (d, which) -> changePushRoute(null, null, null));
        } else if (UnifiedPushService.getRegistrationState(this) == UnifiedPushService.RegistrationState.AVAILABLE) {
            dialog.setPositiveButton(R.string.ng_push_configure_gateway, (d, which) -> showGatewaySettings());
        } else if (!distributors.isEmpty()) {
            dialog.setPositiveButton(R.string.ng_push_choose_distributor, (d, which) -> chooseDistributor(distributors));
        }
        if (!XmppPushRegistration.hasAnyRoute(this)
                && UnifiedPushService.getRegistrationState(this) != UnifiedPushService.RegistrationState.OFF) {
            dialog.setNegativeButton(R.string.ng_push_disable, (d, which) -> UnifiedPushService.unregister(this));
        }
        dialog.show();
    }

    private void chooseDistributor(List<String> distributors) {
        CharSequence[] labels = distributors.stream().map(this::distributorLabel).toArray(CharSequence[]::new);
        new AlertDialog.Builder(this).setTitle(R.string.ng_push_choose_distributor)
                .setItems(labels, (choice, index) -> {
                    if (!UnifiedPushService.register(this, distributors.get(index))) {
                        Application.getInstance().onError(R.string.ng_push_no_distributor);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void copyPushEndpoint() {
        String endpoint = UnifiedPushService.getEndpoint(this);
        if (endpoint == null) return;
        ClipData clip = ClipData.newPlainText(getString(R.string.ng_push_settings), endpoint);
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(extras);
        getSystemService(ClipboardManager.class).setPrimaryClip(clip);
    }

    private void showGatewaySettings() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);
        EditText service = addGatewayField(form, R.string.ng_push_gateway_jid, InputType.TYPE_CLASS_TEXT);
        EditText node = addGatewayField(form, R.string.ng_push_gateway_node, InputType.TYPE_CLASS_TEXT);
        EditText secret = addGatewayField(form, R.string.ng_push_gateway_secret,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle(R.string.ng_push_configure_gateway)
                .setView(form).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> changePushRoute(
                        service.getText().toString().trim(), node.getText().toString().trim(), secret.getText().toString()))
                .show();
    }

    private EditText addGatewayField(LinearLayout form, int hint, int inputType) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(inputType);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        form.addView(field);
        return field;
    }

    private void changePushRoute(String service, String node, String secret) {
        String account = accountItem.getAccount().toString();
        Context context = getApplicationContext();
        Application.getInstance().runInBackgroundUserRequest(() -> {
            XmppPushRegistration.Result result = service == null
                    ? XmppPushRegistration.disable(context, account, accountItem.getConnection())
                    : XmppPushRegistration.enable(context, account, accountItem.getConnection(), service, node, secret);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                int message = switch (result) {
                    case SUCCESS -> service == null ? R.string.ng_push_gateway_removed : R.string.ng_push_gateway_added;
                    case OFFLINE -> R.string.NOT_CONNECTED;
                    case UNSUPPORTED -> R.string.ng_push_gateway_unsupported;
                    case INVALID_SERVICE -> R.string.ng_push_gateway_invalid_jid;
                    case FAILED -> R.string.ng_push_gateway_failed;
                };
                new AlertDialog.Builder(this).setTitle(R.string.ng_push_settings).setMessage(message)
                        .setPositiveButton(android.R.string.ok, null).show();
            });
        });
    }

    private CharSequence distributorLabel(String packageName) {
        PackageManager packages = getPackageManager();
        try {
            return packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0));
        } catch (PackageManager.NameNotFoundException missing) {
            return packageName;
        }
    }

    private void requestServerInfo() {
        progressBar.setVisibility(View.VISIBLE);

        Application.getInstance().runInBackgroundUserRequest(new Runnable() {
            @Override
            public void run() {
                final ServiceDiscoveryManager serviceDiscoveryManager
                        = ServiceDiscoveryManager.getInstanceFor(accountItem.getConnection());

                final List<String> serverInfo = getServerInfo(serviceDiscoveryManager);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        progressBar.setVisibility(View.GONE);
                        serverInfoAdapter.setServerInfoList(serverInfo);
                    }
                });
            }
        });
    }

    String getCheckOrCross(boolean flag) {
        if (flag) {
            return getString(R.string.check_mark);
        } else {
            return getString(R.string.cross_mark);
        }
    }

    @NonNull
    List<String> getServerInfo(ServiceDiscoveryManager serviceDiscoveryManager) {
        final List<String> serverInfoList = new ArrayList<>();

        XMPPTCPConnection connection = accountItem.getConnection();

        if (!connection.isAuthenticated()) {
            serverInfoList.add(getString(R.string.NOT_CONNECTED));
            return serverInfoList;
        }

        try {
            boolean muc = !MultiUserChatManager.getInstanceFor(connection).getXMPPServiceDomains().isEmpty();
            boolean pep = PepManager.getInstanceFor(connection).isSupported();
            boolean blockingCommand = BlockingCommandManager.getInstanceFor(connection).isSupportedByServer();
            boolean sm = connection.isSmAvailable();
            boolean rosterVersioning = Roster.getInstanceFor(connection).isRosterVersioningSupported();
            boolean carbons = org.jivesoftware.smackx.carbons.CarbonManager.getInstanceFor(connection).isSupportedByServer();
            boolean mam = MamManager.getInstanceFor(connection).isSupported();
            boolean csi = ClientStateIndicationManager.isSupported(connection);
            boolean fileUpload = HttpFileUploadManager.getInstance().isFileUploadSupported(accountItem.getAccount());
            boolean mucLight = !MultiUserChatLightManager.getInstanceFor(connection).getLocalServices().isEmpty();
            boolean bookmarks = BookmarksManager.getInstance().isSupported(accountItem.getAccount());

            serverInfoList.add(getString(R.string.xep_0045_muc) + " " + getCheckOrCross(muc));
            serverInfoList.add(getString(R.string.xep_0163_pep) + " " + getCheckOrCross(pep));
            serverInfoList.add(getString(R.string.xep_0191_blocking) + " " + getCheckOrCross(blockingCommand));
            serverInfoList.add(getString(R.string.xep_0198_sm) + " " + getCheckOrCross(sm));
            serverInfoList.add(getString(R.string.xep_0237_roster_ver) + " " + getCheckOrCross(rosterVersioning));
            serverInfoList.add(getString(R.string.xep_0280_carbons) + " " + getCheckOrCross(carbons));
            serverInfoList.add(getString(R.string.xep_0313_mam) + " " + getCheckOrCross(mam));
            serverInfoList.add(getString(R.string.xep_0352_csi) + " " + getCheckOrCross(csi));
            serverInfoList.add(getString(R.string.xep_0363_file_upload) + " " + getCheckOrCross(fileUpload));
            serverInfoList.add(getString(R.string.xep_xxxx_muc_light) + " " + getCheckOrCross(mucLight));
            serverInfoList.add(getString(R.string.xep_0048_bookmarks) + " " + getCheckOrCross(bookmarks));
            serverInfoList.add("");
        } catch (InterruptedException | SmackException.NoResponseException
                | XMPPException.XMPPErrorException | SmackException.NotConnectedException e) {
            LogManager.exception(LOG_TAG, e);
        }

        try {
            boolean push = org.jivesoftware.smackx.push_notifications.PushNotificationsManager
                    .getInstanceFor(connection).isSupported();
            serverInfoList.add(getString(R.string.ng_push_server_support) + " " + getCheckOrCross(push));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (SmackException.NoResponseException | XMPPException.XMPPErrorException
                 | SmackException.NotConnectedException unavailable) {
            LogManager.exception(LOG_TAG, unavailable);
        }
        serverInfoList.add(getString(pushRegistrationStatus()));

        DomainBareJid xmppServiceDomain = connection.getXMPPServiceDomain();

        try {
            DiscoverInfo discoverInfo = serviceDiscoveryManager.discoverInfo(xmppServiceDomain);

            List<DiscoverInfo.Identity> identities = discoverInfo.getIdentities();

            if (!identities.isEmpty()) {
                serverInfoList.add(getString(R.string.identities));

                for (DiscoverInfo.Identity identity : identities) {
                    serverInfoList.add(identity.getCategory() + " " + identity.getType() + " " + identity.getName());
                }
                serverInfoList.add("");
            }

            if (!discoverInfo.getFeatures().isEmpty()) {
                serverInfoList.add(getString(R.string.features));

                for (DiscoverInfo.Feature feature : discoverInfo.getFeatures()) {
                    serverInfoList.add(feature.getVar());
                }
                serverInfoList.add("");
            }

            DiscoverItems items = serviceDiscoveryManager.discoverItems(xmppServiceDomain);

            if (!items.getItems().isEmpty()) {
                serverInfoList.add(getString(R.string.items));

                for (DiscoverItems.Item item : items.getItems()) {
                    serverInfoList.add(item.getEntityID().toString());
                }
            }

        } catch (InterruptedException | SmackException.NoResponseException
                | XMPPException.XMPPErrorException | SmackException.NotConnectedException e) {
            LogManager.exception(LOG_TAG, e);
        }

        if (serverInfoList.isEmpty()) {
            serverInfoList.add(getString(R.string.SERVER_INFO_ERROR));
        }

        return serverInfoList;
    }
}
