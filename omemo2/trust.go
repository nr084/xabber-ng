// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"bytes"
	"context"
	"crypto/ed25519"
	"errors"
	omemo "github.com/jim-ww/omemo-go"
)

// PeerTrust returns the saved decision for the fingerprint on the device screen.
func PeerTrust(backend StateBackend, account, peer string, deviceID int64, key []byte) (string, error) {
	store, err := openStore(backend, account)
	if err != nil {
		return "", err
	}
	device := omemo.Device{JID: peer, ID: omemo.DeviceID(deviceID)}
	if previous, ok := store.data.DeviceTrust[device]; ok && !bytes.Equal(previous.Key, key) {
		return "changed", nil
	}
	state := store.deviceTrust(device, key)
	switch state {
	case omemo.TrustTrusted:
		return "trusted", nil
	case omemo.TrustUntrusted:
		return "untrusted", nil
	default:
		return "undecided", nil
	}
}

type deviceDecision struct {
	Key   []byte
	State omemo.TrustState
}

func (s *snapshotStore) deviceTrust(device omemo.Device, key []byte) omemo.TrustState {
	decision := s.data.DeviceTrust[device]
	if bytes.Equal(decision.Key, key) {
		return decision.State
	}
	return omemo.TrustUndecided
}

// UsesModernProtocol remembers a verified peer even after revocation, so a
// failed send cannot silently switch the conversation to a different protocol.
func UsesModernProtocol(backend StateBackend, account, peer string) (bool, error) {
	store, err := openStore(backend, account)
	if err != nil {
		return false, err
	}
	return store.data.ModernPeers[peer], nil
}

// SetPeerTrust records a decision for the identity shown to the user.
// Revocation works offline. Approval rechecks the signed public bundle.
func SetPeerTrust(backend StateBackend, directory PeerDirectory, account, peer string, deviceID int64, displayedKey []byte, trusted bool) error {
	if len(displayedKey) != ed25519.PublicKeySize || peer == "" || deviceID < 1 || deviceID > 0x7fffffff {
		return errors.New("invalid OMEMO2 identity")
	}
	store, err := openStore(backend, account)
	if err != nil {
		return err
	}
	state := omemo.TrustUntrusted
	if trusted {
		current, err := PeerIdentityKey(directory, peer, deviceID)
		if err != nil {
			return err
		}
		if !bytes.Equal(displayedKey, current) {
			return errors.New("OMEMO2 identity changed during verification")
		}
		state = omemo.TrustTrusted
		if store.data.ModernPeers == nil {
			store.data.ModernPeers = make(map[string]bool)
		}
		store.data.ModernPeers[peer] = true
	}
	device := omemo.Device{JID: peer, ID: omemo.DeviceID(deviceID)}
	if store.data.DeviceTrust == nil {
		store.data.DeviceTrust = make(map[omemo.Device]deviceDecision)
	}
	if trusted && !bytes.Equal(store.data.RemoteID[device], displayedKey) {
		delete(store.data.Sessions, device)
		delete(store.data.RemoteID, device)
	}
	store.data.DeviceTrust[device] = deviceDecision{bytes.Clone(displayedKey), state}
	if trusted {
		// The engine also checks fingerprints; device-scoped policy is enforced at the boundary.
		if err := store.SetTrust(context.Background(), displayedKey, state); err != nil {
			return err
		}
	}
	return store.commit(backend)
}
