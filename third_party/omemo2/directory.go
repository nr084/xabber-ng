// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import omemo "github.com/jim-ww/omemo-go"

// PeerDirectory fetches public OMEMO2 PEP items for the specified bare JID.
type PeerDirectory interface {
	DeviceListXML(jid string) (string, error)
	BundleXML(jid string, deviceID int64) (string, error)
}

// PeerIdentityKey obtains the fingerprint material only after checking the signed prekey.
func PeerIdentityKey(directory PeerDirectory, jid string, deviceID int64) ([]byte, error) {
	if directory == nil || jid == "" || deviceID < 1 || deviceID > 0x7fffffff {
		return nil, errBundle
	}
	payload, err := directory.BundleXML(jid, deviceID)
	if err != nil {
		return nil, err
	}
	bundle, err := parsePeerBundle(omemo.Device{JID: jid, ID: omemo.DeviceID(deviceID)}, payload)
	if err != nil {
		return nil, err
	}
	return bundle.IdentityKey, nil
}
