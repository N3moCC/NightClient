use base64::Engine;
use chacha20poly1305::aead::{Aead, KeyInit};
use chacha20poly1305::{XChaCha20Poly1305, XNonce};
use fs2::FileExt;
use rand::RngCore;
use rand::rngs::OsRng;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, BTreeSet};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, MutexGuard};
use thiserror::Error;

const SERVICE_NAME: &str = "dev.nightclient.launcher";
const VAULT_VERSION_V1: u32 = 1;
const VAULT_VERSION_V2: u32 = 2;

static VAULT_PROCESS_LOCK: Mutex<()> = Mutex::new(());

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SecretBackend {
    OsKeyring,
    EncryptedVault,
}

#[derive(Debug, Error)]
pub enum SecretError {
    #[error("keyring error: {0}")]
    Keyring(String),
    #[error("vault io error: {0}")]
    Io(#[from] std::io::Error),
    #[error("vault encryption error: {0}")]
    Crypto(String),
}

#[derive(Debug, Serialize, Deserialize, Default)]
struct VaultFile {
    version: u32,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    key_protection: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    key_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    wrapped_key_b64: Option<String>,
    salt_b64: String,
    nonce_b64: String,
    ciphertext_b64: String,
}

#[derive(Debug, Serialize, Deserialize, Default)]
struct VaultPayload {
    entries: BTreeMap<String, String>,
    #[serde(default, skip_serializing_if = "BTreeSet::is_empty")]
    keyring_shadowed: BTreeSet<String>,
}

enum VaultKeyMaterial {
    #[cfg(target_os = "windows")]
    Dpapi {
        master_key: [u8; 32],
        wrapped_key_b64: String,
    },
    #[cfg(not(target_os = "windows"))]
    Keyring {
        key_id: String,
        master_key: [u8; 32],
    },
    #[cfg(not(target_os = "windows"))]
    KeyFile { master_key: [u8; 32] },
}

impl VaultKeyMaterial {
    fn master_key(&self) -> &[u8; 32] {
        match self {
            #[cfg(target_os = "windows")]
            Self::Dpapi { master_key, .. } => master_key,
            #[cfg(not(target_os = "windows"))]
            Self::Keyring { master_key, .. } | Self::KeyFile { master_key } => master_key,
        }
    }

    fn metadata(&self) -> (&'static str, Option<String>, Option<String>) {
        match self {
            #[cfg(target_os = "windows")]
            Self::Dpapi {
                wrapped_key_b64, ..
            } => ("dpapi", None, Some(wrapped_key_b64.clone())),
            #[cfg(not(target_os = "windows"))]
            Self::Keyring { key_id, .. } => ("keyring", Some(key_id.clone()), None),
            #[cfg(not(target_os = "windows"))]
            Self::KeyFile { .. } => ("keyfile", None, None),
        }
    }
}

impl Drop for VaultKeyMaterial {
    fn drop(&mut self) {
        match self {
            #[cfg(target_os = "windows")]
            Self::Dpapi { master_key, .. } => zeroize_bytes(master_key),
            #[cfg(not(target_os = "windows"))]
            Self::Keyring { master_key, .. } | Self::KeyFile { master_key } => {
                zeroize_bytes(master_key);
            }
        }
    }
}

struct LoadedVault {
    payload: VaultPayload,
    key_material: Option<VaultKeyMaterial>,
    needs_migration: bool,
}

impl LoadedVault {
    fn empty() -> Self {
        Self {
            payload: VaultPayload::default(),
            key_material: None,
            needs_migration: false,
        }
    }
}

struct VaultLockGuard {
    file: Option<fs::File>,
    _proc_guard: MutexGuard<'static, ()>,
}

impl Drop for VaultLockGuard {
    fn drop(&mut self) {
        if let Some(ref file) = self.file {
            let _ = FileExt::unlock(file);
        }
    }
}

#[derive(Debug, Clone)]
pub struct SecretStore {
    vault_path: PathBuf,
    prefer_keyring: bool,
}

impl SecretStore {
    pub fn new(vault_path: PathBuf) -> Self {
        Self {
            vault_path,
            prefer_keyring: true,
        }
    }

