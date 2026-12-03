// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"encoding/base64"
	"encoding/xml"
	"errors"
	omemo "github.com/jim-ww/omemo-go"
	"io"
	"strings"
)

type incomingGroup struct {
	JID  string      `xml:"jid,attr"`
	Keys []stanzaKey `xml:"urn:xmpp:omemo:2 key"`
}
type incomingHeader struct {
	Sender omemo.DeviceID  `xml:"sid,attr"`
	Groups []incomingGroup `xml:"urn:xmpp:omemo:2 keys"`
}

func receivedMessage(raw, sender string, local omemo.Device) (*omemo.EncryptedMessage, error) {
	invalid := errors.New("invalid OMEMO2 envelope")
	if len(raw) > 1<<20 || sender == "" || local.JID == "" || local.ID == 0 || local.ID > 0x7fffffff {
		return nil, invalid
	}
	var wire struct {
		XMLName  xml.Name         `xml:"urn:xmpp:omemo:2 encrypted"`
		Headers  []incomingHeader `xml:"urn:xmpp:omemo:2 header"`
		Payloads []string         `xml:"urn:xmpp:omemo:2 payload"`
	}
	decoder := xml.NewDecoder(strings.NewReader(raw))
	if err := decoder.Decode(&wire); err != nil {
		return nil, err
	}
	for {
		t, err := decoder.Token()
		if err == io.EOF {
			break
		}
		if err != nil {
			return nil, err
		}
		if data, ok := t.(xml.CharData); !ok || strings.TrimSpace(string(data)) != "" {
			return nil, invalid
		}
	}
	if len(wire.Headers) != 1 || len(wire.Payloads) > 1 {
		return nil, invalid
	}
	h := wire.Headers[0]
	if h.Sender == 0 || h.Sender > 0x7fffffff {
		return nil, invalid
	}
	msg := &omemo.EncryptedMessage{Sender: omemo.Device{JID: sender, ID: h.Sender}}
	if len(wire.Payloads) == 1 {
		data, err := base64.StdEncoding.Strict().DecodeString(strings.TrimSpace(wire.Payloads[0]))
		if err != nil || len(data) == 0 {
			return nil, invalid
		}
		msg.Payload = data
	}
	for _, group := range h.Groups {
		if group.JID != local.JID {
			continue
		}
		for _, candidate := range group.Keys {
			if candidate.Device != local.ID {
				continue
			}
			if len(msg.Keys) > 0 {
				return nil, invalid
			}
			key, err := base64.StdEncoding.Strict().DecodeString(strings.TrimSpace(candidate.Value))
			if err != nil || len(key) == 0 {
				return nil, invalid
			}
			recipient := omemo.RecipientKey{Device: local.ID, Data: key}
			if candidate.Exchange {
				recipient.KeyExchange, recipient.Data, err = unmarshalExchange(key)
				if err != nil {
					return nil, err
				}
			}
			msg.Keys = append(msg.Keys, recipient)
		}
	}
	if len(msg.Keys) == 0 {
		return nil, omemo.ErrOwnDeviceKeyMissing
	}
	return msg, nil
}
