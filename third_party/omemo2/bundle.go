// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"context"
	"encoding/base64"
	"encoding/xml"
	"sort"

	omemo "github.com/jim-ww/omemo-go"
)

type publicPreKey struct {
	ID  uint32 `xml:"id,attr"`
	Key string `xml:",chardata"`
}
type publicBundle struct {
	XMLName   xml.Name       `xml:"urn:xmpp:omemo:2 bundle"`
	Signed    publicPreKey   `xml:"spk"`
	Signature string         `xml:"spks"`
	Identity  string         `xml:"ik"`
	PreKeys   []publicPreKey `xml:"prekeys>pk"`
}

// BundleItem holds the PEP item ID and its public XML payload.
type BundleItem struct {
	DeviceID int64
	Payload  string
}

func LocalBundle(backend StateBackend, jid string) (*BundleItem, error) {
	s, err := openStore(backend, jid)
	if err != nil {
		return nil, err
	}
	ctx := context.Background()
	manager, err := omemo.NewManager(ctx, s, nil, omemo.ProtocolV2)
	if err != nil {
		return nil, err
	}
	count, err := s.PreKeyCount(ctx)
	if err != nil {
		return nil, err
	}
	if count <= omemo.MinPreKeyCount {
		if err := manager.GenerateOneTimePreKeys(ctx, omemo.DefaultPreKeyCount-count); err != nil {
			return nil, err
		}
		if err := s.commit(backend); err != nil {
			return nil, err
		}
	}
	bundle, err := manager.Bundle(ctx)
	if err != nil {
		return nil, err
	}
	encode := base64.StdEncoding.EncodeToString
	wire := publicBundle{Signed: publicPreKey{bundle.SignedPreKey.ID, encode(bundle.SignedPreKey.Public)}, Signature: encode(bundle.SignedPreKey.Signature), Identity: encode(bundle.IdentityKey)}
	sort.Slice(bundle.PreKeys, func(i, j int) bool { return bundle.PreKeys[i].ID < bundle.PreKeys[j].ID })
	for _, pk := range bundle.PreKeys {
		wire.PreKeys = append(wire.PreKeys, publicPreKey{pk.ID, encode(pk.Public)})
	}
	payload, err := xml.Marshal(wire)
	if err != nil {
		return nil, err
	}
	return &BundleItem{int64(bundle.Device.ID), string(payload)}, nil
}
