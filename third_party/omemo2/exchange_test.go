// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"bytes"
	omemo "github.com/jim-ww/omemo-go"
	"testing"
)

func TestExchangeWire(t *testing.T) {
	ik := bytes.Repeat([]byte{1}, 32)
	ek := bytes.Repeat([]byte{2}, 32)
	data := []byte{0x0a, 1, 7}
	key := omemo.RecipientKey{Data: data, KeyExchange: &omemo.KeyExchange{PreKeyID: 17, SignedPreKeyID: 3, IdentityKey: ik, EphemeralKey: ek}}
	raw, err := marshalExchange(key)
	if err != nil {
		t.Fatal(err)
	}
	expected := append([]byte{8, 17, 16, 3, 26, 32}, ik...)
	expected = append(expected, 34, 32)
	expected = append(expected, ek...)
	expected = append(expected, 42, 3, 10, 1, 7)
	if !bytes.Equal(raw, expected) {
		t.Fatal("wire encoding mismatch")
	}
	k, got, err := unmarshalExchange(expected)
	if err != nil || k.PreKeyID != 17 || k.SignedPreKeyID != 3 || !bytes.Equal(got, data) || !bytes.Equal(k.IdentityKey, ik) || !bytes.Equal(k.EphemeralKey, ek) {
		t.Fatal("invalid decoded exchange")
	}
	for _, bad := range [][]byte{raw[:len(raw)-1], append(bytes.Clone(raw), 8, 42), raw[2:]} {
		if _, _, err := unmarshalExchange(bad); err == nil {
			t.Fatal("accepted malformed exchange")
		}
	}
}