    pub fn vault_only(vault_path: PathBuf) -> Self {
        Self {
            vault_path,
            prefer_keyring: false,
        }
    }

    pub fn detect_backend(&self) -> SecretBackend {
        if self.prefer_keyring && probe_keyring() {
            SecretBackend::OsKeyring
        } else {
            SecretBackend::EncryptedVault
        }
    }

    pub fn set(&self, key: &str, secret: &str) -> Result<SecretBackend, SecretError> {
        let _lock = acquire_vault_lock(&self.vault_path, true)?;
        if self.prefer_keyring
            && let Ok(entry) = keyring::Entry::new(SERVICE_NAME, key)
            && entry.set_password(secret).is_ok()
        {
            let mut loaded = self.load_vault_state()?;
            let removed_entry = loaded.payload.entries.remove(key).is_some();
            let removed_shadow = loaded.payload.keyring_shadowed.remove(key);
            if removed_entry || removed_shadow {
                self.save_vault_payload(&loaded.payload, &mut loaded.key_material)?;
            }
            return Ok(SecretBackend::OsKeyring);
        }

        let mut loaded = self.load_vault_state()?;
        loaded
            .payload
            .entries
            .insert(key.to_string(), secret.to_string());
        if self.prefer_keyring {
            // Persist shadow marker before attempting OS keyring deletion so a
            // locked keyring or crash never lets a stale keyring entry win get().
            loaded.payload.keyring_shadowed.insert(key.to_string());
        }
        self.save_vault_payload(&loaded.payload, &mut loaded.key_material)?;

        if self.prefer_keyring {
            let cleared_keyring = match keyring::Entry::new(SERVICE_NAME, key) {
                Ok(entry) => matches!(
                    entry.delete_credential(),
                    Ok(()) | Err(keyring::Error::NoEntry)
                ),
                Err(_) => false,
            };
            if cleared_keyring && loaded.payload.keyring_shadowed.remove(key) {
                let _ = self.save_vault_payload(&loaded.payload, &mut loaded.key_material);
            }
        }

        Ok(SecretBackend::EncryptedVault)
    }

    pub fn get(&self, key: &str) -> Result<Option<String>, SecretError> {
        let _lock = acquire_vault_lock(&self.vault_path, false)?;
        let mut loaded = self.load_vault_state()?;
        if loaded.needs_migration {
            let _ = self.save_vault_payload(&loaded.payload, &mut loaded.key_material);
        }

        if self.prefer_keyring && loaded.payload.keyring_shadowed.contains(key) {
            let value = loaded.payload.entries.get(key).cloned();
            if let Ok(entry) = keyring::Entry::new(SERVICE_NAME, key)
                && matches!(
                    entry.delete_credential(),
                    Ok(()) | Err(keyring::Error::NoEntry)
                )
                && loaded.payload.keyring_shadowed.remove(key)
            {
                let _ = self.save_vault_payload(&loaded.payload, &mut loaded.key_material);
            }
            return Ok(value);
        }

        if self.prefer_keyring
            && let Ok(entry) = keyring::Entry::new(SERVICE_NAME, key)
            && let Ok(val) = entry.get_password()
        {
            return Ok(Some(val));
        }

        Ok(loaded.payload.entries.get(key).cloned())
    }

    pub fn delete(&self, key: &str) -> Result<(), SecretError> {
        let _lock = acquire_vault_lock(&self.vault_path, false)?;
        let keyring_cleared = if self.prefer_keyring {
            match keyring::Entry::new(SERVICE_NAME, key) {
                Ok(entry) => matches!(
                    entry.delete_credential(),
                    Ok(()) | Err(keyring::Error::NoEntry)
                ),
                Err(_) => false,
            }
        } else {
            true
        };

        let mut loaded = self.load_vault_state()?;
        let removed_entry = loaded.payload.entries.remove(key).is_some();
        let removed_shadow = keyring_cleared && loaded.payload.keyring_shadowed.remove(key);
        if removed_entry || removed_shadow {
            self.save_vault_payload(&loaded.payload, &mut loaded.key_material)?;
        } else {
            let _ = fs::remove_file(crate::paths::backup_path(&self.vault_path));
        }
        Ok(())
    }

