// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"encoding/xml"
	omemo "github.com/jim-ww/omemo-go"
	"testing"
)

func TestEncryptedStanzaAddressesEachAccount(t *testing.T) {
	key := omemo.RecipientKey{Device: 3, Data: []byte{1}}
	recipients := map[string][]omemo.RecipientKey{"alice@example.test": {key}, "bob@example.test": {key}}
	raw, err := encryptedXML(12, recipients, []byte{2})
	if err != nil {
		t.Fatal(err)
	}
	var stanza encryptedStanza
	if err := xml.Unmarshal([]byte(raw), &stanza); err != nil {
		t.Fatal(err)
	}
	if stanza.Header.Sender != 12 || stanza.Payload != "Ag==" || len(stanza.Header.Groups) != 2 {
		t.Fatal("invalid header or ciphertext")
	}
	for _, group := range stanza.Header.Groups {
		if _, ok := recipients[group.JID]; !ok || len(group.Keys) != 1 || group.Keys[0] != (stanzaKey{3, false, "AQ=="}) {
			t.Fatal("incorrect device routing")
		}
		delete(recipients, group.JID)
	}
	recipients["alice@example.test"] = []omemo.RecipientKey{key, key}
	if _, err := encryptedXML(12, recipients, nil); err == nil {
		t.Fatal("duplicate device accepted")
	}
}
