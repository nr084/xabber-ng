// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"bytes"
	"crypto/rand"
	"encoding/base64"
	"encoding/xml"
	"errors"
	"io"
)

type textContent struct {
	Body string `xml:"jabber:client body"`
}

// decodeText reads a direct-chat envelope after authenticated decryption.
func decodeText(raw []byte, sender, recipient string) (string, error) {
	invalid := errors.New("invalid SCE chat envelope")
	if sender == "" || recipient == "" || len(raw) > 1<<20 {
		return "", invalid
	}
	var envelope struct {
		XMLName  xml.Name `xml:"urn:xmpp:sce:1 envelope"`
		Contents []struct {
			Bodies []string `xml:"jabber:client body"`
		} `xml:"urn:xmpp:sce:1 content"`
		Padding []string          `xml:"urn:xmpp:sce:1 rpad"`
		From    []envelopeAddress `xml:"urn:xmpp:sce:1 from"`
		To      []envelopeAddress `xml:"urn:xmpp:sce:1 to"`
	}
	decoder := xml.NewDecoder(bytes.NewReader(raw))
	if err := decoder.Decode(&envelope); err != nil {
		return "", err
	}
	for {
		token, err := decoder.Token()
		if err == io.EOF {
			break
		}
		if data, ok := token.(xml.CharData); err != nil || !ok || len(bytes.TrimSpace(data)) != 0 {
			return "", invalid
		}
	}
	if len(envelope.Contents) != 1 || len(envelope.Contents[0].Bodies) > 1 || len(envelope.Padding) != 1 {
		return "", invalid
	}
	for _, address := range []struct {
		values   []envelopeAddress
		expected string
	}{{envelope.From, sender}, {envelope.To, recipient}} {
		if len(address.values) > 1 || (len(address.values) == 1 && address.values[0].JID != address.expected) {
			return "", invalid
		}
	}
	if len(envelope.Contents[0].Bodies) == 0 {
		// Authenticated metadata still advances the ratchet, even without chat text.
		return "", nil
	}
	return envelope.Contents[0].Bodies[0], nil
}

type envelopeAddress struct {
	JID string `xml:"jid,attr"`
}

type textEnvelope struct {
	XMLName xml.Name        `xml:"urn:xmpp:sce:1 envelope"`
	Content textContent     `xml:"content"`
	Padding string          `xml:"rpad"`
	From    envelopeAddress `xml:"from"`
}

func encodeText(from, body string) ([]byte, error) {
	if from == "" {
		return nil, errors.New("missing SCE sender")
	}
	var entropy [257]byte
	if _, err := rand.Read(entropy[:]); err != nil {
		return nil, err
	}
	padding := base64.RawStdEncoding.EncodeToString(entropy[1 : 2+int(entropy[0])])
	return xml.Marshal(textEnvelope{Content: textContent{Body: body}, Padding: padding, From: envelopeAddress{JID: from}})
}