    fn load_vault_state(&self) -> Result<LoadedVault, SecretError> {
        let raw = match fs::read(&self.vault_path) {
            Ok(bytes) => bytes,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(LoadedVault::empty()),
            Err(e) => return Err(SecretError::Io(e)),
        };
        let vault: VaultFile =
            serde_json::from_slice(&raw).map_err(|e| SecretError::Crypto(e.to_string()))?;
        let engine = base64::engine::general_purpose::STANDARD;
        let salt = engine
            .decode(&vault.salt_b64)
            .map_err(|e| SecretError::Crypto(e.to_string()))?;
        let nonce_bytes = engine
            .decode(&vault.nonce_b64)
            .map_err(|e| SecretError::Crypto(e.to_string()))?;
        let ciphertext = engine
            .decode(&vault.ciphertext_b64)
            .map_err(|e| SecretError::Crypto(e.to_string()))?;
        if nonce_bytes.len() != 24 {
            return Err(SecretError::Crypto("invalid vault nonce length".into()));
        }
        let nonce = XNonce::from_slice(&nonce_bytes);

        match vault.version {
            VAULT_VERSION_V2 => {
                let key_protection = vault
                    .key_protection
                    .as_deref()
                    .ok_or_else(|| SecretError::Crypto("missing vault key protection".into()))?;
                let key_mat = load_v2_key_material(&vault, &self.vault_path)?;
                let mut subkey = derive_v2_subkey(
                    key_mat.master_key(),
                    &salt,
                    key_protection,
                    vault.key_id.as_deref(),
                );
                let cipher = XChaCha20Poly1305::new((&subkey).into());
                zeroize_bytes(&mut subkey);
                let mut plaintext = cipher
                    .decrypt(nonce, ciphertext.as_ref())
                    .map_err(|_| SecretError::Crypto("vault decryption failed".into()))?;
                let payload_res = serde_json::from_slice::<VaultPayload>(&plaintext)
                    .map_err(|e| SecretError::Crypto(e.to_string()));
                zeroize_bytes(&mut plaintext);
                let payload = payload_res?;
                Ok(LoadedVault {
                    payload,
                    key_material: Some(key_mat),
                    needs_migration: false,
                })
            }
            VAULT_VERSION_V1 => {
                let mut key = derive_legacy_v1_key(&salt, &self.vault_path);
                let cipher = XChaCha20Poly1305::new((&key).into());
                zeroize_bytes(&mut key);
                let mut plaintext = cipher
                    .decrypt(nonce, ciphertext.as_ref())
                    .map_err(|_| SecretError::Crypto("vault decryption failed".into()))?;
                let entries_res = serde_json::from_slice::<BTreeMap<String, String>>(&plaintext)
                    .map_err(|e| SecretError::Crypto(e.to_string()));
                zeroize_bytes(&mut plaintext);
                let entries = entries_res?;
                Ok(LoadedVault {
                    payload: VaultPayload {
                        entries,
                        keyring_shadowed: BTreeSet::new(),
                    },
                    key_material: None,
                    needs_migration: true,
                })
            }
            other => Err(SecretError::Crypto(format!(
                "unsupported vault version: {other}"
            ))),
        }
    }

