// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"encoding/xml"
	"errors"
	"io"
	"strconv"
	"strings"

	omemo "github.com/jim-ww/omemo-go"
)

const namespace = "urn:xmpp:omemo:2"

// IncludeLocalDevice preserves the labels and extension elements of other devices.
func IncludeLocalDevice(payload string, id int64) (string, error) {
	if id < 1 || id > 0x7fffffff {
		return "", errors.New("invalid local device identifier")
	}
	if payload == "" {
		payload = "<devices xmlns='urn:xmpp:omemo:2'/>"
	}
	list, err := ParseDeviceList(payload)
	if err != nil {
		return "", err
	}
	for _, other := range list.devices {
		if int64(other) == id {
			return payload, nil
		}
	}
	child := "<device xmlns='urn:xmpp:omemo:2' id='" + strconv.FormatInt(id, 10) + "'/>"
	dec := xml.NewDecoder(strings.NewReader(payload))
	for {
		start := dec.InputOffset()
		token, err := dec.Token()
		if err != nil {
			return "", err
		}
		if _, ok := token.(xml.StartElement); !ok {
			continue
		}
		end := dec.InputOffset()
		if payload[end-2:end] == "/>" {
			name := strings.FieldsFunc(payload[start+1:end-2], func(c rune) bool { return c == ' ' || c == '\t' || c == '\r' || c == '\n' })[0]
			return payload[:end-2] + ">" + child + "</" + name + ">" + payload[end:], nil
		}
		return payload[:end] + child + payload[end:], nil
	}
}

// DeviceList exposes the device identifiers from an OMEMO2 PEP item to Java.
type DeviceList struct {
	devices []omemo.DeviceID
}

func (list *DeviceList) Count() int { return len(list.devices) }

func (list *DeviceList) ID(index int) (int64, error) {
	if index < 0 || index >= len(list.devices) {
		return 0, errors.New("device index out of range")
	}
	return int64(list.devices[index]), nil
}

// ParseDeviceList consumes the devices element, without trusting unsigned labels.
func ParseDeviceList(payload string) (*DeviceList, error) {
	var wire struct {
		XMLName xml.Name `xml:"urn:xmpp:omemo:2 devices"`
		Devices []struct {
			ID uint32 `xml:"id,attr"`
		} `xml:"urn:xmpp:omemo:2 device"`
	}
	decoder := xml.NewDecoder(strings.NewReader(payload))
	if err := decoder.Decode(&wire); err != nil {
		return nil, err
	}
	for {
		token, err := decoder.Token()
		if err == io.EOF {
			break
		}
		if err != nil {
			return nil, err
		}
		if data, ok := token.(xml.CharData); !ok || strings.TrimSpace(string(data)) != "" {
			return nil, errors.New("unexpected data after devices element")
		}
	}
	list := &DeviceList{}
	seen := make(map[uint32]bool)
	for _, device := range wire.Devices {
		if device.ID == 0 || device.ID > 0x7fffffff || seen[device.ID] {
			return nil, errors.New("invalid or duplicate OMEMO2 device identifier")
		}
		seen[device.ID] = true
		list.devices = append(list.devices, omemo.DeviceID(device.ID))
	}
	return list, nil
}
