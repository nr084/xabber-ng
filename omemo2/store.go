// SPDX-License-Identifier: GPL-3.0-or-later
// Store methods adapted from jim-ww/omemo-go v0.1.3, memstore/memstore.go.
package omemo2

import (
	"bytes"
	"context"
	"crypto/ed25519"
	"crypto/rand"
	"encoding/gob"
	"errors"
	"fmt"
	"math/big"
	"sync"

	omemo "github.com/jim-ww/omemo-go"
)

// Each operation works on a private snapshot. Only a successful CAS can
// expose its output to the calling client.
type snapshotData struct {
	Format, Revision int64
	IdentityKey      []byte
	LocalDevice      omemo.Device
	CurrentSPK       omemo.SignedPreKeyRecord
	StaleSPK         *omemo.SignedPreKeyRecord
	PreKeys          map[uint32]omemo.PreKeyRecord
	NextPreKeyID     uint32
	Sessions         map[omemo.Device][]byte
	Trust            map[string]omemo.TrustState
	DeviceTrust      map[omemo.Device]deviceDecision
	ModernPeers      map[string]bool
	Devices          map[string][]omemo.DeviceID
	RemoteID         map[omemo.Device][]byte
}

type snapshotStore struct {
	mu   sync.Mutex
	data snapshotData
}

func openStore(backend StateBackend, jid string) (*snapshotStore, error) {
	if backend == nil || jid == "" {
		return nil, errors.New("missing OMEMO2 account")
	}
	raw, err := backend.Load()
	if err != nil {
		return nil, err
	}
	defer clear(raw)
	s := &snapshotStore{}
	if raw != nil {
		if err := gob.NewDecoder(bytes.NewReader(raw)).Decode(&s.data); err != nil {
			return nil, err
		}
		if s.data.Format != 1 || s.data.Revision < 1 || s.data.LocalDevice.JID != jid ||
			len(s.data.IdentityKey) != ed25519.PrivateKeySize || s.data.LocalDevice.ID == 0 {
			return nil, errors.New("invalid OMEMO2 snapshot")
		}
		return s, nil
	}
	s.data = snapshotData{Format: 1, PreKeys: make(map[uint32]omemo.PreKeyRecord),
		Sessions: make(map[omemo.Device][]byte), Trust: make(map[string]omemo.TrustState),
		Devices: make(map[string][]omemo.DeviceID), RemoteID: make(map[omemo.Device][]byte)}
	id, err := rand.Int(rand.Reader, big.NewInt(0x7fffffff))
	if err != nil {
		return nil, err
	}
	if err := omemo.InitIdentity(context.Background(), s, jid, omemo.DeviceID(id.Int64()+1), omemo.ProtocolV2); err != nil {
		return nil, err
	}
	if err := s.commit(backend); err != nil {
		return nil, err
	}
	return s, nil
}

func (s *snapshotStore) commit(backend StateBackend) error {
	previous := s.data.Revision
	s.data.Revision++
	var buf bytes.Buffer
	defer func() { clear(buf.Bytes()) }()
	if err := gob.NewEncoder(&buf).Encode(&s.data); err != nil {
		return err
	}
	return backend.Commit(previous, buf.Bytes())
}

// IdentityPublicKey initializes or reopens the local OMEMO2 device.
func IdentityPublicKey(backend StateBackend, jid string) ([]byte, error) {
	s, err := openStore(backend, jid)
	if err != nil {
		return nil, err
	}
	return ed25519.PrivateKey(s.data.IdentityKey).Public().(ed25519.PublicKey), nil
}
func (s *snapshotStore) IdentityKeyPair(context.Context) ([]byte, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.data.IdentityKey, nil
}

func (s *snapshotStore) SetIdentityKeyPair(_ context.Context, priv []byte) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.IdentityKey = priv
	return nil
}

func (s *snapshotStore) LocalDevice(context.Context) (omemo.Device, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.data.LocalDevice, nil
}

func (s *snapshotStore) SetLocalDevice(_ context.Context, dev omemo.Device) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.LocalDevice = dev
	return nil
}

func (s *snapshotStore) CurrentSignedPreKey(context.Context) (omemo.SignedPreKeyRecord, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.data.CurrentSPK, nil
}

func (s *snapshotStore) StaleSignedPreKey(context.Context) (omemo.SignedPreKeyRecord, bool, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.data.StaleSPK == nil {
		return omemo.SignedPreKeyRecord{}, false, nil
	}
	return *s.data.StaleSPK, true, nil
}

func (s *snapshotStore) RotateSignedPreKey(_ context.Context, next omemo.SignedPreKeyRecord) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.data.CurrentSPK.Public != nil {
		prev := s.data.CurrentSPK
		s.data.StaleSPK = &prev
	}
	s.data.CurrentSPK = next
	return nil
}

func (s *snapshotStore) PreKeyCount(context.Context) (int, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return len(s.data.PreKeys), nil
}

func (s *snapshotStore) PreKeys(context.Context) ([]omemo.PreKeyRecord, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	recs := make([]omemo.PreKeyRecord, 0, len(s.data.PreKeys))
	for _, r := range s.data.PreKeys {
		recs = append(recs, r)
	}
	return recs, nil
}

func (s *snapshotStore) NextPreKeyID(context.Context) (uint32, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.NextPreKeyID++
	return s.data.NextPreKeyID, nil
}

func (s *snapshotStore) PutPreKeys(_ context.Context, recs []omemo.PreKeyRecord) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, r := range recs {
		s.data.PreKeys[r.ID] = r
	}
	return nil
}

func (s *snapshotStore) ConsumePreKey(_ context.Context, id uint32) (omemo.PreKeyRecord, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	rec, ok := s.data.PreKeys[id]
	if !ok {
		return omemo.PreKeyRecord{}, fmt.Errorf("one-time prekey %d not found", id)
	}
	delete(s.data.PreKeys, id)
	return rec, nil
}

func (s *snapshotStore) Session(_ context.Context, dev omemo.Device) ([]byte, bool, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	data, ok := s.data.Sessions[dev]
	return data, ok, nil
}

func (s *snapshotStore) PutSession(_ context.Context, dev omemo.Device, data []byte) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.Sessions[dev] = data
	return nil
}

func (s *snapshotStore) DeleteSession(_ context.Context, dev omemo.Device) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.data.Sessions, dev)
	return nil
}

func (s *snapshotStore) Trust(_ context.Context, identityKey []byte) (omemo.TrustState, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.data.Trust[string(identityKey)], nil
}

func (s *snapshotStore) SetTrust(_ context.Context, identityKey []byte, state omemo.TrustState) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.Trust[string(identityKey)] = state
	return nil
}

func (s *snapshotStore) Devices(_ context.Context, jid string) ([]omemo.DeviceID, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.data.Devices[jid], nil
}

func (s *snapshotStore) SetDevices(_ context.Context, jid string, devices []omemo.DeviceID) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.Devices[jid] = devices
	return nil
}

func (s *snapshotStore) RemoteIdentityKey(_ context.Context, dev omemo.Device) ([]byte, bool, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	key, ok := s.data.RemoteID[dev]
	return key, ok, nil
}

func (s *snapshotStore) PutRemoteIdentityKey(_ context.Context, dev omemo.Device, key []byte) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.data.RemoteID[dev] = key
	return nil
}

var _ omemo.Store = (*snapshotStore)(nil)
