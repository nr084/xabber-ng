// SPDX-License-Identifier: GPL-3.0-only
package omemo2

import (
	"errors"

	omemo "github.com/jim-ww/omemo-go"
	"google.golang.org/protobuf/encoding/protowire"
)

var errExchange = errors.New("invalid OMEMO2 key exchange")

// XEP-0384 OMEMOKeyExchange encapsulates the exact authenticated message bytes.
func marshalExchange(key omemo.RecipientKey) ([]byte, error) {
	k := key.KeyExchange
	if k == nil || k.PreKeyID == 0 || k.SignedPreKeyID == 0 || k.PreKeyID > 0x7fffffff || k.SignedPreKeyID > 0x7fffffff || len(k.IdentityKey) != 32 || len(k.EphemeralKey) != 32 || len(key.Data) == 0 {
		return nil, errExchange
	}
	var out []byte
	for i, v := range []uint32{k.PreKeyID, k.SignedPreKeyID} {
		out = protowire.AppendTag(out, protowire.Number(i+1), protowire.VarintType)
		out = protowire.AppendVarint(out, uint64(v))
	}
	for i, v := range [][]byte{k.IdentityKey, k.EphemeralKey, key.Data} {
		out = protowire.AppendTag(out, protowire.Number(i+3), protowire.BytesType)
		out = protowire.AppendBytes(out, v)
	}
	return out, nil
}

func unmarshalExchange(raw []byte) (*omemo.KeyExchange, []byte, error) {
	var k omemo.KeyExchange
	var message []byte
	var seen uint
	for len(raw) > 0 {
		field, kind, n := protowire.ConsumeTag(raw)
		if n < 0 {
			return nil, nil, errExchange
		}
		raw = raw[n:]
		if field > 5 {
			n = protowire.ConsumeFieldValue(field, kind, raw)
			if n < 0 {
				return nil, nil, errExchange
			}
			raw = raw[n:]
			continue
		}
		bit := uint(1) << field
		if seen&bit != 0 {
			return nil, nil, errExchange
		}
		seen |= bit
		if field <= 2 {
			v, n := protowire.ConsumeVarint(raw)
			if kind != protowire.VarintType || n < 0 || v == 0 || v > 0x7fffffff {
				return nil, nil, errExchange
			}
			raw = raw[n:]
			if field == 1 {
				k.PreKeyID = uint32(v)
			} else {
				k.SignedPreKeyID = uint32(v)
			}
		} else {
			v, n := protowire.ConsumeBytes(raw)
			if kind != protowire.BytesType || n < 0 || len(v) == 0 || (field != 5 && len(v) != 32) {
				return nil, nil, errExchange
			}
			raw = raw[n:]
			switch field {
			case 3:
				k.IdentityKey = v
			case 4:
				k.EphemeralKey = v
			case 5:
				message = v
			}
		}
	}
	if seen != 0b111110 {
		return nil, nil, errExchange
	}
	return &k, message, nil
}
