// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"strings"
	"testing"

	omemo "github.com/jim-ww/omemo-go"
)

type testDirectory map[omemo.Device]string

func (d testDirectory) FetchBundle(_ context.Context, dev omemo.Device) (omemo.Bundle, error) {
	return parsePeerBundle(dev, d[dev])
}
func (d testDirectory) FetchDeviceList(_ context.Context, jid string) (omemo.DeviceList, error) {
	list := omemo.DeviceList{JID: jid}
	for dev := range d {
		if dev.JID == jid {
			list.Devices = append(list.Devices, dev.ID)
		}
	}
	return list, nil
}
func (testDirectory) PublishDeviceList(context.Context, omemo.DeviceList) error {
	return fmt.Errorf("unexpected list publication")
}
func (testDirectory) PublishBundle(context.Context, omemo.Bundle) error {
	return fmt.Errorf("unexpected bundle publication")
}

func TestExchangeAcrossReopenedSnapshots(t *testing.T) {
	directory := testDirectory{}
	accounts := []string{"alice@example.test", "bob@example.test"}
	stores := []*testSnapshot{{}, {}}
	devices := make([]omemo.Device, 2)
	identities := make([][]byte, 2)
	for i, jid := range accounts {
		item, err := LocalBundle(stores[i], jid)
		if err != nil {
			t.Fatal(err)
		}
		devices[i] = omemo.Device{JID: jid, ID: omemo.DeviceID(item.DeviceID)}
		directory[devices[i]] = item.Payload
		identities[i], err = IdentityPublicKey(stores[i], jid)
		if err != nil {
			t.Fatal(err)
		}
	}
	for i := range accounts {
		peer := devices[1-i]
		if err := SetPeerTrust(stores[i], directory, accounts[i], peer.JID, int64(peer.ID), identities[i], true); err == nil {
			t.Fatal("accepted a fingerprint different from the published identity")
		}
		if err := SetPeerTrust(stores[i], directory, accounts[i], peer.JID, int64(peer.ID), identities[1-i], true); err != nil {
			t.Fatal(err)
		}
		decision, err := PeerTrust(stores[i], accounts[i], peer.JID, int64(peer.ID), identities[i])
		if err != nil || decision != "changed" {
			t.Fatalf("replacement fingerprint decision = %q, err = %v", decision, err)
		}
	}
	for turn := 0; turn < 3; turn++ {
		if turn == 0 {
			other := omemo.Device{JID: accounts[1], ID: devices[1].ID%0x7fffffff + 1}
			directory[other] = directory[devices[1]]
			_, err := EncryptText(stores[0], directory, accounts[0], accounts[1], "device trust check")
			delete(directory, other)
			if !errors.Is(err, omemo.ErrUntrustedDevice) {
				t.Fatalf("unverified device with a known fingerprint: %v", err)
			}
		}
		from := turn % 2
		to := 1 - from
		body := fmt.Sprintf("Привет <&> 🌍 %d", turn)
		const source = "<s:file-sharing xmlns:s='urn:xmpp:sfs:0' xmlns:e='urn:xmpp:esfs:0'><s:sources><e:encrypted><e:key>test-only-file-key</e:key></e:encrypted></s:sources></s:file-sharing>"
		var wire string
		var err error
		if turn == 1 {
			wire, err = EncryptFileSharing(stores[from], directory, accounts[from], accounts[to], body, source)
			if strings.Contains(wire, "test-only-file-key") || strings.Contains(wire, "file-sharing") {
				t.Fatal("attachment metadata leaked outside the encrypted payload")
			}
		} else {
			wire, err = EncryptText(stores[from], directory, accounts[from], accounts[to], body)
		}
		if err != nil {
			t.Fatal(err)
		}
		blocked := &testSnapshot{data: bytes.Clone(stores[to].data)}
		if err := SetPeerTrust(blocked, nil, accounts[to], accounts[from], int64(devices[from].ID), identities[from], false); err != nil {
			t.Fatal(err)
		}
		if modern, err := UsesModernProtocol(blocked, accounts[to], accounts[from]); err != nil || !modern {
			t.Fatalf("lost protocol preference after revocation: %v", err)
		}
		before := bytes.Clone(blocked.data)
		if _, err := DecryptText(blocked, accounts[to], accounts[from], wire); !errors.Is(err, omemo.ErrBlockedDevice) || !bytes.Equal(before, blocked.data) {
			t.Fatalf("blocked sender on turn %d: %v", turn, err)
		}
		decoded, err := DecryptContent(stores[to], accounts[to], accounts[from], wire)
		if err != nil || decoded.Body != body {
			t.Fatalf("decrypt turn %d: %v", turn, err)
		}
		if turn == 1 && !strings.Contains(decoded.FileSharingXML, `<key xmlns="urn:xmpp:esfs:0">test-only-file-key</key>`) {
			t.Fatal("authenticated attachment metadata missing")
		}
		if turn != 1 && decoded.FileSharingXML != "" {
			t.Fatal("unexpected attachment metadata in a text message")
		}
	}
	// Reinstall with the same device ID and a fresh, correctly signed bundle.
	replacement := &testSnapshot{}
	newBundle, err := LocalBundle(replacement, accounts[1])
	if err != nil {
		t.Fatal(err)
	}
	directory[devices[1]] = newBundle.Payload
	before := bytes.Clone(stores[0].data)
	wire, err := EncryptText(stores[0], directory, accounts[0], accounts[1], "after key rotation")
	if !errors.Is(err, omemo.ErrUntrustedDevice) || wire != "" || !bytes.Equal(before, stores[0].data) {
		t.Fatalf("established session accepted changed identity or mutated state: %v", err)
	}
}

func (d testDirectory) DeviceListXML(jid string) (string, error) {
	var list strings.Builder
	list.WriteString("<devices xmlns='urn:xmpp:omemo:2'>")
	for device := range d {
		if device.JID == jid {
			fmt.Fprintf(&list, "<device id='%d'/>", device.ID)
		}
	}
	list.WriteString("</devices>")
	return list.String(), nil
}
func (d testDirectory) BundleXML(jid string, id int64) (string, error) {
	return d[omemo.Device{JID: jid, ID: omemo.DeviceID(id)}], nil
}
