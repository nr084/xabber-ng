// SPDX-License-Identifier: AGPL-3.0-only

use libsignal_protocol::{
    CiphertextMessageType, DeviceId, GenericSignedPreKey, IdentityKey, IdentityKeyPair, InMemIdentityKeyStore,
    InMemKyberPreKeyStore, InMemPreKeyStore, InMemSessionStore, InMemSignedPreKeyStore,
    KeyPair, KyberPreKeyRecord, KyberPreKeyStore, PreKeySignalMessage, PrivateKey,
    PreKeyBundle, ProtocolAddress, SessionRecord, SessionStore, SignalMessage,
    SignedPreKeyRecord, SignedPreKeyStore, Timestamp, kem, message_decrypt_prekey,
    message_decrypt_signal, message_encrypt, process_prekey_bundle,
};
use std::error::Error;
use std::time::SystemTime;

pub fn address(name: String, device: i32) -> Result<ProtocolAddress, Box<dyn Error>> {
    Ok(ProtocolAddress::new(name, DeviceId::try_from(device)?))
}

pub async fn start(
    private_key: &[u8],
    registration_id: u32,
    local: &ProtocolAddress,
    remote: &ProtocolAddress,
    bundle: &PreKeyBundle,
    key: &[u8],
) -> Result<Vec<u8>, Box<dyn Error>> {
    if key.len() != 32 {
        return Err("invalid message key length".into());
    }
    let identity = identity_pair(private_key)?;
    let mut identities = InMemIdentityKeyStore::new(identity, registration_id);
    let mut sessions = InMemSessionStore::new();
    let mut random = rand::rng();
    let now = SystemTime::now();
    process_prekey_bundle(
        remote, local, &mut sessions, &mut identities, bundle, now, &mut random,
    ).await?;
    let packet = message_encrypt(
        key, remote, local, &mut sessions, &mut identities, now, &mut random,
    ).await?;
    pack(&sessions, remote, packet.serialize()).await
}

fn identity_pair(private_key: &[u8]) -> Result<IdentityKeyPair, Box<dyn Error>> {
    let private = PrivateKey::deserialize(private_key)?;
    Ok(IdentityKeyPair::new(IdentityKey::new(private.public_key()?), private))
}

pub async fn receive_first(
    record: Option<&[u8]>,
    private_key: &[u8],
    signed_private: &[u8],
    kem_seed: [u8; 64],
    local: &ProtocolAddress,
    remote: &ProtocolAddress,
    verified_identity: &[u8],
    packet: &[u8],
) -> Result<Vec<u8>, Box<dyn Error>> {
    let message = PreKeySignalMessage::try_from(packet)?;
    if message.message_version() != 4
        || message.identity_key() != &IdentityKey::decode(verified_identity)?
        || message.pre_key_id().is_some()
        || message.signed_pre_key_id() != 1u32.into()
        || message.kyber_pre_key_id() != Some(1u32.into())
    {
        return Err("prekey message does not match verified Monocles PQ keys".into());
    }

    let identity = identity_pair(private_key)?;
    let mut identities = InMemIdentityKeyStore::new(identity, u32::from(local.device_id()));
    let mut sessions = InMemSessionStore::new();
    if let Some(record) = record {
        let record = SessionRecord::deserialize(record)?;
        if record.local_identity_key_bytes()?.as_slice() != identity.identity_key().serialize().as_ref() {
            return Err("Monocles PQ session has a different local identity".into());
        }
        sessions.store_session(remote, &record).await?;
    }
    let signed_private = PrivateKey::deserialize(signed_private)?;
    let signed_pair = KeyPair::new(signed_private.public_key()?, signed_private);
    let mut signed = InMemSignedPreKeyStore::new();
    let timestamp = Timestamp::from_epoch_millis(0);
    signed.save_signed_pre_key(1u32.into(), &SignedPreKeyRecord::new(
        1u32.into(), timestamp, &signed_pair, &[],
    )).await?;
    let mut kyber = InMemKyberPreKeyStore::new();
    kyber.save_kyber_pre_key(1u32.into(), &KyberPreKeyRecord::new(
        1u32.into(), timestamp, &kem::KeyPair::from_mlkem1024_seed(kem_seed), &[],
    )).await?;
    let key = message_decrypt_prekey(
        &message, remote, local, &mut sessions, &mut identities, &mut InMemPreKeyStore::new(),
        &signed, &mut kyber, &mut rand::rng(),
    ).await?;
    if key.len() != 32 {
        return Err("invalid wrapped key length".into());
    }
    pack(&sessions, remote, &key).await
}

// Each operation starts from a serialized local record. The caller commits the
// returned record only after the outer message has been authenticated.
pub async fn step(
    record: &[u8],
    private_key: &[u8],
    local: &ProtocolAddress,
    remote: &ProtocolAddress,
    input: &[u8],
    decrypt: bool,
) -> Result<Vec<u8>, Box<dyn Error>> {
    let identity = identity_pair(private_key)?;
    let mut identities = InMemIdentityKeyStore::new(identity, u32::from(local.device_id()));
    let mut sessions = InMemSessionStore::new();
    let record = SessionRecord::deserialize(record)?;
    if record.local_identity_key_bytes()?.as_slice() != identity.identity_key().serialize().as_ref() {
        return Err("Monocles PQ session has a different local identity".into());
    }
    sessions.store_session(remote, &record).await?;
    let mut random = rand::rng();
    let output = if decrypt {
        let message = SignalMessage::try_from(input)?;
        let key = message_decrypt_signal(
            &message, remote, local, &mut sessions, &mut identities, &mut random,
        ).await?;
        if key.len() != 32 {
            return Err("invalid wrapped key length".into());
        }
        key
    } else {
        if input.len() != 32 {
            return Err("invalid message key length".into());
        }
        let packet = message_encrypt(
            input, remote, local, &mut sessions, &mut identities, SystemTime::now(), &mut random,
        ).await?;
        let mut output = vec![u8::from(packet.message_type() == CiphertextMessageType::PreKey)];
        output.extend_from_slice(packet.serialize());
        output
    };
    pack(&sessions, remote, &output).await
}

async fn pack(
    sessions: &InMemSessionStore,
    remote: &ProtocolAddress,
    output: &[u8],
) -> Result<Vec<u8>, Box<dyn Error>> {
    let next = sessions.load_session(remote).await?.ok_or("missing updated session")?.serialize()?;
    let mut packed = u32::try_from(next.len())?.to_be_bytes().to_vec();
    packed.extend(next);
    packed.extend_from_slice(output);
    Ok(packed)
}
