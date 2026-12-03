// SPDX-License-Identifier: GPL-3.0-only
package omemo2

// StateBackend binds to an account-scoped, encrypted Android store.
// A missing snapshot returns nil. Commit compares against the revision embedded
// in the snapshot supplied by the caller and rejects stale writers.
type StateBackend interface {
	Load() ([]byte, error)
	Commit(expectedRevision int64, snapshot []byte) error
}
