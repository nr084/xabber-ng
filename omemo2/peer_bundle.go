// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"crypto/ed25519"
	"encoding/base64"
	"encoding/xml"
	"errors"
	"io"
	"strconv"
	"strings"

	omemo "github.com/jim-ww/omemo-go"
)

var errBundle = errors.New("invalid OMEMO2 public bundle")

func readKey(d *xml.Decoder, start xml.StartElement, size int) ([]byte, error) {
	var text strings.Builder
	for {
		token, err := d.Token()
		if err != nil {
			return nil, err
		}
		switch t := token.(type) {
		case xml.CharData:
			text.Write(t)
		case xml.EndElement:
			if t.Name != start.Name {
				return nil, errBundle
			}
			key, err := base64.StdEncoding.Strict().DecodeString(strings.TrimSpace(text.String()))
			if err != nil || len(key) != size {
				return nil, errBundle
			}
			return key, nil
		default:
			return nil, errBundle
		}
	}
}

func prekeyID(start xml.StartElement) (uint32, error) {
	var id uint64
	for _, a := range start.Attr {
		if a.Name != (xml.Name{Local: "id"}) {
			continue
		}
		v, err := strconv.ParseUint(a.Value, 10, 31)
		if err != nil || v == 0 || id != 0 {
			return 0, errBundle
		}
		id = v
	}
	if id == 0 {
		return 0, errBundle
	}
	return uint32(id), nil
}

func parsePeerBundle(device omemo.Device, payload string) (omemo.Bundle, error) {
	b := omemo.Bundle{Device: device}
	if len(payload) > 1<<20 || device.JID == "" || device.ID == 0 || device.ID > 0x7fffffff {
		return b, errBundle
	}
	d := xml.NewDecoder(strings.NewReader(payload))
	seen := map[string]bool{}
	ids := map[uint32]bool{}
	var stack []string
	for {
		token, err := d.Token()
		if err == io.EOF {
			break
		}
		if err != nil {
			return b, err
		}
		switch t := token.(type) {
		case xml.CharData:
			if strings.TrimSpace(string(t)) != "" {
				return b, errBundle
			}
		case xml.EndElement:
			if len(stack) == 0 || stack[len(stack)-1] != t.Name.Local {
				return b, errBundle
			}
			stack = stack[:len(stack)-1]
		case xml.StartElement:
			name := t.Name.Local
			if t.Name.Space != namespace {
				return b, errBundle
			}
			if len(stack) == 0 {
				if name != "bundle" || seen[name] {
					return b, errBundle
				}
			} else if len(stack) == 1 {
				if seen[name] {
					return b, errBundle
				}
				switch name {
				case "ik":
					b.IdentityKey, err = readKey(d, t, 32)
				case "spks":
					b.SignedPreKey.Signature, err = readKey(d, t, 64)
				case "spk":
					b.SignedPreKey.ID, err = prekeyID(t)
					if err == nil {
						b.SignedPreKey.Public, err = readKey(d, t, 32)
					}
				case "prekeys":
				default:
					return b, errBundle
				}
				if err != nil {
					return b, err
				}
			} else {
				if stack[1] != "prekeys" || name != "pk" {
					return b, errBundle
				}
				id, err := prekeyID(t)
				if err != nil || ids[id] {
					return b, errBundle
				}
				key, err := readKey(d, t, 32)
				if err != nil {
					return b, err
				}
				ids[id] = true
				b.PreKeys = append(b.PreKeys, omemo.PreKey{ID: id, Public: key})
				continue
			}
			seen[name] = true
			if name == "bundle" || name == "prekeys" {
				stack = append(stack, name)
			}
		case xml.Comment:
		default:
			return b, errBundle
		}
	}
	if len(stack) != 0 || !seen["ik"] || !seen["spk"] || !seen["spks"] || len(ids) == 0 ||
		!ed25519.Verify(b.IdentityKey, b.SignedPreKey.Public, b.SignedPreKey.Signature) {
		return b, errBundle
	}
	return b, nil
}