    fn save_vault_payload(
        &self,
        payload: &VaultPayload,
        key_material: &mut Option<VaultKeyMaterial>,
    ) -> Result<(), SecretError> {
        let mut salt = [0u8; 32];
        let mut nonce_bytes = [0u8; 24];
        OsRng
            .try_fill_bytes(&mut salt)
            .map_err(|e| SecretError::Crypto(e.to_string()))?;
        OsRng
            .try_fill_bytes(&mut nonce_bytes)
            .map_err(|e| SecretError::Crypto(e.to_string()))?;

        if key_material.is_none() {
            *key_material = Some(create_v2_key_material(
                &self.vault_path,
                self.prefer_keyring,
            )?);
        }
        let key_mat = key_material
            .as_ref()
            .ok_or_else(|| SecretError::Crypto("missing vault key material".into()))?;
        let (key_protection, key_id, wrapped_key_b64) = key_mat.metadata();

        let mut subkey = derive_v2_subkey(
            key_mat.master_key(),
            &salt,
            key_protection,
            key_id.as_deref(),
        );
        let cipher = XChaCha20Poly1305::new((&subkey).into());
        zeroize_bytes(&mut subkey);

        let mut plaintext =
            serde_json::to_vec(payload).map_err(|e| SecretError::Crypto(e.to_string()))?;
        let ciphertext_res = cipher.encrypt(XNonce::from_slice(&nonce_bytes), plaintext.as_ref());
        zeroize_bytes(&mut plaintext);
        let ciphertext =
            ciphertext_res.map_err(|_| SecretError::Crypto("vault encryption failed".into()))?;

        let engine = base64::engine::general_purpose::STANDARD;
        let vault = VaultFile {
            version: VAULT_VERSION_V2,
            key_protection: Some(key_protection.to_string()),
            key_id,
            wrapped_key_b64,
            salt_b64: engine.encode(salt),
            nonce_b64: engine.encode(nonce_bytes),
            ciphertext_b64: engine.encode(ciphertext),
        };
        let bytes =
            serde_json::to_vec_pretty(&vault).map_err(|e| SecretError::Crypto(e.to_string()))?;
        crate::paths::atomic_write_opts(&self.vault_path, &bytes, false, true)?;
        let _ = fs::remove_file(crate::paths::backup_path(&self.vault_path));
        #[cfg(not(target_os = "windows"))]
        if key_protection == "keyring" {
            let _ = fs::remove_file(vault_key_path(&self.vault_path));
        }
        Ok(())
    }
}

fn acquire_vault_lock(
    vault_path: &Path,
    create_parent: bool,
) -> std::io::Result<VaultLockGuard> {
    let proc_guard = VAULT_PROCESS_LOCK
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    let parent = vault_path
        .parent()
        .filter(|p| !p.as_os_str().is_empty());
    if create_parent
        && let Some(dir) = parent
    {
        fs::create_dir_all(dir)?;
    }
    if let Some(dir) = parent
        && !dir.exists()
    {
        return Ok(VaultLockGuard {
            file: None,
            _proc_guard: proc_guard,
        });
    }

    let lock_path = vault_lock_path(vault_path);
    let mut opts = fs::OpenOptions::new();
    opts.read(true).write(true).create(true).truncate(false);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opts.mode(0o600);
    }
    match opts.open(&lock_path) {
        Ok(file) => {
            FileExt::lock_exclusive(&file)?;
            Ok(VaultLockGuard {
                file: Some(file),
                _proc_guard: proc_guard,
            })
        }
        Err(e)
            if !create_parent
                && matches!(
                    e.kind(),
                    std::io::ErrorKind::PermissionDenied
                        | std::io::ErrorKind::ReadOnlyFilesystem
                ) =>
        {
            Ok(VaultLockGuard {
                file: None,
                _proc_guard: proc_guard,
            })
        }
        Err(e) => Err(e),
    }
}

fn vault_lock_path(vault_path: &Path) -> PathBuf {
    let name = vault_path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("vault.enc");
    vault_path.with_file_name(format!(".{name}.lock"))
}

#[cfg(not(target_os = "windows"))]
fn vault_key_path(vault_path: &Path) -> PathBuf {
    let name = vault_path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("vault.enc");
    vault_path.with_file_name(format!(".{name}.key"))
}

#[cfg(not(target_os = "windows"))]
fn format_hex(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX[(b >> 4) as usize] as char);
        out.push(HEX[(b & 0x0F) as usize] as char);
    }
    out
}

#[cfg(target_os = "windows")]
fn load_v2_key_material(
    vault: &VaultFile,
    vault_path: &Path,
) -> Result<VaultKeyMaterial, SecretError> {
    let _ = vault_path;
    match vault.key_protection.as_deref() {
        Some("dpapi") => {
            let wrapped_b64 = vault
                .wrapped_key_b64
                .as_deref()
                .ok_or_else(|| SecretError::Crypto("missing DPAPI wrapped vault key".into()))?;
            let wrapped = base64::engine::general_purpose::STANDARD
                .decode(wrapped_b64)
                .map_err(|e| SecretError::Crypto(e.to_string()))?;
            let mut raw = dpapi::unprotect(&wrapped).map_err(SecretError::Crypto)?;
            if raw.len() != 32 {
                zeroize_bytes(&mut raw);
                return Err(SecretError::Crypto("invalid vault master key length".into()));
            }
            let mut master_key = [0u8; 32];
            master_key.copy_from_slice(&raw);
            zeroize_bytes(&mut raw);
            Ok(VaultKeyMaterial::Dpapi {
                master_key,
                wrapped_key_b64: wrapped_b64.to_string(),
            })
        }
        other => Err(SecretError::Crypto(format!(
            "unsupported vault key protection on Windows: {other:?}"
        ))),
    }
}

