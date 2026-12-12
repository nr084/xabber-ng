/**
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 *
 * This file is part of Xabber project; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License, Version 3.
 *
 * Xabber is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License,
 * along with this program. If not, see http://www.gnu.org/licenses/.
 */
package com.xabber.android.data.roster;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.text.TextUtils;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.account.listeners.OnAccountDisabledListener;
import com.xabber.android.data.account.listeners.OnAccountEnabledListener;
import com.xabber.android.data.connection.ConnectionItem;
import com.xabber.android.data.connection.StanzaSender;
import com.xabber.android.data.connection.listeners.OnDisconnectListener;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.database.realm.ContactGroup;
import com.xabber.android.data.database.realm.ContactRealm;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.NestedMap;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.iqlast.LastActivityInteractor;
import com.xabber.android.data.extension.muc.MUCManager;
import com.xabber.android.data.extension.muc.RoomChat;
import com.xabber.android.data.extension.muc.RoomContact;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.AbstractChat;
import com.xabber.android.data.message.ChatContact;
import com.xabber.android.data.message.MessageManager;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.Presence;
import org.jivesoftware.smack.roster.Roster;
import org.jivesoftware.smack.roster.RosterEntry;
import org.jivesoftware.smack.roster.packet.RosterPacket;
import org.jxmpp.jid.BareJid;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.Jid;
import org.jxmpp.stringprep.XmppStringprepException;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Manage contact list (roster).
 *
 * @author alexander.ivanov
 */
