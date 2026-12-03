// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"bytes"
	"encoding/base64"
	"encoding/xml"
	"testing"
)

type testSnapshot struct{ data []byte }

func (s *testSnapshot) Load() ([]byte, error)             { return bytes.Clone(s.data), nil }
func (s *testSnapshot) Commit(_ int64, data []byte) error { s.data = bytes.Clone(data); return nil }

func TestLocalBundle(t *testing.T) {
	backend := new(testSnapshot)
	jid := "juliet@example.test"
	item, err := LocalBundle(backend, jid)
	if err != nil {
		t.Fatal(err)
	}
	var wire publicBundle
	if err := xml.Unmarshal([]byte(item.Payload), &wire); err != nil {
		t.Fatal(err)
	}
	if wire.XMLName.Space != namespace || len(wire.PreKeys) < 25 || item.DeviceID < 1 || item.DeviceID > 0x7fffffff {
		t.Fatal("invalid bundle")
	}
	pub, err := IdentityPublicKey(backend, jid)
	if err != nil || wire.Identity != base64.StdEncoding.EncodeToString(pub) {
		t.Fatal("identity mismatch")
	}
	for _, p := range wire.PreKeys {
		key, err := base64.StdEncoding.DecodeString(p.Key)
		if err != nil || len(key) != 32 || p.ID == 0 {
			t.Fatal("invalid public prekey")
		}
	}
	reopened, err := LocalBundle(backend, jid)
	if err != nil || *item != *reopened {
		t.Fatal("bundle changed after reopening")
	}
}
