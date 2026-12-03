// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"encoding/base64"
	"encoding/xml"
	"errors"

	omemo "github.com/jim-ww/omemo-go"
)

type stanzaKey struct {
	Device   omemo.DeviceID `xml:"rid,attr"`
	Exchange bool           `xml:"kex,attr,omitempty"`
	Value    string         `xml:",chardata"`
}
type stanzaKeyGroup struct {
	JID  string      `xml:"jid,attr"`
	Keys []stanzaKey `xml:"key"`
}
type stanzaHeader struct {
	Sender omemo.DeviceID   `xml:"sid,attr"`
	Groups []stanzaKeyGroup `xml:"keys"`
}
type encryptedStanza struct {
	XMLName xml.Name     `xml:"urn:xmpp:omemo:2 encrypted"`
	Header  stanzaHeader `xml:"header"`
	Payload string       `xml:"payload,omitempty"`
}

func encryptedXML(sender omemo.DeviceID, recipients map[string][]omemo.RecipientKey, payload []byte) (string, error) {
	if sender == 0 || sender > 0x7fffffff || len(recipients) == 0 {
		return "", errors.New("missing OMEMO2 sender or recipients")
	}
	stanza := encryptedStanza{Header: stanzaHeader{Sender: sender}, Payload: base64.StdEncoding.EncodeToString(payload)}
	for jid, keys := range recipients {
		if jid == "" || len(keys) == 0 {
			return "", errors.New("missing recipient or device key")
		}
		group := stanzaKeyGroup{JID: jid}
		seen := make(map[omemo.DeviceID]bool)
		for _, key := range keys {
			if key.Device == 0 || key.Device > 0x7fffffff || seen[key.Device] || len(key.Data) == 0 {
				return "", errors.New("invalid or duplicate recipient device")
			}
			seen[key.Device] = true
			data := key.Data
			if key.KeyExchange != nil {
				var err error
				data, err = marshalExchange(key)
				if err != nil {
					return "", err
				}
			}
			group.Keys = append(group.Keys, stanzaKey{key.Device, key.KeyExchange != nil, base64.StdEncoding.EncodeToString(data)})
		}
		stanza.Header.Groups = append(stanza.Header.Groups, group)
	}
	result, err := xml.Marshal(stanza)
	return string(result), err
}
