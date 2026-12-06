// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"context"
	"encoding/xml"
	"errors"
	"fmt"
	omemo "github.com/jim-ww/omemo-go"
)

type readDirectory struct {
	peer  PeerDirectory
	store *snapshotStore
}

func (d readDirectory) FetchBundle(_ context.Context, device omemo.Device) (omemo.Bundle, error) {
	raw, err := d.peer.BundleXML(device.JID, int64(device.ID))
	if err != nil {
		return omemo.Bundle{}, err
	}
	bundle, err := parsePeerBundle(device, raw)
	if err == nil && d.store.deviceTrust(device, bundle.IdentityKey) != omemo.TrustTrusted {
		return omemo.Bundle{}, omemo.ErrUntrustedDevice
	}
	return bundle, err
}

func (d readDirectory) FetchDeviceList(_ context.Context, jid string) (omemo.DeviceList, error) {
	raw, err := d.peer.DeviceListXML(jid)
	if err != nil {
		return omemo.DeviceList{}, err
	}
	list, err := ParseDeviceList(raw)
	if err != nil {
		return omemo.DeviceList{}, err
	}
	return omemo.DeviceList{JID: jid, Devices: list.devices}, nil
}

func (readDirectory) PublishBundle(context.Context, omemo.Bundle) error {
	return errors.New("bundle publication unavailable during send")
}
func (readDirectory) PublishDeviceList(context.Context, omemo.DeviceList) error {
	return errors.New("device publication unavailable during send")
}

// EncryptText returns the encrypted stanza extension after persisting ratchet state.
func EncryptText(backend StateBackend, directory PeerDirectory, account, recipient, body string) (string, error) {
	return encryptContent(backend, directory, account, recipient, textContent{Body: body})
}

// EncryptFileSharing places one XEP-0447 element inside the authenticated SCE content.
func EncryptFileSharing(backend StateBackend, directory PeerDirectory, account, recipient, body, fileSharingXML string) (string, error) {
	var file fileSharingContent
	if len(fileSharingXML) > 1<<19 || xml.Unmarshal([]byte(fileSharingXML), &file) != nil {
		return "", errors.New("invalid SCE file-sharing payload")
	}
	return encryptContent(backend, directory, account, recipient, textContent{Body: body, File: &file})
}

func encryptContent(backend StateBackend, directory PeerDirectory, account, recipient string, cleartext textContent) (string, error) {
	if directory == nil || recipient == "" {
		return "", errors.New("missing OMEMO2 recipient directory")
	}
	ctx := context.Background()
	store, err := openStore(backend, account)
	if err != nil {
		return "", err
	}
	checked := readDirectory{directory, store}
	manager, err := omemo.NewManager(ctx, store, checked, omemo.ProtocolV2)
	if err != nil {
		return "", err
	}
	local, err := store.LocalDevice(ctx)
	if err != nil {
		return "", err
	}
	owners := []string{recipient}
	if account != recipient {
		owners = append(owners, account)
	}
	var destinations []omemo.Device
	for _, jid := range owners {
		if err := manager.SyncDevices(ctx, jid); err != nil {
			return "", err
		}
		ids, err := store.Devices(ctx, jid)
		if err != nil {
			return "", err
		}
		if len(ids) == 0 {
			return "", fmt.Errorf("empty OMEMO2 device list for %s", jid)
		}
		for _, id := range ids {
			device := omemo.Device{JID: jid, ID: id}
			if device != local {
				if _, err := checked.FetchBundle(ctx, device); err != nil {
					return "", err
				}
				destinations = append(destinations, device)
			}
		}
	}
	content, err := encodeContent(account, cleartext)
	if err != nil {
		return "", err
	}
	msg, missed, err := manager.EncryptMessage(ctx, recipient, content)
	if err != nil {
		return "", err
	}
	if len(missed) > 0 {
		return "", fmt.Errorf("encrypt for %s device %d: %w", missed[0].Device.JID, missed[0].Device.ID, missed[0].Err)
	}
	if len(msg.Keys) != len(destinations) {
		return "", errors.New("recipient key count mismatch")
	}
	groups := make(map[string][]omemo.RecipientKey)
	for i, device := range destinations {
		if msg.Keys[i].Device != device.ID {
			return "", errors.New("recipient key order mismatch")
		}
		groups[device.JID] = append(groups[device.JID], msg.Keys[i])
	}
	raw, err := encryptedXML(local.ID, groups, msg.Payload)
	if err != nil {
		return "", err
	}
	if err := store.commit(backend); err != nil {
		return "", err
	}
	return raw, nil
}