#[cfg(not(target_os = "windows"))]
fn load_v2_key_material(
    vault: &VaultFile,
    vault_path: &Path,
) -> Result<VaultKeyMaterial, SecretError> {
    match vault.key_protection.as_deref() {
        Some("keyring") => {
            let key_id = vault
                .key_id
                .as_deref()
                .filter(|s| !s.is_empty())
                .ok_or_else(|| SecretError::Crypto("missing keyring vault key id".into()))?;
            let entry = keyring::Entry::new(SERVICE_NAME, &format!("vault_key:{key_id}"))
                .map_err(|e| SecretError::Keyring(e.to_string()))?;
            let mut encoded = entry
                .get_password()
                .map_err(|e| SecretError::Keyring(e.to_string()))?
                .into_bytes();
            let decoded_res = base64::engine::general_purpose::STANDARD.decode(&encoded);
            zeroize_bytes(&mut encoded);
            let mut raw = decoded_res.map_err(|e| SecretError::Crypto(e.to_string()))?;
            if raw.len() != 32 {
                zeroize_bytes(&mut raw);
                return Err(SecretError::Crypto("invalid vault master key length".into()));
            }
            let mut master_key = [0u8; 32];
            master_key.copy_from_slice(&raw);
            zeroize_bytes(&mut raw);
            Ok(VaultKeyMaterial::Keyring {
                key_id: key_id.to_string(),
                master_key,
            })
        }
        Some("keyfile") => {
            let key_path = vault_key_path(vault_path);
            let mut raw = fs::read(&key_path).map_err(|e| {
                if e.kind() == std::io::ErrorKind::NotFound {
                    SecretError::Crypto("vault key file missing".into())
                } else {
                    SecretError::Io(e)
                }
            })?;
            if raw.len() != 32 {
                zeroize_bytes(&mut raw);
                return Err(SecretError::Crypto("invalid vault key file length".into()));
            }
            let mut master_key = [0u8; 32];
            master_key.copy_from_slice(&raw);
            zeroize_bytes(&mut raw);
            Ok(VaultKeyMaterial::KeyFile { master_key })
        }
        other => Err(SecretError::Crypto(format!(
            "unsupported vault key protection: {other:?}"
        ))),
    }
}

#[cfg(target_os = "windows")]
fn create_v2_key_material(
    vault_path: &Path,
    prefer_keyring: bool,
) -> Result<VaultKeyMaterial, SecretError> {
    let _ = (vault_path, prefer_keyring);
    let mut master_key = [0u8; 32];
    OsRng
        .try_fill_bytes(&mut master_key)
        .map_err(|e| SecretError::Crypto(e.to_string()))?;
    let wrapped = dpapi::protect(&master_key).map_err(|e| {
        zeroize_bytes(&mut master_key);
        SecretError::Crypto(e)
    })?;
    let wrapped_key_b64 = base64::engine::general_purpose::STANDARD.encode(wrapped);
    Ok(VaultKeyMaterial::Dpapi {
        master_key,
        wrapped_key_b64,
    })
}

