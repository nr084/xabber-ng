// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"context"
	omemo "github.com/jim-ww/omemo-go"
)

// DecryptText opens an authenticated direct-chat message from a trusted identity.
func DecryptText(backend StateBackend, account, sender, raw string) (string, error) {
	ctx := context.Background()
	store, err := openStore(backend, account)
	if err != nil {
		return "", err
	}
	local, err := store.LocalDevice(ctx)
	if err != nil {
		return "", err
	}
	msg, err := receivedMessage(raw, sender, local)
	if err != nil {
		return "", err
	}
	var identity []byte
	if exchange := msg.Keys[0].KeyExchange; exchange != nil {
		identity = exchange.IdentityKey
	} else {
		var known bool
		identity, known, err = store.RemoteIdentityKey(ctx, msg.Sender)
		if err != nil {
			return "", err
		}
		if !known {
			return "", omemo.ErrUnknownSession
		}
	}
	trust := store.deviceTrust(msg.Sender, identity)
	if trust == omemo.TrustUntrusted {
		return "", omemo.ErrBlockedDevice
	}
	if trust != omemo.TrustTrusted {
		return "", omemo.ErrUntrustedDevice
	}
	manager, err := omemo.NewManager(ctx, store, nil, omemo.ProtocolV2)
	if err != nil {
		return "", err
	}
	plain, err := manager.DecryptMessage(ctx, msg)
	if err != nil {
		return "", err
	}
	defer clear(plain)
	body, err := decodeText(plain, sender, account)
	if err != nil {
		return "", err
	}
	if err := store.commit(backend); err != nil {
		return "", err
	}
	return body, nil
}
