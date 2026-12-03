// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"bytes"
	"errors"
	omemo "github.com/jim-ww/omemo-go"
	"strings"
	"testing"
)

func TestIncomingDeviceSelection(t *testing.T) {
	local := omemo.Device{JID: "alice@example.test", ID: 7}
	const raw = "<encrypted xmlns='urn:xmpp:omemo:2'><header sid='42'><keys jid='other@example.test'><key rid='7'>AQ==</key></keys><keys jid='alice@example.test'><key rid='7'>Ag==</key></keys></header><payload>Aw==</payload></encrypted>"
	msg, err := receivedMessage(raw, "bob@example.test", local)
	if err != nil || msg.Sender.ID != 42 || !bytes.Equal(msg.Keys[0].Data, []byte{2}) || !bytes.Equal(msg.Payload, []byte{3}) {
		t.Fatal("device selection failed", err)
	}
	wrong := strings.Replace(raw, "jid='alice@example.test'", "jid='absent@example.test'", 1)
	if _, err := receivedMessage(wrong, "bob@example.test", local); !errors.Is(err, omemo.ErrOwnDeviceKeyMissing) {
		t.Fatal("wrong JID accepted")
	}
	for _, bad := range []string{strings.Replace(raw, "Ag==</key>", "Ag==</key><key rid='7'>BA==</key>", 1), raw + raw, strings.Replace(raw, "<payload>", "<payload>Aw==</payload><payload>", 1)} {
		if _, err := receivedMessage(bad, "bob@example.test", local); err == nil {
			t.Fatal("ambiguous envelope accepted")
		}
	}
}

func TestMetadataOnlyEnvelope(t *testing.T) {
	const raw = "<envelope xmlns='urn:xmpp:sce:1'><content><composing xmlns='http://jabber.org/protocol/chatstates'/></content><rpad>AQ==</rpad><from jid='bob@example.test'/></envelope>"
	text, err := decodeText([]byte(raw), "bob@example.test", "alice@example.test")
	if err != nil || text != "" {
		t.Fatalf("metadata produced text %q or error %v", text, err)
	}
	if _, err := decodeText([]byte(raw), "other@example.test", "alice@example.test"); err == nil {
		t.Fatal("metadata with mismatched sender accepted")
	}
}