#[cfg(not(target_os = "windows"))]
fn create_v2_key_material(
    vault_path: &Path,
    prefer_keyring: bool,
) -> Result<VaultKeyMaterial, SecretError> {
    let mut master_key = [0u8; 32];
    OsRng
        .try_fill_bytes(&mut master_key)
        .map_err(|e| SecretError::Crypto(e.to_string()))?;

    if prefer_keyring {
        let mut id_bytes = [0u8; 16];
        OsRng.try_fill_bytes(&mut id_bytes).map_err(|e| {
            zeroize_bytes(&mut master_key);
            SecretError::Crypto(e.to_string())
        })?;
        let key_id = format_hex(&id_bytes);
        let mut encoded = base64::engine::general_purpose::STANDARD
            .encode(master_key)
            .into_bytes();
        let stored_in_keyring = std::str::from_utf8(&encoded)
            .ok()
            .and_then(|s| {
                let entry =
                    keyring::Entry::new(SERVICE_NAME, &format!("vault_key:{key_id}")).ok()?;
                entry.set_password(s).ok()
            })
            .is_some();
        zeroize_bytes(&mut encoded);
        if stored_in_keyring {
            return Ok(VaultKeyMaterial::Keyring { key_id, master_key });
        }
    }

    let key_path = vault_key_path(vault_path);
    if let Err(e) = crate::paths::atomic_write_opts(&key_path, &master_key, false, true) {
        zeroize_bytes(&mut master_key);
        return Err(SecretError::Io(e));
    }
    Ok(VaultKeyMaterial::KeyFile { master_key })
}

fn probe_keyring() -> bool {
    let Ok(entry) = keyring::Entry::new(SERVICE_NAME, "__probe_access__") else {
        return false;
    };
    match entry.get_password() {
        Ok(_) | Err(keyring::Error::NoEntry) => true,
        Err(_) => false,
    }
}

fn derive_v2_subkey(
    master_key: &[u8; 32],
    salt: &[u8],
    key_protection: &str,
    key_id: Option<&str>,
) -> [u8; 32] {
    let mut hasher = Sha256::new();
    hasher.update(b"nightclient-launcher-vault-v2\0");
    hasher.update(master_key);
    hasher.update(salt);
    hasher.update(b"\0");
    hasher.update(key_protection.as_bytes());
    if let Some(id) = key_id {
        hasher.update(b"\0");
        hasher.update(id.as_bytes());
    }
    hasher.finalize().into()
}

/// Legacy v1 key derivation used strictly for read-only migration of existing v1 vaults.
fn derive_legacy_v1_key(salt: &[u8], vault_path: &Path) -> [u8; 32] {
    let mut hasher = Sha256::new();
    hasher.update(b"nightclient-launcher-vault-v1");
    hasher.update(salt);
    if let Ok(mid) = fs::read_to_string("/etc/machine-id") {
        hasher.update(mid.trim().as_bytes());
    }
    if let Ok(user) = std::env::var("USER").or_else(|_| std::env::var("USERNAME")) {
        hasher.update(user.as_bytes());
    }
    hasher.update(vault_path.to_string_lossy().as_bytes());
    hasher.finalize().into()
}

fn zeroize_bytes(buf: &mut [u8]) {
    for b in buf {
        unsafe { std::ptr::write_volatile(b, 0) };
    }
    std::sync::atomic::compiler_fence(std::sync::atomic::Ordering::SeqCst);
}

#[cfg(target_os = "windows")]
mod dpapi {
    use std::ffi::c_void;
    use std::ptr;

    const CRYPTPROTECT_UI_FORBIDDEN: u32 = 0x1;
    const VAULT_DPAPI_ENTROPY: &[u8] = b"nightclient-launcher-vault-v2";

    #[repr(C)]
    struct DataBlob {
        cb_data: u32,
        pb_data: *mut u8,
    }

