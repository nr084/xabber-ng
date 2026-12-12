// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"context"
	omemo "github.com/jim-ww/omemo-go"
)

// DecryptText opens an authenticated direct-chat message from a trusted identity.
func DecryptText(backend StateBackend, account, sender, raw string) (string, error) {
	content, err := DecryptContent(backend, account, sender, raw)
	if err != nil {
		return "", err
	}
	return content.Body, nil
}

// DecryptContent opens authenticated SCE text and file-sharing metadata.
func DecryptContent(backend StateBackend, account, sender, raw string) (*ChatContent, error) {
	ctx := context.Background()
	store, err := openStore(backend, account)
	if err != nil {
		return nil, err
	}
	local, err := store.LocalDevice(ctx)
	if err != nil {
		return nil, err
	}
	msg, err := receivedMessage(raw, sender, local)
	if err != nil {
		return nil, err
	}
	var identity []byte
	if exchange := msg.Keys[0].KeyExchange; exchange != nil {
		identity = exchange.IdentityKey
	} else {
		var known bool
		identity, known, err = store.RemoteIdentityKey(ctx, msg.Sender)
		if err != nil {
			return nil, err
		}
		if !known {
			return nil, omemo.ErrUnknownSession
		}
	}
	trust := store.deviceTrust(msg.Sender, identity)
	if trust == omemo.TrustUntrusted {
		return nil, omemo.ErrBlockedDevice
	}
	if trust != omemo.TrustTrusted {
		return nil, omemo.ErrUntrustedDevice
	}
	manager, err := omemo.NewManager(ctx, store, nil, omemo.ProtocolV2)
	if err != nil {
		return nil, err
	}
	plain, err := manager.DecryptMessage(ctx, msg)
	if err != nil {
		return nil, err
	}
	defer clear(plain)
	content, err := decodeContent(plain, sender, account)
	if err != nil {
		return nil, err
	}
	if err := store.commit(backend); err != nil {
		return nil, err
	}
	content.NeedsBundleRefresh = msg.Keys[0].KeyExchange != nil
	return &content, nil
}