public class RosterManager implements OnDisconnectListener, OnAccountEnabledListener,
        OnAccountDisabledListener {

    private static final String LOG_TAG = RosterManager.class.getSimpleName();

    private static RosterManager instance;

    private NestedMap<RosterContact> rosterContacts;

    private final NestedMap<WeakReference<AbstractContact>> contactsCache;

    private RosterManager() {
        rosterContacts = new NestedMap<>();
        contactsCache = new NestedMap<>();
    }

    public static RosterManager getInstance() {
        if (instance == null) {
            instance = new RosterManager();
        }

        return instance;
    }

    public void onPreInitialize() {
        List<ContactRealm> contacts = RosterCacheManager.loadContacts();
        for (ContactRealm contactRealm : contacts) {
            try {
                AccountJid account = AccountJid.from(contactRealm.getAccount() + "/" + contactRealm.getAccountResource());
                UserJid userJid = UserJid.from(contactRealm.getUser());
                RosterContact contact = RosterContact.getRosterContact(account, userJid, contactRealm.getName());

                for (ContactGroup group : contactRealm.getGroups()) {
                    contact.addGroupReference(new RosterGroupReference(new RosterGroup(account, group.getGroupName())));
                }

                rosterContacts.put(contact.getAccount().toString(),
                        contact.getUser().getBareJid().toString(), contact);

                MessageItem lastMessage = contactRealm.getLastMessage();
                if (lastMessage != null) {
                    MessageManager.getInstance().getOrCreateChat(contact.getAccount(), contact.getUser(), lastMessage);
                } else MessageManager.getInstance().getOrCreateChat(contact.getAccount(), contact.getUser());

            } catch (UserJid.UserJidCreateException e) {
                e.printStackTrace();
            } catch (XmppStringprepException e) {
                e.printStackTrace();
            }
        }
        onContactsChanged(Collections.<RosterContact>emptyList());
    }

    @Nullable
    private Roster getRoster(AccountJid account) {
        final AccountItem accountItem = AccountManager.getInstance().getAccount(account);

        if (accountItem == null) {
            return null;
        }

        return Roster.getInstanceFor(accountItem.getConnection());
    }

    @Nullable
    public Presence getPresence(AccountJid account, UserJid user) {
        final Roster roster = getRoster(account);
        if (roster == null) {
            return null;
        } else {
            return roster.getPresence(user.getJid().asBareJid());
        }
    }

    public List<Presence> getPresences(AccountJid account, Jid user) {
        final Roster roster = getRoster(account);
        if (roster == null) {
            return new ArrayList<>();
        } else {
            return roster.getAvailablePresences(user.asBareJid());
        }
    }

    public boolean isSubscribed(AccountJid account, UserJid user) {
        final Roster roster = getRoster(account);
        if (roster == null) {
            return false;
        } else {
            return roster.iAmSubscribedTo(user.getJid());
        }
    }

    public boolean isSubscriptionPending(AccountJid account, UserJid user) {
        Roster roster = getRoster(account);
        RosterEntry entry = roster == null ? null : roster.getEntry(user.getJid().asBareJid());
        return entry != null && entry.isSubscriptionPending();
    }

    public Collection<RosterContact> getAccountRosterContacts(final AccountJid accountJid) {
        List<RosterContact> contactsCopy = new ArrayList<>(rosterContacts.getNested(accountJid.toString()).values());
        return Collections.unmodifiableCollection(contactsCopy);
    }

    public Collection<RosterContact> getAllContacts() {
        List<RosterContact> contactsCopy = new ArrayList<>();
        for (Iterator<String> it = rosterContacts.keySet().iterator(); it.hasNext(); ) {
            String key = it.next();
            contactsCopy.addAll(rosterContacts.getNested(key).values());
        }
        return Collections.unmodifiableCollection(contactsCopy);
    }

    void restoreMissingContacts(AccountJid account, Roster loadedRoster) {
        if (getRoster(account) != loadedRoster) return;
        Collection<Jid> missing = new ArrayList<>();
        for (RosterEntry entry : loadedRoster.getEntries()) {
            if (!rosterContacts.getNested(account.toString()).containsKey(entry.getJid().toString())) {
                missing.add(entry.getJid());
            }
        }
        if (!missing.isEmpty()) onContactsAdded(account, missing);
    }

    void onContactsAdded(final AccountJid account, Collection<Jid> addresses) {
        final Roster roster = RosterManager.getInstance().getRoster(account);
        if (roster == null) return;
        final Collection<RosterContact> newContacts = new ArrayList<>(addresses.size());
        for (Jid jid : addresses) {
            RosterEntry entry = roster.getEntry(jid.asBareJid());
            if (entry == null) continue;
            try {
                RosterContact contact = convertRosterEntryToRosterContact(account, roster, entry);
                rosterContacts.put(account.toString(),
                        contact.getUser().getBareJid().toString(), contact);
                newContacts.add(contact);

                LastActivityInteractor.getInstance().requestLastActivityAsync(account, UserJid.from(jid));
            } catch (UserJid.UserJidCreateException e) {
                LogManager.exception(LOG_TAG, e);
            }
        }

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                RosterCacheManager.saveContacts(newContacts);
            }
        });
        onContactsChanged(newContacts);
    }

    void onContactsUpdated(AccountJid account, Collection<Jid> addresses) {
        onContactsAdded(account, addresses);
    }

    void onContactsDeleted(AccountJid account, Collection<Jid> addresses) {
        final Collection<RosterContact> removedContacts = new ArrayList<>(addresses.size());

        for (Jid jid : addresses) {
            RosterContact contact = rosterContacts.remove(account.toString(), jid.asBareJid().toString());
            if (contact != null) {
                removedContacts.add(contact);
            }
        }
        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                RosterCacheManager.removeContact(removedContacts);
            }
        });

        onContactsChanged(removedContacts);
    }

    @NonNull
    private RosterContact convertRosterEntryToRosterContact(AccountJid account, Roster roster, RosterEntry rosterEntry) throws UserJid.UserJidCreateException {
        final RosterContact contact = RosterContact
                .getRosterContact(account, UserJid.from(rosterEntry.getJid()), rosterEntry.getName());

        final Collection<org.jivesoftware.smack.roster.RosterGroup> groups = roster.getGroups();

        contact.clearGroupReferences();
        for (org.jivesoftware.smack.roster.RosterGroup group : groups) {
            if (group.contains(rosterEntry)) {
                contact.addGroupReference(new RosterGroupReference(new RosterGroup(account, group.getName())));
            }
        }
        contact.setEnabled(true);
        contact.setConnected(true);


        return contact;
    }

    public AbstractContact getAbstractContact(@NonNull AccountJid accountJid, @NonNull UserJid userJid) {
        WeakReference<AbstractContact> contactWeakReference = contactsCache.get(accountJid.toString(), userJid.toString());
        if (contactWeakReference != null && contactWeakReference.get() != null) {
            return contactWeakReference.get();
        }

        AbstractContact newContact = new AbstractContact(accountJid, userJid);
        contactsCache.put(accountJid.toString(), userJid.toString(), new WeakReference<>(newContact));
        return newContact;
    }

    @Nullable
    public RosterContact getRosterContact(AccountJid accountJid, BareJid bareJid) {
        return rosterContacts.get(accountJid.toString(), bareJid.toString());
    }

    @Nullable
    public RosterContact getRosterContact(AccountJid accountJid, UserJid userJid) {
        return getRosterContact(accountJid, userJid.getBareJid());
    }

    /**
     * Gets {@link RoomContact}, {@link RosterContact}, {@link ChatContact} or
     * creates new {@link ChatContact}.
     *
     * @param account
     * @param user
     * @return
     */
    public AbstractContact getBestContact(AccountJid account, UserJid user) {
        AbstractChat abstractChat = MessageManager.getInstance().getChat(account, user);
        if (abstractChat != null && abstractChat instanceof RoomChat) {
            return new RoomContact((RoomChat) abstractChat);
        }
        RosterContact rosterContact = getRosterContact(account, user);
        if (rosterContact != null) {
            return rosterContact;
        }
        if (abstractChat != null) {
            return new ChatContact(abstractChat);
        }
        return new ChatContact(account, user);
    }

    /**
     * @param account
     * @return List of groups in specified account.
     */
    public Collection<String> getGroups(AccountJid account) {
        final Roster roster = getRoster(account);

        Collection<String> returnGroups = new ArrayList<>();

        if (roster == null) {
            return returnGroups;
        }

        final Collection<org.jivesoftware.smack.roster.RosterGroup> groups = roster.getGroups();

        for (org.jivesoftware.smack.roster.RosterGroup rosterGroup : groups) {
            returnGroups.add(rosterGroup.getName());
        }

        return returnGroups;
    }

    /**
     * @return Contact's name.
     */
    public String getName(AccountJid account, UserJid user) {
        RosterContact contact = getRosterContact(account, user);
        if (contact == null) {
            return user.toString();
        }
        return contact.getName();
    }

    /**
     * @return Contact's name or BareJid if that contacts not exist.
     */
    public String getNameOrBareJid(AccountJid account, UserJid user) {
        RosterContact contact = getRosterContact(account, user);
        if (contact == null) {
            return user.getBareJid().toString();
        }
        return contact.getName();
    }

    /**
     * @return Contact's groups.
     */
    public Collection<String> getGroups(AccountJid account, UserJid user) {
        RosterContact contact = getRosterContact(account, user);
        if (contact == null) {
            return Collections.emptyList();
        }
        return contact.getGroupNames();
    }

    /**
     * Requests to create new contact.
     *
     * @param account
     * @param user
     * @param name
     * @param groups
     * @throws NetworkException
     */
    public void createContact(AccountJid account, UserJid user, String name,
                              Collection<String> groups)
            throws SmackException.NotLoggedInException, XMPPException.XMPPErrorException,
            SmackException.NotConnectedException, InterruptedException, SmackException.NoResponseException {
        final Roster roster = getRoster(account);

        if (roster == null) {
            throw new SmackException.NotLoggedInException();
        }

        if (user.getBareJid() != null) {
            roster.createItem(user.getBareJid(), name, groups.toArray(new String[groups.size()]));
        }
    }

    void ensureContact(AccountJid account, UserJid user) throws NetworkException {
        Roster roster = getRoster(account);
        if (roster == null || !roster.isLoaded()) {
            throw new NetworkException(R.string.NOT_CONNECTED);
        }
        if (roster.getEntry(user.getBareJid()) != null) {
            return;
        }
        try {
            createContact(account, user, null, Collections.emptyList());
        } catch (SmackException.NotLoggedInException | SmackException.NotConnectedException failure) {
            throw new NetworkException(R.string.NOT_CONNECTED, failure);
        } catch (XMPPException.XMPPErrorException failure) {
            throw new NetworkException(R.string.XMPP_EXCEPTION, failure);
        } catch (SmackException.NoResponseException failure) {
            throw new NetworkException(R.string.CONNECTION_FAILED, failure);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new NetworkException(R.string.CONNECTION_FAILED, failure);
        }
    }
    /**
     * Requests contact removing.
     *
     */
    public void removeContact(AccountJid account, UserJid requestedUser, Runnable onRemoved) {
        UserJid user = requestedUser.getBareUserJid();
        final Roster roster = getRoster(account);
        var bare = user.getBareJid();
        Application.getInstance().runInBackgroundUserRequest(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean rosterLoaded = roster != null && roster.isLoaded();
                    RosterEntry entry = rosterLoaded ? roster.getEntry(bare) : null;
                    if (!rosterLoaded && (getRosterContact(account, user) != null
                            || MUCManager.getInstance().hasRoom(account, user))) {
                        Application.getInstance().onError(R.string.NOT_CONNECTED);
                        return;
                    }
                    var presence = PresenceManager.getInstance();
                    if (entry != null) {
                        presence.cancelPendingForContactRemoval(account, user, true);
                        roster.removeEntry(entry);
                    } else {
                        var item = AccountManager.getInstance().getAccount(account);
                        if (item != null && item.getConnection().isAuthenticated()) {
                            try {
                                presence.cancelPendingForContactRemoval(account, user, false);
                            } catch (NetworkException failure) {
                                LogManager.exception(this, failure);
                            }
                        }
                    }
                    try {
                        com.xabber.android.data.extension.omemo.OmemoSessions.getInstance()
                                .clearChatRequirement(account, user);
                    } catch (com.xabber.android.data.security.StorageSecurityException failure) {
                        LogManager.exception(this, failure);
                        Application.getInstance().onError(R.string.CONNECTION_FAILED);
                    }
                    Application.getInstance().runOnUiThread(() -> {
                        contactAliases().edit().remove(aliasKey(account, user)).apply();
                        MessageManager.getInstance().deleteContactData(account, user.getBareUserJid());
                        presence.clearSubscriptionsForRemovedContact(account, user);
                        if (entry == null) onContactsDeleted(account, java.util.Collections.singletonList(bare));
                        onRemoved.run();
                    });
                } catch (NetworkException error) {
                    Application.getInstance().onError(error);
                } catch (SmackException.NotLoggedInException | SmackException.NotConnectedException e) {
                    Application.getInstance().onError(R.string.NOT_CONNECTED);
                } catch (SmackException.NoResponseException e) {
                    Application.getInstance().onError(R.string.CONNECTION_FAILED);
                } catch (XMPPException.XMPPErrorException e) {
                    Application.getInstance().onError(R.string.XMPP_EXCEPTION);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
    }

    public void setGroups(AccountJid account, UserJid user, Collection<String> groups) throws NetworkException {
        final Roster roster = getRoster(account);

        if (roster == null) {
            return;
        }

        final RosterEntry entry = roster.getEntry(user.getJid().asBareJid());

        if (entry == null) {
            return;
        }

        RosterPacket packet = new RosterPacket();
        packet.setType(IQ.Type.set);
        RosterPacket.Item item = new RosterPacket.Item(user.getBareJid(), entry.getName());
        for (String group : groups) {
            item.addGroupName(group);
        }
        packet.addRosterItem(item);

        StanzaSender.sendStanza(account, packet);
    }

    public void setName(AccountJid account, UserJid user, final String name) {
        String alias = name.trim();
        android.content.SharedPreferences.Editor aliases = contactAliases().edit();
        String key = aliasKey(account, user);
        if (alias.isEmpty()) aliases.remove(key);
        else aliases.putString(key, alias);
        aliases.apply();
        onContactChanged(account, user);

        final Roster roster = getRoster(account);

        if (roster == null) {
            return;
        }

        final RosterEntry entry = roster.getEntry(user.getJid().asBareJid());

        if (entry == null) {
            return;
        }

        try {
            entry.setName(alias);
        } catch (SmackException.NotConnectedException e) {
            Application.getInstance().onError(R.string.NOT_CONNECTED);
        } catch (SmackException.NoResponseException e) {
            Application.getInstance().onError(R.string.CONNECTION_FAILED);
        } catch (XMPPException.XMPPErrorException e) {
            Application.getInstance().onError(R.string.XMPP_EXCEPTION);
        } catch (InterruptedException e) {
            LogManager.exception(LOG_TAG, e);
        }
    }

    static String getLocalAlias(AccountJid account, UserJid user) {
        return contactAliases().getString(aliasKey(account, user), null);
    }

    private static android.content.SharedPreferences contactAliases() {
        return Application.getInstance().getSharedPreferences("contact_aliases", android.content.Context.MODE_PRIVATE);
    }

    private static String aliasKey(AccountJid account, UserJid user) {
        return account.getFullJid().asBareJid() + "\n" + user.getBareJid();
    }

    /**
     * Requests to remove group from all contacts in account.
     */
    public void removeGroup(AccountJid account, String groupName)
            throws NetworkException {
        final Roster roster = getRoster(account);
        if (roster == null) {
            return;
        }

        final org.jivesoftware.smack.roster.RosterGroup group = roster.getGroup(groupName);
        if (group == null) {
            return;
        }


        Application.getInstance().runInBackgroundUserRequest(new Runnable() {
            @Override
            public void run() {
                for (RosterEntry entry : group.getEntries()) {
                    try {
                        group.removeEntry(entry);
                    } catch (SmackException.NoResponseException e) {
                        Application.getInstance().onError(R.string.CONNECTION_FAILED);
                    } catch (SmackException.NotConnectedException e) {
                        Application.getInstance().onError(R.string.NOT_CONNECTED);
                    } catch (XMPPException.XMPPErrorException e) {
                        Application.getInstance().onError(R.string.XMPP_EXCEPTION);
                    } catch (InterruptedException e) {
                        LogManager.exception(LOG_TAG, e);
                    }
                }

            }
        });
    }

    /**
     * Requests to remove group from all contacts in all accounts.
     *
     */
    public void removeGroup(String group) throws NetworkException {
        for (AccountJid account : AccountManager.getInstance().getEnabledAccounts()) {
            removeGroup(account, group);
        }
    }

    /**
     * Requests to rename group.
     *
     * @param account
     * @param oldGroup can be <code>null</code> for "no group".
     */
    public void renameGroup(AccountJid account, String oldGroup, final String newGroup) {
        if (newGroup.equals(oldGroup)) {
            return;
        }

        final Roster roster = getRoster(account);
        if (roster == null) {
            return;
        }

        if (TextUtils.isEmpty(oldGroup)) {
            Application.getInstance().runInBackgroundUserRequest(new Runnable() {
                @Override
                public void run() {
                    createGroupForUnfiledEntries(newGroup, roster);
                }
            });
            return;
        }

        final org.jivesoftware.smack.roster.RosterGroup group = roster.getGroup(oldGroup);
        if (group == null) {
            return;
        }

        Application.getInstance().runInBackgroundUserRequest(new Runnable() {
            @Override
            public void run() {
                try {
                    group.setName(newGroup);
                } catch (SmackException.NoResponseException e) {
                    Application.getInstance().onError(R.string.CONNECTION_FAILED);
                } catch (SmackException.NotConnectedException e) {
                    Application.getInstance().onError(R.string.NOT_CONNECTED);
                } catch (XMPPException.XMPPErrorException e) {
                    Application.getInstance().onError(R.string.XMPP_EXCEPTION);
                } catch (InterruptedException e) {
                    LogManager.exception(LOG_TAG, e);
                }
            }
        });

    }

    private void createGroupForUnfiledEntries(String newGroup, Roster roster) {
        final Set<RosterEntry> unfiledEntries = roster.getUnfiledEntries();

        final org.jivesoftware.smack.roster.RosterGroup group = roster.createGroup(newGroup);

        try {
            for (RosterEntry entry : unfiledEntries) {
                group.addEntry(entry);
            }
        } catch (SmackException.NoResponseException e) {
            Application.getInstance().onError(R.string.CONNECTION_FAILED);
        } catch (SmackException.NotConnectedException e) {
            Application.getInstance().onError(R.string.NOT_CONNECTED);
        } catch (XMPPException.XMPPErrorException e) {
            Application.getInstance().onError(R.string.XMPP_EXCEPTION);
        } catch (InterruptedException e) {
            LogManager.exception(LOG_TAG, e);
        }
    }

    /**
     * Requests to rename group from all accounts.
     *
     * @param oldGroup can be <code>null</code> for "no group".
     */
    public void renameGroup(String oldGroup, String newGroup) {
        for (AccountJid account : AccountManager.getInstance().getEnabledAccounts()) {
            renameGroup(account, oldGroup, newGroup);
        }
    }

    /**
     * @param account
     * @return Whether roster for specified account has been received.
     */
    public boolean isRosterReceived(AccountJid account) {
        final Roster roster = getRoster(account);
        return roster != null && roster.isLoaded();
    }

    @Override
    public void onDisconnect(ConnectionItem connection) {
        if (!(connection instanceof AccountItem)) {
            return;
        }

        Collection<RosterContact> accountContacts
                = rosterContacts.getNested(connection.getAccount().toString()).values();

        for (RosterContact contact : accountContacts) {
            contact.setConnected(false);
        }
    }

    @Override
    public void onAccountEnabled(AccountItem accountItem) {
        setEnabled(accountItem.getAccount(), true);
    }

    @Override
    public void onAccountDisabled(AccountItem accountItem) {
        setEnabled(accountItem.getAccount(), false);
    }

    /**
     * Sets whether contacts in accounts are enabled.
     */
    private void setEnabled(AccountJid account, boolean enabled) {
        Collection<RosterContact> accountContacts
                = rosterContacts.getNested(account.toString()).values();

        for (RosterContact contact : accountContacts) {
            contact.setEnabled(enabled);
        }
    }

    /**
     * Notifies registered {@link OnContactChangedListener}.
     *
     * @param entities
     */
    public static void onContactsChanged(final Collection<RosterContact> entities) {
        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                for (OnContactChangedListener onContactChangedListener : Application
                        .getInstance().getUIListeners(OnContactChangedListener.class)) {
                    onContactChangedListener.onContactsChanged(entities);
                }
            }
        });
    }

    /**
     * Notifies registered {@link OnContactChangedListener}.
     */
    public static void onContactChanged(AccountJid account, UserJid bareAddress) {
        final Collection<RosterContact> entities = new ArrayList<>();
        RosterContact rosterContact = getInstance().getRosterContact(account, bareAddress);
        if (rosterContact != null) {
            entities.add(rosterContact);
        }
        onContactsChanged(entities);
    }

    /**
     * Notifies registered {@link OnChatStateListener}.
     */
    public static void onChatStateChanged(AccountJid account, UserJid bareAddress) {
        final Collection<RosterContact> entities = new ArrayList<>();
        RosterContact rosterContact = getInstance().getRosterContact(account, bareAddress);
        if (rosterContact != null) {
            entities.add(rosterContact);
        }

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                for (OnChatStateListener onChatStateListener : Application
                        .getInstance().getUIListeners(OnChatStateListener.class)) {
                    onChatStateListener.onChatStateChanged(entities);
                }
            }
        });
    }

    public static String getDisplayAuthorName(MessageItem messageItem) {
        AccountJid account = messageItem.getAccount();
        UserJid origin = null;
        try {
            origin = UserJid.from(messageItem.getOriginalFrom());
        } catch (UserJid.UserJidCreateException missingOrigin) {
            // Locally created attachments and some archived messages have no original sender JID.
        }

        if (origin != null) {
            EntityBareJid room = origin.getBareJid().asEntityBareJidIfPossible();
            if (room != null && origin.getJid().hasResource()
                    && MUCManager.getInstance().getRoomChat(account, room) != null) {
                return origin.getJid().getResourceOrEmpty().toString();
            }
            if (!account.getFullJid().asBareJid().equals(origin.getBareJid())) {
                return displayContactName(account, origin);
            }
        } else {
            UserJid peer = messageItem.getUser();
            EntityBareJid room = peer.getBareJid().asEntityBareJidIfPossible();
            if (room != null && MUCManager.getInstance().getRoomChat(account, room) != null) {
                String resource = messageItem.getResource().toString();
                if (!resource.isBlank()) return resource;
                return Application.getInstance().getString(R.string.ng_unknown_message_author);
            }
            if (messageItem.isIncoming()) return displayContactName(account, peer);
        }

        String name = AccountManager.getInstance().getNickName(account);
        return name == null || name.isBlank() ? account.getFullJid().asBareJid().toString() : name;
    }

    private static String displayContactName(AccountJid account, UserJid peer) {
        String name = RosterManager.getInstance().getNameOrBareJid(account, peer);
        return name == null || name.isBlank() ? peer.getBareJid().toString() : name;
    }
}