    #[link(name = "crypt32")]
    unsafe extern "system" {
        fn CryptProtectData(
            p_data_in: *const DataBlob,
            sz_data_descr: *const u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *mut c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;

        fn CryptUnprotectData(
            p_data_in: *const DataBlob,
            ppsz_data_descr: *mut *mut u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *mut c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;
    }

    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn LocalFree(h_mem: *mut c_void) -> *mut c_void;
    }

    pub(super) fn protect(plaintext: &[u8]) -> Result<Vec<u8>, String> {
        let Ok(len) = u32::try_from(plaintext.len()) else {
            return Err("DPAPI input too large".to_string());
        };
        let mut input = plaintext.to_vec();
        let data_in = DataBlob {
            cb_data: len,
            pb_data: input.as_mut_ptr(),
        };
        let mut entropy_buf = VAULT_DPAPI_ENTROPY.to_vec();
        let entropy = DataBlob {
            cb_data: entropy_buf.len() as u32,
            pb_data: entropy_buf.as_mut_ptr(),
        };
        let mut data_out = DataBlob {
            cb_data: 0,
            pb_data: ptr::null_mut(),
        };

        let ok = unsafe {
            CryptProtectData(
                &data_in,
                ptr::null(),
                &entropy,
                ptr::null_mut(),
                ptr::null_mut(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut data_out,
            )
        };
        super::zeroize_bytes(&mut input);
        if ok == 0 || data_out.pb_data.is_null() {
            return Err(format!(
                "DPAPI CryptProtectData failed: {}",
                std::io::Error::last_os_error()
            ));
        }

        let protected =
            unsafe { std::slice::from_raw_parts(data_out.pb_data, data_out.cb_data as usize) }
                .to_vec();
        unsafe {
            LocalFree(data_out.pb_data.cast::<c_void>());
        }
        Ok(protected)
    }

    pub(super) fn unprotect(protected: &[u8]) -> Result<Vec<u8>, String> {
        let Ok(len) = u32::try_from(protected.len()) else {
            return Err("DPAPI ciphertext too large".to_string());
        };
        let mut input = protected.to_vec();
        let data_in = DataBlob {
            cb_data: len,
            pb_data: input.as_mut_ptr(),
        };
        let mut entropy_buf = VAULT_DPAPI_ENTROPY.to_vec();
        let entropy = DataBlob {
            cb_data: entropy_buf.len() as u32,
            pb_data: entropy_buf.as_mut_ptr(),
        };
        let mut data_out = DataBlob {
            cb_data: 0,
            pb_data: ptr::null_mut(),
        };

        let ok = unsafe {
            CryptUnprotectData(
                &data_in,
                ptr::null_mut(),
                &entropy,
                ptr::null_mut(),
                ptr::null_mut(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut data_out,
            )
        };
        if ok == 0 || data_out.pb_data.is_null() {
            return Err(format!(
                "DPAPI CryptUnprotectData failed: {}",
                std::io::Error::last_os_error()
            ));
        }

        let out_slice =
            unsafe { std::slice::from_raw_parts_mut(data_out.pb_data, data_out.cb_data as usize) };
        let plaintext = out_slice.to_vec();
        super::zeroize_bytes(out_slice);
        unsafe {
            LocalFree(data_out.pb_data.cast::<c_void>());
        }
        Ok(plaintext)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encrypted_vault_roundtrip() {
        let dir = tempfile::tempdir().unwrap();
        let store = SecretStore::vault_only(dir.path().join("vault.enc"));
        let backend = store.set("ms_refresh", "super-secret-token").unwrap();
        assert_eq!(backend, SecretBackend::EncryptedVault);
        assert_eq!(
            store.get("ms_refresh").unwrap().as_deref(),
            Some("super-secret-token")
        );
        let raw = fs::read_to_string(dir.path().join("vault.enc")).unwrap();
        assert!(!raw.contains("super-secret-token"));
        store.delete("ms_refresh").unwrap();
        assert_eq!(store.get("ms_refresh").unwrap(), None);
    }

    #[test]
    fn vault_never_creates_backup_and_cleans_legacy_backup() {
        let dir = tempfile::tempdir().unwrap();
        let vault_path = dir.path().join("vault.enc");
        let bak_path = crate::paths::backup_path(&vault_path);
        let store = SecretStore::vault_only(vault_path.clone());

        store.set("acc:mc_access", "tok-1").unwrap();
        store.set("acc:ms_refresh", "refresh-1").unwrap();
        assert!(!bak_path.exists());

        // Simulate a stale legacy vault.enc.bak left from older versions.
        fs::write(&bak_path, b"stale-backup").unwrap();
        store.delete("acc:ms_refresh").unwrap();
        assert!(!bak_path.exists());

        let parsed: VaultFile = serde_json::from_slice(&fs::read(&vault_path).unwrap()).unwrap();
        assert_eq!(parsed.version, VAULT_VERSION_V2);
        assert!(parsed.key_protection.is_some());

        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let vault_mode = fs::metadata(&vault_path).unwrap().permissions().mode() & 0o777;
            assert_eq!(vault_mode, 0o600);
            let key_mode = fs::metadata(vault_key_path(&vault_path))
                .unwrap()
                .permissions()
                .mode()
                & 0o777;
            assert_eq!(key_mode, 0o600);
        }
    }

    #[test]
    fn corrupted_vault_returns_error_instead_of_wiping() {
        let dir = tempfile::tempdir().unwrap();
        let vault_path = dir.path().join("vault.enc");
        let store = SecretStore::vault_only(vault_path.clone());
        store.set("account_a", "secret_a").unwrap();

        let corrupted = b"{not-valid-vault-json";
        fs::write(&vault_path, corrupted).unwrap();

        assert!(store.get("account_a").is_err());
        assert!(store.set("account_b", "secret_b").is_err());
        assert!(store.delete("account_a").is_err());
        assert_eq!(fs::read(&vault_path).unwrap(), corrupted);
    }

    #[test]
    fn concurrent_vault_writes_preserve_all_entries() {
        let dir = tempfile::tempdir().unwrap();
        let vault_path = dir.path().join("vault.enc");

        let mut handles = Vec::new();
        for idx in 0..8 {
            let vp = vault_path.clone();
            handles.push(std::thread::spawn(move || {
                let store = SecretStore::vault_only(vp);
                store
                    .set(&format!("key_{idx}"), &format!("val_{idx}"))
                    .unwrap();
            }));
        }
        for handle in handles {
            handle.join().unwrap();
        }

        let store = SecretStore::vault_only(vault_path);
        for idx in 0..8 {
            assert_eq!(
                store.get(&format!("key_{idx}")).unwrap().as_deref(),
                Some(format!("val_{idx}").as_str())
            );
        }
    }

    #[test]
    fn legacy_v1_vault_migrates_to_v2_and_is_not_legacy_decryptable() {
        let dir = tempfile::tempdir().unwrap();
        let vault_path = dir.path().join("vault.enc");

        let mut salt = [0u8; 32];
        let mut nonce_bytes = [0u8; 24];
        OsRng.fill_bytes(&mut salt);
        OsRng.fill_bytes(&mut nonce_bytes);

        let mut legacy_map = BTreeMap::new();
        legacy_map.insert("legacy_key".to_string(), "legacy_secret".to_string());
        let plaintext = serde_json::to_vec(&legacy_map).unwrap();
        let legacy_key = derive_legacy_v1_key(&salt, &vault_path);
        let ciphertext = XChaCha20Poly1305::new((&legacy_key).into())
            .encrypt(XNonce::from_slice(&nonce_bytes), plaintext.as_ref())
            .unwrap();

        let engine = base64::engine::general_purpose::STANDARD;
        let v1_file = VaultFile {
            version: VAULT_VERSION_V1,
            key_protection: None,
            key_id: None,
            wrapped_key_b64: None,
            salt_b64: engine.encode(salt),
            nonce_b64: engine.encode(nonce_bytes),
            ciphertext_b64: engine.encode(ciphertext),
        };
        fs::write(&vault_path, serde_json::to_vec_pretty(&v1_file).unwrap()).unwrap();

        let store = SecretStore::vault_only(vault_path.clone());
        assert_eq!(
            store.get("legacy_key").unwrap().as_deref(),
            Some("legacy_secret")
        );

        let migrated: VaultFile = serde_json::from_slice(&fs::read(&vault_path).unwrap()).unwrap();
        assert_eq!(migrated.version, VAULT_VERSION_V2);

        // Public-metadata v1 key derivation must NOT decrypt the migrated v2 ciphertext.
        let v2_salt = engine.decode(&migrated.salt_b64).unwrap();
        let v2_nonce = engine.decode(&migrated.nonce_b64).unwrap();
        let v2_ct = engine.decode(&migrated.ciphertext_b64).unwrap();
        let forged_key = derive_legacy_v1_key(&v2_salt, &vault_path);
        let forged_decrypt = XChaCha20Poly1305::new((&forged_key).into())
            .decrypt(XNonce::from_slice(&v2_nonce), v2_ct.as_ref());
        assert!(forged_decrypt.is_err());

        assert_eq!(
            store.get("legacy_key").unwrap().as_deref(),
            Some("legacy_secret")
        );
    }
}
