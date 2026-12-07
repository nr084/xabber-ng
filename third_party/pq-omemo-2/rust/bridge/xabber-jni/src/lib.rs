// SPDX-License-Identifier: AGPL-3.0-only

use jni::JNIEnv;
use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{JNI_FALSE, JNI_TRUE, jboolean, jbyteArray, jint};
use libsignal_protocol::{IdentityKey, PqIdentityKey, PqSignature, PreKeyBundle, PublicKey, kem};
use std::ptr;

mod session;

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_xabber_android_data_extension_omemo_MonoclesRust_kemPublic(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    seed: JByteArray<'_>,
) -> jbyteArray {
    let result = (|| {
        let seed = env.convert_byte_array(seed)?.try_into().map_err(|_| "invalid KEM seed")?;
        let public = kem::KeyPair::from_mlkem1024_seed(seed).public_key.serialize();
        Ok::<_, Box<dyn std::error::Error>>(env.byte_array_from_slice(&public)?.into_raw())
    })();
    result.unwrap_or_else(|_| {
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/io/IOException", "Unable to restore Monocles PQ public key");
        }
        ptr::null_mut()
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_xabber_android_data_extension_omemo_MonoclesRust_receiveFirst(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    record: JByteArray<'_>,
    private_key: JByteArray<'_>,
    signed_private: JByteArray<'_>,
    kem_seed: JByteArray<'_>,
    local_name: JString<'_>,
    local_device: jint,
    remote_name: JString<'_>,
    remote_device: jint,
    verified_identity: JByteArray<'_>,
    packet: JByteArray<'_>,
) -> jbyteArray {
    let result = (|| {
        let record = if record.is_null() { None } else { Some(env.convert_byte_array(record)?) };
        let local = session::address(env.get_string(&local_name)?.into(), local_device)?;
        let remote = session::address(env.get_string(&remote_name)?.into(), remote_device)?;
        let seed = env.convert_byte_array(kem_seed)?.try_into().map_err(|_| "invalid KEM seed")?;
        let packed = futures::executor::block_on(session::receive_first(
            record.as_deref(), &env.convert_byte_array(private_key)?,
            &env.convert_byte_array(signed_private)?, seed, &local, &remote,
            &env.convert_byte_array(verified_identity)?, &env.convert_byte_array(packet)?,
        ))?;
        Ok::<_, Box<dyn std::error::Error>>(env.byte_array_from_slice(&packed)?.into_raw())
    })();
    result.unwrap_or_else(|_| {
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/io/IOException", "Monocles PQ prekey packet rejected");
        }
        ptr::null_mut()
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_xabber_android_data_extension_omemo_MonoclesRust_startSession(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    private_key: JByteArray<'_>,
    registration_id: jint,
    local_name: JString<'_>,
    local_device: jint,
    remote_name: JString<'_>,
    remote_device: jint,
    identity: JByteArray<'_>,
    signed_id: jint,
    signed_key: JByteArray<'_>,
    signed_signature: JByteArray<'_>,
    prekey_id: jint,
    prekey: JByteArray<'_>,
    kem_id: jint,
    kem_key: JByteArray<'_>,
    kem_signature: JByteArray<'_>,
    pq_identity: JByteArray<'_>,
    pq_signature: JByteArray<'_>,
    binding_signature: JByteArray<'_>,
    kem_binding: JByteArray<'_>,
    key: JByteArray<'_>,
) -> jbyteArray {
    let result = (|| {
        let local = session::address(env.get_string(&local_name)?.into(), local_device)?;
        let remote = session::address(env.get_string(&remote_name)?.into(), remote_device)?;
        let prekey = if prekey.is_null() {
            None
        } else {
            Some(((prekey_id as u32).into(), PublicKey::deserialize(&env.convert_byte_array(prekey)?)?))
        };
        let bundle = PreKeyBundle::new(
            u32::from(remote.device_id()),
            remote.device_id(),
            prekey,
            (signed_id as u32).into(),
            PublicKey::deserialize(&env.convert_byte_array(signed_key)?)?,
            env.convert_byte_array(signed_signature)?,
            (kem_id as u32).into(),
            kem::PublicKey::deserialize(&env.convert_byte_array(kem_key)?)?,
            env.convert_byte_array(kem_signature)?,
            IdentityKey::decode(&env.convert_byte_array(identity)?)?,
        )?.with_pq_identity(
            PqIdentityKey::deserialize(&env.convert_byte_array(pq_identity)?)?,
            PqSignature::deserialize(&env.convert_byte_array(pq_signature)?)?,
            env.convert_byte_array(binding_signature)?,
            env.convert_byte_array(kem_binding)?,
        );
        let packed = futures::executor::block_on(session::start(
            &env.convert_byte_array(private_key)?, registration_id as u32, &local, &remote,
            &bundle, &env.convert_byte_array(key)?,
        ))?;
        Ok::<_, Box<dyn std::error::Error>>(env.byte_array_from_slice(&packed)?.into_raw())
    })();
    result.unwrap_or_else(|_| {
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/io/IOException", "Monocles PQ session setup failed");
        }
        ptr::null_mut()
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_xabber_android_data_extension_omemo_MonoclesRust_verifyIdentitySignature(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    transcript: JByteArray<'_>,
    public_key: JByteArray<'_>,
    signature: JByteArray<'_>,
) -> jboolean {
    let (Ok(transcript), Ok(public_key), Ok(signature)) = (
        env.convert_byte_array(transcript),
        env.convert_byte_array(public_key),
        env.convert_byte_array(signature),
    ) else {
        return JNI_FALSE;
    };
    match (PqIdentityKey::deserialize(&public_key), PqSignature::deserialize(&signature)) {
        (Ok(public_key), Ok(signature)) if public_key.verify(&transcript, &signature) => JNI_TRUE,
        _ => JNI_FALSE,
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_xabber_android_data_extension_omemo_MonoclesRust_stepSession(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    record: JByteArray<'_>,
    private_key: JByteArray<'_>,
    local_name: JString<'_>,
    local_device: jint,
    remote_name: JString<'_>,
    remote_device: jint,
    input: JByteArray<'_>,
    decrypt: jboolean,
) -> jbyteArray {
    let result = (|| {
        let record = env.convert_byte_array(record)?;
        let private_key = env.convert_byte_array(private_key)?;
        let local = session::address(env.get_string(&local_name)?.into(), local_device)?;
        let remote = session::address(env.get_string(&remote_name)?.into(), remote_device)?;
        let input = env.convert_byte_array(input)?;
        let next = futures::executor::block_on(session::step(
            &record, &private_key, &local, &remote, &input, decrypt != JNI_FALSE,
        ))?;
        Ok::<_, Box<dyn std::error::Error>>(env.byte_array_from_slice(&next)?.into_raw())
    })();
    result.unwrap_or_else(|_| {
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/io/IOException", "Monocles PQ session operation failed");
        }
        ptr::null_mut()
    })
}
