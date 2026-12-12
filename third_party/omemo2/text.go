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
	File *fileSharingContent
}

type fileSharingContent struct {
	XMLName     xml.Name `xml:"urn:xmpp:sfs:0 file-sharing"`
	Disposition string   `xml:"disposition,attr,omitempty"`
	InnerXML    string   `xml:",innerxml"`
}

// Resolve namespaces before extracting the subtree. A sender may declare a
// prefix on file-sharing or anywhere above it in the SCE envelope.
func (file *fileSharingContent) UnmarshalXML(decoder *xml.Decoder, start xml.StartElement) error {
	if start.Name != (xml.Name{Space: "urn:xmpp:sfs:0", Local: "file-sharing"}) {
		return errors.New("invalid SCE file-sharing element")
	}
	file.XMLName = start.Name
	for _, attribute := range start.Attr {
		if attribute.Name == (xml.Name{Local: "disposition"}) {
			file.Disposition = attribute.Value
		}
	}
	var children bytes.Buffer
	encoder := xml.NewEncoder(&children)
	depth := 0
	for {
		token, err := decoder.Token()
		if err != nil {
			return err
		}
		switch element := token.(type) {
		case xml.StartElement:
			depth++
			attributes := element.Attr[:0]
			for _, attribute := range element.Attr {
				if attribute.Name.Space != "xmlns" && attribute.Name != (xml.Name{Local: "xmlns"}) {
					attributes = append(attributes, attribute)
				}
			}
			if element.Name.Space == "" {
				attributes = append(attributes, xml.Attr{Name: xml.Name{Local: "xmlns"}})
			}
			element.Attr = attributes
			token = element
		case xml.EndElement:
			if depth == 0 {
				if err := encoder.Close(); err != nil {
					return err
				}
				file.InnerXML = children.String()
				return nil
			}
			depth--
		}
		if err := encoder.EncodeToken(token); err != nil {
			return err
		}
	}
}

// ChatContent contains only authenticated SCE cleartext.
type ChatContent struct {
	Body               string
	FileSharingXML     string
	NeedsBundleRefresh bool
}

func decodeText(raw []byte, sender, recipient string) (string, error) {
	content, err := decodeContent(raw, sender, recipient)
	return content.Body, err
}

func decodeContent(raw []byte, sender, recipient string) (ChatContent, error) {
	invalid := errors.New("invalid SCE chat envelope")
	if sender == "" || recipient == "" || len(raw) > 1<<20 {
		return ChatContent{}, invalid
	}
	var envelope struct {
		XMLName  xml.Name `xml:"urn:xmpp:sce:1 envelope"`
		Contents []struct {
			Bodies []string             `xml:"jabber:client body"`
			Files  []fileSharingContent `xml:"urn:xmpp:sfs:0 file-sharing"`
		} `xml:"urn:xmpp:sce:1 content"`
		Padding []string          `xml:"urn:xmpp:sce:1 rpad"`
		From    []envelopeAddress `xml:"urn:xmpp:sce:1 from"`
		To      []envelopeAddress `xml:"urn:xmpp:sce:1 to"`
	}
	decoder := xml.NewDecoder(bytes.NewReader(raw))
	if err := decoder.Decode(&envelope); err != nil {
		return ChatContent{}, err
	}
	for {
		token, err := decoder.Token()
		if err == io.EOF {
			break
		}
		if data, ok := token.(xml.CharData); err != nil || !ok || len(bytes.TrimSpace(data)) != 0 {
			return ChatContent{}, invalid
		}
	}
	if len(envelope.Contents) != 1 || len(envelope.Contents[0].Bodies) > 1 || len(envelope.Contents[0].Files) > 1 || len(envelope.Padding) != 1 {
		return ChatContent{}, invalid
	}
	for _, address := range []struct {
		values   []envelopeAddress
		expected string
	}{{envelope.From, sender}, {envelope.To, recipient}} {
		if len(address.values) > 1 || (len(address.values) == 1 && address.values[0].JID != address.expected) {
			return ChatContent{}, invalid
		}
	}
	var result ChatContent
	content := envelope.Contents[0]
	if len(content.Bodies) == 1 {
		result.Body = content.Bodies[0]
	}
	if len(content.Files) == 1 {
		file, err := xml.Marshal(content.Files[0])
		if err != nil {
			return ChatContent{}, err
		}
		result.FileSharingXML = string(file)
	}
	return result, nil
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

func encodeContent(from string, content textContent) ([]byte, error) {
	if from == "" {
		return nil, errors.New("missing SCE sender")
	}
	var entropy [257]byte
	if _, err := rand.Read(entropy[:]); err != nil {
		return nil, err
	}
	padding := base64.RawStdEncoding.EncodeToString(entropy[1 : 2+int(entropy[0])])
	return xml.Marshal(textEnvelope{Content: content, Padding: padding, From: envelopeAddress{JID: from}})
}
