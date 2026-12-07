// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"encoding/base64"
	omemo "github.com/jim-ww/omemo-go"
	"strings"
	"testing"
)

func TestPeerBundle(t *testing.T) {
	item, err := LocalBundle(new(testSnapshot), "bob@example.test")
	if err != nil {
		t.Fatal(err)
	}
	dev := omemo.Device{JID: "bob@example.test", ID: omemo.DeviceID(item.DeviceID)}
	b, err := parsePeerBundle(dev, item.Payload)
	if err != nil || b.Device != dev {
		t.Fatal(err)
	}
	original := base64.StdEncoding.EncodeToString(b.SignedPreKey.Signature)
	b.SignedPreKey.Signature[0] ^= 1
	forged := base64.StdEncoding.EncodeToString(b.SignedPreKey.Signature)
	for _, bad := range []string{
		strings.Replace(item.Payload, original, forged, 1),
		strings.Replace(item.Payload, "<ik>", "<ik xmlns='wrong'>", 1),
		strings.Replace(item.Payload, "<spks>", "<spks>AA", 1),
		strings.Replace(item.Payload, "</ik>", "</ik><ik/>", 1),
		strings.Replace(item.Payload, "<pk id=\"2\"", "<pk id=\"1\"", 1),
		strings.Replace(item.Payload, "<pk id=\"1\"", "<pk id=\"0\"", 1),
		strings.Replace(item.Payload, "<spk id=\"1\"", "<spk id=\"0\"", 1),
		item.Payload + item.Payload,
	} {
		if _, err := parsePeerBundle(dev, bad); err == nil {
			t.Fatal("invalid bundle accepted")
		}
	}
}
