use crate::config::load_config;
use crate::crash::CrashDiagnosis;
use crate::launch::LaunchStage;
use chrono::{DateTime, Utc};
use nl_java::PerformanceProfile;
use nl_night::{
    NightClientManifest, default_embedded_manifest, evaluate_compatibility,
    remove_all_nightclient_mods,
};
use nl_platform::{LauncherPaths, read_json_with_backup, sanitize_filename, write_json_atomic};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::fs;
use std::io::ErrorKind;
#[cfg(unix)]
use std::os::unix::fs::MetadataExt;
use std::path::{Component, Path, PathBuf};
use uuid::Uuid;

pub const INSTANCE_FILE_NAME: &str = "instance.json";
const MAX_CLONE_COPY_DEPTH: usize = 16;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum LoaderKind {
    #[default]
    Fabric,
    Vanilla,
    Quilt,
    NeoForge,
    Forge,
}

impl LoaderKind {
    pub const ALL: [LoaderKind; 5] = [
        LoaderKind::Fabric,
        LoaderKind::Vanilla,
        LoaderKind::Quilt,
        LoaderKind::NeoForge,
        LoaderKind::Forge,
    ];

    pub fn id(self) -> &'static str {
        match self {
            LoaderKind::Vanilla => "vanilla",
            LoaderKind::Fabric => "fabric",
            LoaderKind::Quilt => "quilt",
            LoaderKind::NeoForge => "neoforge",
            LoaderKind::Forge => "forge",
        }
    }

    pub fn display_name(self) -> &'static str {
        match self {
            LoaderKind::Vanilla => "Vanilla",
            LoaderKind::Fabric => "Fabric",
            LoaderKind::Quilt => "Quilt",
            LoaderKind::NeoForge => "NeoForge",
            LoaderKind::Forge => "Forge",
        }
    }

    pub fn from_id(id: &str) -> Self {
        match id.to_ascii_lowercase().as_str() {
            "fabric" => LoaderKind::Fabric,
            "quilt" => LoaderKind::Quilt,
            "neoforge" => LoaderKind::NeoForge,
            "forge" => LoaderKind::Forge,
            _ => LoaderKind::Vanilla,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum InstanceSort {
    #[default]
    LastPlayed,
    Name,
    Playtime,
}

impl InstanceSort {
    pub const ALL: [InstanceSort; 3] = [
        InstanceSort::LastPlayed,
        InstanceSort::Name,
        InstanceSort::Playtime,
    ];
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct InstanceConfig {
    pub schema_version: u32,
    pub id: String,
    pub name: String,
    pub mc_version: String,
    pub loader: LoaderKind,
    pub loader_version: Option<String>,
    pub group: Option<String>,
    pub created_at: DateTime<Utc>,
    pub last_played_at: Option<DateTime<Utc>>,
    pub playtime_secs: u64,
    pub memory_mb_override: Option<u32>,
    pub java_path_override: Option<String>,
    pub performance_profile_override: Option<PerformanceProfile>,
    pub extra_jvm_args: String,
    pub extra_game_args: String,
    pub nightclient_enabled: bool,
    pub nightclient_shared_profile: bool,
    pub nightclient_pinned_version: Option<String>,
    pub nightclient_managed_jar: Option<String>,
    pub turbo_mode: bool,
    #[serde(default)]
    pub turbo_mode_override: Option<bool>,
}

impl InstanceConfig {
    pub fn effective_turbo_mode(&self, global_default: bool) -> bool {
        self.turbo_mode_override
            .unwrap_or(self.turbo_mode || global_default)
    }
}

impl Default for InstanceConfig {
    fn default() -> Self {
        Self {
            schema_version: 1,
            id: Uuid::new_v4().simple().to_string(),
            name: "New Instance".to_string(),
            mc_version: "1.21.4".to_string(),
            loader: LoaderKind::Fabric,
            loader_version: None,
            group: None,
            created_at: Utc::now(),
            last_played_at: None,
            playtime_secs: 0,
            memory_mb_override: None,
            java_path_override: None,
            performance_profile_override: None,
            extra_jvm_args: String::new(),
            extra_game_args: String::new(),
            nightclient_enabled: true,
            nightclient_shared_profile: true,
            nightclient_pinned_version: None,
            nightclient_managed_jar: None,
            turbo_mode: false,
            turbo_mode_override: None,
        }
    }
}

#[derive(Debug, Clone)]
pub struct InstanceRecord {
    pub config: InstanceConfig,
    pub dir: PathBuf,
    pub mod_count: usize,
    pub resource_pack_count: usize,
    pub shader_count: usize,
    pub screenshot_count: usize,
}

#[derive(Debug, Clone, Default)]
pub enum InstanceStatus {
    #[default]
    Idle,
    Preparing {
        stage: LaunchStage,
        progress: f32,
    },
    Running {
        pid: u32,
        started_at: DateTime<Utc>,
    },
    Stopping,
    Crashed {
        exit_code: Option<i32>,
        diagnosis: CrashDiagnosis,
    },
}

impl InstanceStatus {
    pub fn is_busy(&self) -> bool {
        matches!(
            self,
            InstanceStatus::Preparing { .. }
                | InstanceStatus::Running { .. }
                | InstanceStatus::Stopping
        )
    }
}

#[derive(Debug, Clone)]
pub struct CreateInstanceParams {
    pub name: String,
    pub mc_version: String,
    pub loader: LoaderKind,
    pub loader_version: Option<String>,
    pub group: Option<String>,
    pub nightclient_enabled: bool,
}

pub fn scan_instances(paths: &LauncherPaths) -> Vec<InstanceRecord> {
    let dir = paths.instances_dir();
    let Ok(entries) = fs::read_dir(&dir) else {
        return Vec::new();
    };
    let mut list = Vec::new();
    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_dir() {
            continue;
        }
        let cfg_path = path.join(INSTANCE_FILE_NAME);
        if let Some(config) = read_json_with_backup::<InstanceConfig>(&cfg_path) {
            list.push(build_record(config, path));
        }
    }
    list.sort_by(|a, b| {
        b.config
            .last_played_at
            .cmp(&a.config.last_played_at)
            .then_with(|| b.config.created_at.cmp(&a.config.created_at))
    });
    list
}

pub fn create_instance(
    paths: &LauncherPaths,
    params: CreateInstanceParams,
) -> std::io::Result<InstanceRecord> {
    let trimmed_name = params.name.trim();
    let base_name = sanitize_filename(if trimmed_name.is_empty() {
        &params.mc_version
    } else {
        trimmed_name
    });
    let display_name = if trimmed_name.is_empty() {
        format!("{} {}", params.mc_version, params.loader.display_name())
    } else {
        trimmed_name.to_string()
    };

    let config = InstanceConfig {
        schema_version: 1,
        id: Uuid::new_v4().simple().to_string(),
        name: display_name,
        mc_version: params.mc_version,
        loader: params.loader,
        loader_version: params.loader_version,
        group: params.group.filter(|g| !g.trim().is_empty()),
        created_at: Utc::now(),
        last_played_at: None,
        playtime_secs: 0,
        memory_mb_override: None,
        java_path_override: None,
        performance_profile_override: None,
        extra_jvm_args: String::new(),
        extra_game_args: String::new(),
        nightclient_enabled: params.nightclient_enabled,
        nightclient_shared_profile: true,
        nightclient_pinned_version: None,
        nightclient_managed_jar: None,
        turbo_mode: false,
        turbo_mode_override: None,
    };

    let folder = init_unique_instance_dir(paths, &base_name)?;
    if let Err(err) = save_instance_config(&folder, &config) {
        let _ = fs::remove_dir_all(&folder);
        return Err(err);
    }

    Ok(build_record(config, folder))
}

fn claim_unique_instance_dir(instances_dir: &Path, base_name: &str) -> std::io::Result<PathBuf> {
    let mut candidate = instances_dir.join(base_name);
    let mut suffix = 1u32;
    loop {
        match fs::create_dir(&candidate) {
            Ok(()) => return Ok(candidate),
            Err(err) if err.kind() == ErrorKind::AlreadyExists => {
                suffix = suffix.checked_add(1).ok_or_else(|| {
                    std::io::Error::new(
                        ErrorKind::AlreadyExists,
                        "exhausted unique instance folder suffixes",
                    )
                })?;
                candidate = instances_dir.join(format!("{base_name}-{suffix}"));
            }
            Err(err) => return Err(err),
        }
    }
}

fn init_unique_instance_dir(paths: &LauncherPaths, base_name: &str) -> std::io::Result<PathBuf> {
    let instances_dir = paths.instances_dir();
    fs::create_dir_all(&instances_dir)?;

    let folder = claim_unique_instance_dir(&instances_dir, base_name)?;
    for sub in ["mods", "resourcepacks", "shaderpacks", "screenshots", "config"] {
        if let Err(err) = fs::create_dir_all(folder.join(sub)) {
            let _ = fs::remove_dir_all(&folder);
            return Err(err);
        }
    }
    Ok(folder)
}

pub fn save_instance_config(instance_dir: &Path, config: &InstanceConfig) -> std::io::Result<()> {
    write_json_atomic(&instance_dir.join(INSTANCE_FILE_NAME), config)
}

pub fn delete_instance(instance_dir: &Path) -> std::io::Result<()> {
    if instance_dir.is_dir() {
        fs::remove_dir_all(instance_dir)?;
    }
    Ok(())
}

pub fn rename_instance(
    record: &mut InstanceRecord,
    new_name: &str,
) -> std::io::Result<()> {
    let trimmed = new_name.trim();
    if trimmed.is_empty() {
        return Ok(());
    }
    let mut updated = record.config.clone();
    updated.name = trimmed.to_string();
    save_instance_config(&record.dir, &updated)?;
    record.config = updated;
    Ok(())
}

pub fn switch_instance_loader(
    record: &mut InstanceRecord,
    new_loader: LoaderKind,
    new_loader_version: Option<String>,
) -> std::io::Result<()> {
    let mut updated = record.config.clone();
    updated.loader = new_loader;
    updated.loader_version = new_loader_version;
    save_instance_config(&record.dir, &updated)?;
    record.config = updated;
    Ok(())
}

pub fn clone_instance(
    paths: &LauncherPaths,
    source: &InstanceRecord,
    new_name: String,
    target_mc: Option<String>,
    target_loader: Option<LoaderKind>,
    copy_mods_verbatim: bool,
) -> std::io::Result<InstanceRecord> {
    let mc = target_mc.unwrap_or_else(|| source.config.mc_version.clone());
    let loader = target_loader.unwrap_or(source.config.loader);
    let same_target = mc == source.config.mc_version && loader == source.config.loader;
    let nightclient_enabled = source.config.nightclient_enabled
        && loader == LoaderKind::Fabric
        && is_nightclient_mc_supported(paths, &mc);

    let trimmed_name = new_name.trim();
    let base_name = sanitize_filename(if trimmed_name.is_empty() {
        &mc
    } else {
        trimmed_name
    });
    let display_name = if trimmed_name.is_empty() {
        format!("{mc} {}", loader.display_name())
    } else {
        trimmed_name.to_string()
    };

    let config = InstanceConfig {
        schema_version: 1,
        id: Uuid::new_v4().simple().to_string(),
        name: display_name,
        mc_version: mc,
        loader,
        loader_version: if same_target {
            source.config.loader_version.clone()
        } else {
            None
        },
        group: source.config.group.clone().filter(|g| !g.trim().is_empty()),
        created_at: Utc::now(),
        last_played_at: None,
        playtime_secs: 0,
        memory_mb_override: source.config.memory_mb_override,
        java_path_override: source.config.java_path_override.clone(),
        performance_profile_override: source.config.performance_profile_override,
        extra_jvm_args: source.config.extra_jvm_args.clone(),
        extra_game_args: source.config.extra_game_args.clone(),
        nightclient_enabled,
        nightclient_shared_profile: source.config.nightclient_shared_profile,
        nightclient_pinned_version: source.config.nightclient_pinned_version.clone(),
        nightclient_managed_jar: if nightclient_enabled && copy_mods_verbatim {
            source.config.nightclient_managed_jar.clone()
        } else {
            None
        },
        turbo_mode: source.config.turbo_mode,
        turbo_mode_override: source.config.turbo_mode_override,
    };

    let folder = init_unique_instance_dir(paths, &base_name)?;

    if let Err(err) = populate_cloned_instance(
        source,
        &folder,
        &config,
        copy_mods_verbatim,
        nightclient_enabled,
    ) {
        let _ = fs::remove_dir_all(&folder);
        return Err(err);
    }

    Ok(build_record(config, folder))
}

fn populate_cloned_instance(
    source: &InstanceRecord,
    folder: &Path,
    config: &InstanceConfig,
    copy_mods_verbatim: bool,
    nightclient_enabled: bool,
) -> std::io::Result<()> {
    for file in ["options.txt", "servers.dat"] {
        let src = source.dir.join(file);
        match fs::symlink_metadata(&src) {
            Ok(meta) if !meta.file_type().is_symlink() && meta.file_type().is_file() => {
                copy_file_preserving_mtime(&src, &folder.join(file), &meta)?;
            }
            Ok(_) => {}
            Err(err) if err.kind() == ErrorKind::NotFound => {}
            Err(err) => return Err(err),
        }
    }

    let mut copy_ctx = CopyContext::new(&source.dir, folder);

    let mut dirs = vec!["saves", "config", "resourcepacks", "shaderpacks"];
    if copy_mods_verbatim {
        dirs.push("mods");
    }
    for sub in dirs {
        let src = source.dir.join(sub);
        match fs::symlink_metadata(&src) {
            Ok(meta) if !meta.file_type().is_symlink() && meta.file_type().is_dir() => {
                copy_dir_recursive(&src, &folder.join(sub), 0, &mut copy_ctx)?;
            }
            Ok(_) => {}
            Err(err) if err.kind() == ErrorKind::NotFound => {}
            Err(err) => return Err(err),
        }
    }

    if copy_mods_verbatim && !nightclient_enabled {
        let managed = source
            .config
            .nightclient_managed_jar
            .as_deref()
            .filter(|n| is_safe_single_filename(n));
        remove_all_nightclient_mods(folder, managed);
    }

    save_instance_config(folder, config)?;
    Ok(())
}

fn is_nightclient_mc_supported(paths: &LauncherPaths, mc_version: &str) -> bool {
    let manifest =
        read_json_with_backup::<NightClientManifest>(&paths.nightclient_manifest_cache())
            .unwrap_or_else(default_embedded_manifest);
    let channel = load_config(paths).nightclient_channel;
    evaluate_compatibility(
        &manifest,
        channel,
        mc_version,
        LoaderKind::Fabric.id(),
        None,
    )
    .is_mc_supported()
}

fn is_safe_single_filename(name: &str) -> bool {
    if name.is_empty() || name.contains(['/', '\\']) {
        return false;
    }
    let mut comps = Path::new(name).components();
    matches!(comps.next(), Some(Component::Normal(_))) && comps.next().is_none()
}

struct CopyContext {
    src_root_canon: Option<PathBuf>,
    dst_root_canon: Option<PathBuf>,
    active_ancestors: HashSet<PathBuf>,
    #[cfg(unix)]
    dst_root_id: Option<(u64, u64)>,
    #[cfg(unix)]
    active_inodes: HashSet<(u64, u64)>,
}

impl CopyContext {
    fn new(src_root: &Path, dst_root: &Path) -> Self {
        let src_root_canon = fs::canonicalize(src_root).ok();
        let dst_root_canon = fs::canonicalize(dst_root).ok();
        let mut active_ancestors = HashSet::new();
        if let Some(p) = &src_root_canon {
            active_ancestors.insert(p.clone());
        }
        #[cfg(unix)]
        let dst_root_id = fs::metadata(dst_root).ok().map(|m| (m.dev(), m.ino()));
        #[cfg(unix)]
        let mut active_inodes = HashSet::new();
        #[cfg(unix)]
        if let Ok(m) = fs::metadata(src_root) {
            active_inodes.insert((m.dev(), m.ino()));
        }
        Self {
            src_root_canon,
            dst_root_canon,
            active_ancestors,
            #[cfg(unix)]
            dst_root_id,
            #[cfg(unix)]
            active_inodes,
        }
    }
}

fn copy_file_preserving_mtime(
    src: &Path,
    dst: &Path,
    src_meta: &fs::Metadata,
) -> std::io::Result<()> {
    fs::copy(src, dst)?;
    if let Ok(mtime) = src_meta.modified()
        && let Ok(file) = fs::OpenOptions::new().write(true).open(dst)
    {
        let _ = file.set_modified(mtime);
    }
    Ok(())
}

fn copy_dir_recursive(
    src: &Path,
    dst: &Path,
    depth: usize,
    ctx: &mut CopyContext,
) -> std::io::Result<()> {
    if depth > MAX_CLONE_COPY_DEPTH {
        tracing::warn!(
            "Skipping directory exceeding max clone depth ({MAX_CLONE_COPY_DEPTH}): {}",
            src.display()
        );
        return Ok(());
    }

    let src_meta = fs::symlink_metadata(src)?;
    if src_meta.file_type().is_symlink() || !src_meta.file_type().is_dir() {
        return Ok(());
    }

    #[cfg(unix)]
    let dir_id = (src_meta.dev(), src_meta.ino());
    #[cfg(unix)]
    if ctx.dst_root_id == Some(dir_id) || !ctx.active_inodes.insert(dir_id) {
        tracing::warn!(
            "Skipping cyclic or destination directory during clone: {}",
            src.display()
        );
        return Ok(());
    }

    let tracked_canon = match fs::canonicalize(src) {
        Ok(c) => {
            let overlaps_dst = ctx
                .dst_root_canon
                .as_ref()
                .is_some_and(|d| c.starts_with(d) || d.starts_with(&c));
            let escapes_src = ctx
                .src_root_canon
                .as_ref()
                .is_some_and(|s| !c.starts_with(s));
            if overlaps_dst || escapes_src || !ctx.active_ancestors.insert(c.clone()) {
                #[cfg(unix)]
                ctx.active_inodes.remove(&dir_id);
                tracing::warn!(
                    "Skipping unsafe or cyclic directory during clone: {}",
                    src.display()
                );
                return Ok(());
            }
            Some(c)
        }
        Err(_) => None,
    };

    let res = copy_dir_entries(src, dst, depth, ctx);

    if let Some(c) = tracked_canon {
        ctx.active_ancestors.remove(&c);
    }
    #[cfg(unix)]
    ctx.active_inodes.remove(&dir_id);

    res
}

fn copy_dir_entries(
    src: &Path,
    dst: &Path,
    depth: usize,
    ctx: &mut CopyContext,
) -> std::io::Result<()> {
    fs::create_dir_all(dst)?;
    for entry in fs::read_dir(src)? {
        let entry = entry?;
        let p = entry.path();
        let meta = fs::symlink_metadata(&p)?;
        let ft = meta.file_type();
        if ft.is_symlink() {
            continue;
        }
        let target = dst.join(entry.file_name());
        if ft.is_dir() {
            copy_dir_recursive(&p, &target, depth + 1, ctx)?;
        } else if ft.is_file() {
            copy_file_preserving_mtime(&p, &target, &meta)?;
        }
    }
    Ok(())
}

fn build_record(config: InstanceConfig, dir: PathBuf) -> InstanceRecord {
    let mod_count = count_matching(&dir.join("mods"), |n| {
        let l = n.to_ascii_lowercase();
        !l.starts_with('.') && (l.ends_with(".jar") || l.ends_with(".jar.disabled"))
    });
    let resource_pack_count = count_matching(&dir.join("resourcepacks"), |n| !n.starts_with('.'));
    let shader_count = count_matching(&dir.join("shaderpacks"), |n| !n.starts_with('.'));
    let screenshot_count = count_matching(&dir.join("screenshots"), |n| {
        let l = n.to_ascii_lowercase();
        l.ends_with(".png") || l.ends_with(".jpg") || l.ends_with(".jpeg") || l.ends_with(".webp")
    });
    InstanceRecord {
        config,
        dir,
        mod_count,
        resource_pack_count,
        shader_count,
        screenshot_count,
    }
}

fn count_matching(dir: &Path, pred: impl Fn(&str) -> bool) -> usize {
    let Ok(entries) = fs::read_dir(dir) else {
        return 0;
    };
    entries
        .flatten()
        .filter(|e| {
            e.file_name()
                .to_str()
                .map(&pred)
                .unwrap_or(false)
        })
        .count()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::sync::{Arc, Barrier};
    use std::thread;

    fn make_mod_jar(path: &Path, mod_id: &str) {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent).unwrap();
        }
        let f = fs::File::create(path).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        zw.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default())
            .unwrap();
        zw.write_all(format!(r#"{{"schemaVersion":1,"id":"{mod_id}"}}"#).as_bytes())
            .unwrap();
        zw.finish().unwrap();
    }

    #[test]
    fn create_instance_claims_unique_dirs_concurrently_and_skips_dangling_symlink() {
        let tmp = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(tmp.path().to_path_buf());
        paths.ensure_all().unwrap();

        #[cfg(unix)]
        std::os::unix::fs::symlink(
            tmp.path().join("does-not-exist"),
            paths.instances_dir().join("SharedPack"),
        )
        .unwrap();

        let n = 6usize;
        let barrier = Arc::new(Barrier::new(n));
        let mut handles = Vec::with_capacity(n);
        for _ in 0..n {
            let p = paths.clone();
            let b = Arc::clone(&barrier);
            handles.push(thread::spawn(move || {
                b.wait();
                create_instance(
                    &p,
                    CreateInstanceParams {
                        name: "SharedPack".to_string(),
                        mc_version: "1.21.4".to_string(),
                        loader: LoaderKind::Fabric,
                        loader_version: None,
                        group: None,
                        nightclient_enabled: false,
                    },
                )
                .unwrap()
            }));
        }

        let mut dirs = HashSet::new();
        let mut ids = HashSet::new();
        for h in handles {
            let rec = h.join().unwrap();
            assert!(dirs.insert(rec.dir.clone()));
            assert!(ids.insert(rec.config.id.clone()));
            let on_disk: InstanceConfig =
                read_json_with_backup(&rec.dir.join(INSTANCE_FILE_NAME)).unwrap();
            assert_eq!(on_disk.id, rec.config.id);
        }
        assert_eq!(dirs.len(), n);
        #[cfg(unix)]
        assert!(!dirs.contains(&paths.instances_dir().join("SharedPack")));
    }

    #[test]
    fn rename_and_switch_loader_do_not_mutate_in_memory_state_on_save_failure() {
        let tmp = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(tmp.path().to_path_buf());
        paths.ensure_all().unwrap();

        let mut rec = create_instance(
            &paths,
            CreateInstanceParams {
                name: "Original".to_string(),
                mc_version: "1.21.4".to_string(),
                loader: LoaderKind::Fabric,
                loader_version: Some("0.19.5".to_string()),
                group: None,
                nightclient_enabled: true,
            },
        )
        .unwrap();

        let cfg_path = rec.dir.join(INSTANCE_FILE_NAME);
        fs::remove_file(&cfg_path).unwrap();
        fs::create_dir(&cfg_path).unwrap();

        assert!(rename_instance(&mut rec, "Renamed").is_err());
        assert_eq!(rec.config.name, "Original");

        assert!(
            switch_instance_loader(&mut rec, LoaderKind::Forge, Some("47.3.0".to_string())).is_err()
        );
        assert_eq!(rec.config.loader, LoaderKind::Fabric);
        assert_eq!(rec.config.loader_version.as_deref(), Some("0.19.5"));
    }

    #[test]
    fn clone_instance_disables_nightclient_on_unsupported_mc_and_strips_jars_when_disabled() {
        let tmp = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(tmp.path().to_path_buf());
        paths.ensure_all().unwrap();

        let mut source = create_instance(
            &paths,
            CreateInstanceParams {
                name: "Main".to_string(),
                mc_version: "1.21.4".to_string(),
                loader: LoaderKind::Fabric,
                loader_version: Some("0.19.5".to_string()),
                group: None,
                nightclient_enabled: true,
            },
        )
        .unwrap();
        source.config.nightclient_managed_jar = Some("NightClient-1.5.0.jar".to_string());
        save_instance_config(&source.dir, &source.config).unwrap();

        make_mod_jar(&source.dir.join("mods/NightClient-1.5.0.jar"), "nightclient");
        make_mod_jar(&source.dir.join("mods/extra-nc.jar"), "nightclient");
        fs::write(source.dir.join("mods/.nightclient-managed.jar"), b"legacy").unwrap();
        make_mod_jar(&source.dir.join("mods/sodium.jar"), "sodium");

        let unsupported_mc = clone_instance(
            &paths,
            &source,
            "Fabric 1.20.1".to_string(),
            Some("1.20.1".to_string()),
            Some(LoaderKind::Fabric),
            true,
        )
        .unwrap();
        assert!(!unsupported_mc.config.nightclient_enabled);
        assert!(unsupported_mc.config.nightclient_managed_jar.is_none());
        assert!(!unsupported_mc.dir.join("mods/NightClient-1.5.0.jar").exists());
        assert!(!unsupported_mc.dir.join("mods/extra-nc.jar").exists());
        assert!(!unsupported_mc.dir.join("mods/.nightclient-managed.jar").exists());
        assert!(unsupported_mc.dir.join("mods/sodium.jar").is_file());

        let quilt_clone = clone_instance(
            &paths,
            &source,
            "Quilt Clone".to_string(),
            Some("1.21.4".to_string()),
            Some(LoaderKind::Quilt),
            true,
        )
        .unwrap();
        assert!(!quilt_clone.config.nightclient_enabled);
        assert!(quilt_clone.config.nightclient_managed_jar.is_none());
        assert!(!quilt_clone.dir.join("mods/NightClient-1.5.0.jar").exists());
        assert!(!quilt_clone.dir.join("mods/extra-nc.jar").exists());
        assert!(quilt_clone.dir.join("mods/sodium.jar").is_file());

        let migrated_fabric = clone_instance(
            &paths,
            &source,
            "Fabric 1.21.8".to_string(),
            Some("1.21.8".to_string()),
            Some(LoaderKind::Fabric),
            false,
        )
        .unwrap();
        assert!(migrated_fabric.config.nightclient_enabled);
        assert!(migrated_fabric.config.nightclient_managed_jar.is_none());
    }

    #[test]
    fn clone_instance_preserves_overrides_and_isolated_profile() {
        let tmp = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(tmp.path().to_path_buf());
        paths.ensure_all().unwrap();

        let mut source = create_instance(
            &paths,
            CreateInstanceParams {
                name: "Custom".to_string(),
                mc_version: "1.21.4".to_string(),
                loader: LoaderKind::Fabric,
                loader_version: Some("0.19.5".to_string()),
                group: Some("PvP".to_string()),
                nightclient_enabled: true,
            },
        )
        .unwrap();
        source.config.memory_mb_override = Some(6144);
        source.config.java_path_override = Some("/opt/jdk21/bin/java".to_string());
        source.config.performance_profile_override = Some(PerformanceProfile::PeakFps);
        source.config.extra_jvm_args = "-XX:+UseZGC".to_string();
        source.config.extra_game_args = "--width 1280".to_string();
        source.config.nightclient_shared_profile = false;
        source.config.nightclient_pinned_version = Some("1.5.0".to_string());
        source.config.nightclient_managed_jar = Some("NightClient-1.5.0.jar".to_string());
        source.config.turbo_mode = true;
        save_instance_config(&source.dir, &source.config).unwrap();

        fs::create_dir_all(source.dir.join("config/nightclient")).unwrap();
        fs::write(source.dir.join("config/nightclient/settings.json"), b"{}").unwrap();

        let cloned = clone_instance(&paths, &source, "Custom Copy".to_string(), None, None, true)
            .unwrap();
        assert_ne!(cloned.config.id, source.config.id);
        assert_eq!(cloned.config.memory_mb_override, Some(6144));
        assert_eq!(
            cloned.config.java_path_override.as_deref(),
            Some("/opt/jdk21/bin/java")
        );
        assert_eq!(
            cloned.config.performance_profile_override,
            Some(PerformanceProfile::PeakFps)
        );
        assert_eq!(cloned.config.extra_jvm_args, "-XX:+UseZGC");
        assert_eq!(cloned.config.extra_game_args, "--width 1280");
        assert!(!cloned.config.nightclient_shared_profile);
        assert_eq!(
            cloned.config.nightclient_pinned_version.as_deref(),
            Some("1.5.0")
        );
        assert_eq!(
            cloned.config.nightclient_managed_jar.as_deref(),
            Some("NightClient-1.5.0.jar")
        );
        assert!(cloned.config.turbo_mode);
        assert!(cloned.dir.join("config/nightclient/settings.json").is_file());

        let persisted: InstanceConfig =
            read_json_with_backup(&cloned.dir.join(INSTANCE_FILE_NAME)).unwrap();
        assert_eq!(persisted.memory_mb_override, Some(6144));
        assert!(!persisted.nightclient_shared_profile);
        assert_eq!(
            persisted.nightclient_managed_jar.as_deref(),
            Some("NightClient-1.5.0.jar")
        );
        assert!(persisted.turbo_mode);
    }

    #[test]
    fn copy_dir_recursive_propagates_errors_and_clone_cleans_up() {
        let tmp = tempfile::tempdir().unwrap();
        let src_root = tmp.path().join("src_root");
        let dst_root = tmp.path().join("dst_root");
        let src_dir = src_root.join("saves");
        let dst_file = dst_root.join("saves");
        fs::create_dir_all(&src_dir).unwrap();
        fs::create_dir_all(&dst_root).unwrap();
        fs::write(src_dir.join("a.txt"), b"hello").unwrap();
        fs::write(&dst_file, b"blocker").unwrap();

        let mut ctx = CopyContext::new(&src_root, &dst_root);
        assert!(copy_dir_recursive(&src_dir, &dst_file, 0, &mut ctx).is_err());

        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;

            let paths = LauncherPaths::new(tmp.path().join("launcher"));
            paths.ensure_all().unwrap();
            let source = create_instance(
                &paths,
                CreateInstanceParams {
                    name: "Locked".to_string(),
                    mc_version: "1.21.4".to_string(),
                    loader: LoaderKind::Fabric,
                    loader_version: None,
                    group: None,
                    nightclient_enabled: false,
                },
            )
            .unwrap();
            let lock_file = source.dir.join("saves/world1/session.lock");
            fs::create_dir_all(lock_file.parent().unwrap()).unwrap();
            fs::write(&lock_file, b"lock").unwrap();
            fs::set_permissions(&lock_file, fs::Permissions::from_mode(0o000)).unwrap();

            if fs::read(&lock_file).is_err() {
                let res =
                    clone_instance(&paths, &source, "Locked Copy".to_string(), None, None, false);
                assert!(res.is_err());
                assert_eq!(
                    fs::read_dir(paths.instances_dir())
                        .unwrap()
                        .flatten()
                        .count(),
                    1
                );
            }
            let _ = fs::set_permissions(&lock_file, fs::Permissions::from_mode(0o644));
        }
    }

    #[test]
    fn copy_dir_recursive_skips_symlinks_and_enforces_depth_limit() {
        let tmp = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(tmp.path().join("launcher"));
        paths.ensure_all().unwrap();

        let source = create_instance(
            &paths,
            CreateInstanceParams {
                name: "SymlinkTest".to_string(),
                mc_version: "1.21.4".to_string(),
                loader: LoaderKind::Fabric,
                loader_version: None,
                group: None,
                nightclient_enabled: false,
            },
        )
        .unwrap();

        fs::create_dir_all(source.dir.join("saves/world1")).unwrap();
        fs::write(source.dir.join("saves/world1/level.dat"), b"world").unwrap();

        let mut deep = source.dir.join("config");
        for i in 0..=(MAX_CLONE_COPY_DEPTH + 4) {
            deep = deep.join(format!("d{i}"));
        }
        fs::create_dir_all(&deep).unwrap();
        fs::write(deep.join("too_deep.txt"), b"deep").unwrap();

        #[cfg(unix)]
        {
            let outside_dir = tmp.path().join("outside");
            fs::create_dir_all(&outside_dir).unwrap();
            fs::write(outside_dir.join("secret.txt"), b"secret").unwrap();
            let outside_file = tmp.path().join("outside.txt");
            fs::write(&outside_file, b"outside").unwrap();

            std::os::unix::fs::symlink("..", source.dir.join("saves/loop_parent")).unwrap();
            std::os::unix::fs::symlink(
                paths.instances_dir(),
                source.dir.join("saves/loop_instances"),
            )
            .unwrap();
            std::os::unix::fs::symlink(
                tmp.path().join("nonexistent"),
                source.dir.join("saves/dangling"),
            )
            .unwrap();
            fs::remove_dir(source.dir.join("resourcepacks")).unwrap();
            std::os::unix::fs::symlink(&outside_dir, source.dir.join("resourcepacks")).unwrap();
            std::os::unix::fs::symlink(&outside_file, source.dir.join("options.txt")).unwrap();
        }

        let cloned = clone_instance(
            &paths,
            &source,
            "SymlinkTest Copy".to_string(),
            None,
            None,
            false,
        )
        .unwrap();

        assert!(cloned.dir.join("saves/world1/level.dat").is_file());

        let mut cloned_deep = cloned.dir.join("config");
        for i in 0..=(MAX_CLONE_COPY_DEPTH + 4) {
            cloned_deep = cloned_deep.join(format!("d{i}"));
        }
        assert!(!cloned_deep.join("too_deep.txt").exists());

        #[cfg(unix)]
        {
            assert!(!cloned.dir.join("saves/loop_parent").exists());
            assert!(!cloned.dir.join("saves/loop_instances").exists());
            assert!(!cloned.dir.join("saves/dangling").exists());
            assert!(!cloned.dir.join("resourcepacks/secret.txt").exists());
            assert!(!cloned.dir.join("options.txt").exists());
        }
    }

    #[test]
    fn effective_turbo_mode_supports_legacy_and_explicit_opt_out() {
        let legacy_off: InstanceConfig =
            serde_json::from_str(r#"{"turbo_mode":false}"#).unwrap();
        assert_eq!(legacy_off.turbo_mode_override, None);
        assert!(!legacy_off.effective_turbo_mode(false));
        assert!(legacy_off.effective_turbo_mode(true));

        let legacy_on: InstanceConfig =
            serde_json::from_str(r#"{"turbo_mode":true}"#).unwrap();
        assert_eq!(legacy_on.turbo_mode_override, None);
        assert!(legacy_on.effective_turbo_mode(false));
        assert!(legacy_on.effective_turbo_mode(true));

        let opt_out = InstanceConfig {
            turbo_mode: false,
            turbo_mode_override: Some(false),
            ..InstanceConfig::default()
        };
        assert!(!opt_out.effective_turbo_mode(false));
        assert!(!opt_out.effective_turbo_mode(true));

        let opt_in = InstanceConfig {
            turbo_mode: true,
            turbo_mode_override: Some(true),
            ..InstanceConfig::default()
        };
        assert!(opt_in.effective_turbo_mode(false));
        assert!(opt_in.effective_turbo_mode(true));

        let tmp = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(tmp.path().to_path_buf());
        paths.ensure_all().unwrap();
        let mut source = create_instance(
            &paths,
            CreateInstanceParams {
                name: "OptOut".to_string(),
                mc_version: "1.21.4".to_string(),
                loader: LoaderKind::Fabric,
                loader_version: None,
                group: None,
                nightclient_enabled: true,
            },
        )
        .unwrap();
        source.config.turbo_mode = false;
        source.config.turbo_mode_override = Some(false);
        save_instance_config(&source.dir, &source.config).unwrap();

        let cloned =
            clone_instance(&paths, &source, "OptOut Copy".to_string(), None, None, false)
                .unwrap();
        assert_eq!(cloned.config.turbo_mode_override, Some(false));
        assert!(!cloned.config.effective_turbo_mode(true));
    }
}
