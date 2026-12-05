use crate::instance::{
    CreateInstanceParams, InstanceRecord, LoaderKind, create_instance, delete_instance,
};
use crate::nbt_servers::read_servers_dat;
use nl_platform::LauncherPaths;
use serde::Deserialize;
use std::collections::BTreeSet;
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};

const SENSITIVE_FILENAMES: &[&str] = &[
    "accounts.json",
    "launcher_accounts.json",
    "launcher_accounts_microsoft_store.json",
    "launcher_profiles.json",
    "tlauncherprofiles.json",
    "tlauncher-2.0.properties",
    "usercache.json",
    "realms_persistence.json",
    "app.db",
    "app.db-wal",
    "app.db-shm",
    "vault.enc",
    "launcher_msa_credentials.bin",
    "launcher_entitlements.json",
    "credentials.json",
    "tokens.json",
    "session.json",
];

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub enum ExternalLauncherKind {
    PrismLauncher,
    ModrinthApp,
    TLauncher,
    LegacyLauncher,
    LunarClient,
    OfficialMinecraft,
    CustomFolder,
}

impl ExternalLauncherKind {
    pub fn display_name(self) -> &'static str {
        match self {
            Self::PrismLauncher => "Prism Launcher",
            Self::ModrinthApp => "Modrinth App",
            Self::TLauncher => "TLauncher",
            Self::LegacyLauncher => "Legacy Launcher",
            Self::LunarClient => "Lunar Client",
            Self::OfficialMinecraft => "Minecraft Launcher",
            Self::CustomFolder => "Custom Folder",
        }
    }

    pub fn id(self) -> &'static str {
        match self {
            Self::PrismLauncher => "prism",
            Self::ModrinthApp => "modrinth",
            Self::TLauncher => "tlauncher",
            Self::LegacyLauncher => "legacy",
            Self::LunarClient => "lunar",
            Self::OfficialMinecraft => "official",
            Self::CustomFolder => "custom",
        }
    }
}

#[derive(Debug, Clone)]
pub struct DetectedProfile {
    pub id: String,
    pub launcher: ExternalLauncherKind,
    pub name: String,
    pub mc_version: String,
    pub loader: LoaderKind,
    pub loader_version: Option<String>,
    pub game_dir: PathBuf,
    pub mod_count: usize,
    pub resourcepack_count: usize,
    pub shader_count: usize,
    pub server_count: usize,
    pub world_count: usize,
    pub screenshot_count: usize,
    pub has_options_txt: bool,
    pub has_config_dir: bool,
    pub proprietary_hud_notice: bool,
}

#[derive(Debug, Clone)]
pub struct DetectedLauncher {
    pub kind: ExternalLauncherKind,
    pub root_dir: PathBuf,
    pub profiles: Vec<DetectedProfile>,
}

#[derive(Debug, Clone)]
pub struct MigrationSelection {
    pub custom_name: String,
    pub copy_mods: bool,
    pub copy_config: bool,
    pub copy_resourcepacks: bool,
    pub copy_shaderpacks: bool,
    pub copy_options_txt: bool,
    pub copy_servers_dat: bool,
    pub copy_saves: bool,
    pub copy_screenshots: bool,
    pub enable_nightclient: bool,
}

impl Default for MigrationSelection {
    fn default() -> Self {
        Self {
            custom_name: String::new(),
            copy_mods: true,
            copy_config: true,
            copy_resourcepacks: true,
            copy_shaderpacks: true,
            copy_options_txt: true,
            copy_servers_dat: true,
            copy_saves: false,
            copy_screenshots: false,
            enable_nightclient: true,
        }
    }
}

#[derive(Debug, Clone, Default)]
pub struct MigrationResult {
    pub instance_id: String,
    pub instance_name: String,
    pub files_copied: usize,
    pub bytes_copied: u64,
    pub skipped_nightclient_duplicates: usize,
}

#[derive(Debug, Clone, Default)]
pub struct MigrationSearchRoots {
    pub prism_roots: Vec<PathBuf>,
    pub modrinth_roots: Vec<PathBuf>,
    pub tlauncher_dot_dirs: Vec<PathBuf>,
    pub minecraft_dirs: Vec<PathBuf>,
    pub legacy_game_dirs: Vec<PathBuf>,
    pub lunar_dirs: Vec<PathBuf>,
}

impl MigrationSearchRoots {
    pub fn from_base_dirs(home: Option<&Path>, roaming: Option<&Path>, local: Option<&Path>) -> Self {
        Self::from_base_dirs_with_xdg(home, roaming, local, None, None)
    }

    fn from_base_dirs_with_xdg(
        home: Option<&Path>,
        roaming: Option<&Path>,
        local: Option<&Path>,
        xdg_data_override: Option<&Path>,
        xdg_config_override: Option<&Path>,
    ) -> Self {
        let mut roots = Self::default();

        if let Some(roam) = roaming {
            roots.prism_roots.push(roam.join("PrismLauncher"));
            roots.prism_roots.push(roam.join("PolyMC"));
            roots.modrinth_roots.push(roam.join("ModrinthApp"));
            roots.modrinth_roots.push(roam.join("com.modrinth.theseus"));
            roots.tlauncher_dot_dirs.push(roam.join(".tlauncher"));
            roots.minecraft_dirs.push(roam.join(".minecraft"));
            roots.minecraft_dirs.push(roam.join("minecraft"));
            roots
                .legacy_game_dirs
                .push(roam.join(".tlauncher").join("legacy").join("Minecraft").join("game"));
            roots
                .legacy_game_dirs
                .push(roam.join("tlauncher").join("legacy").join("Minecraft").join("game"));
            roots.legacy_game_dirs.push(roam.join(".legacylauncher"));
        }

        if let Some(loc) = local {
            roots.prism_roots.push(loc.join("PrismLauncher"));
            roots.modrinth_roots.push(loc.join("ModrinthApp"));
        }

        let xdg_data = xdg_data_override
            .map(Path::to_path_buf)
            .or_else(|| home.map(|h| h.join(".local").join("share")));
        let xdg_config = xdg_config_override
            .map(Path::to_path_buf)
            .or_else(|| home.map(|h| h.join(".config")));

        if let Some(data_dir) = xdg_data {
            roots.prism_roots.push(data_dir.join("PrismLauncher"));
            roots.prism_roots.push(data_dir.join("PolyMC"));
            roots.modrinth_roots.push(data_dir.join("ModrinthApp"));
        }
        if let Some(cfg_dir) = xdg_config {
            roots.modrinth_roots.push(cfg_dir.join("ModrinthApp"));
            roots.modrinth_roots.push(cfg_dir.join("com.modrinth.theseus"));
        }

        if let Some(h) = home {
            roots.prism_roots.push(
                h.join(".var")
                    .join("app")
                    .join("org.prismlauncher.PrismLauncher")
                    .join("data")
                    .join("PrismLauncher"),
            );
            roots.modrinth_roots.push(
                h.join(".var")
                    .join("app")
                    .join("com.modrinth.ModrinthApp")
                    .join("data")
                    .join("ModrinthApp"),
            );

            roots.tlauncher_dot_dirs.push(h.join(".tlauncher"));
            roots.minecraft_dirs.push(h.join(".minecraft"));
            roots
                .legacy_game_dirs
                .push(h.join(".tlauncher").join("legacy").join("Minecraft").join("game"));
            roots.legacy_game_dirs.push(h.join(".legacylauncher"));
            roots.lunar_dirs.push(h.join(".lunarclient"));

            #[cfg(target_os = "macos")]
            {
                let app_sup = h.join("Library").join("Application Support");
                roots.prism_roots.push(app_sup.join("PrismLauncher"));
                roots.modrinth_roots.push(app_sup.join("ModrinthApp"));
                roots.modrinth_roots.push(app_sup.join("com.modrinth.theseus"));
                roots.minecraft_dirs.push(app_sup.join("minecraft"));
                roots.legacy_game_dirs.push(
                    app_sup
                        .join("tlauncher")
                        .join("legacy")
                        .join("Minecraft")
                        .join("game"),
                );
            }
        }

        dedup_paths(&mut roots.prism_roots);
        dedup_paths(&mut roots.modrinth_roots);
        dedup_paths(&mut roots.tlauncher_dot_dirs);
        dedup_paths(&mut roots.minecraft_dirs);
        dedup_paths(&mut roots.legacy_game_dirs);
        dedup_paths(&mut roots.lunar_dirs);
        roots
    }

    pub fn system_default() -> Self {
        if let Ok(override_root) = std::env::var("NIGHTLAUNCHER_MIGRATION_ROOT") {
            let trimmed = override_root.trim();
            if !trimmed.is_empty() {
                let base = PathBuf::from(trimmed);
                let roaming = base.join("roaming");
                let local = base.join("local");
                let home = base.join("home");
                let mut r = Self::from_base_dirs(
                    Some(if home.is_dir() { &home } else { &base }),
                    Some(if roaming.is_dir() { &roaming } else { &base }),
                    Some(if local.is_dir() { &local } else { &base }),
                );
                r.prism_roots.push(base.join("PrismLauncher"));
                r.modrinth_roots.push(base.join("ModrinthApp"));
                r.tlauncher_dot_dirs.push(base.join(".tlauncher"));
                r.minecraft_dirs.push(base.join(".minecraft"));
                r.legacy_game_dirs
                    .push(base.join(".tlauncher").join("legacy").join("Minecraft").join("game"));
                r.lunar_dirs.push(base.join(".lunarclient"));
                dedup_paths(&mut r.prism_roots);
                dedup_paths(&mut r.modrinth_roots);
                dedup_paths(&mut r.tlauncher_dot_dirs);
                dedup_paths(&mut r.minecraft_dirs);
                dedup_paths(&mut r.legacy_game_dirs);
                dedup_paths(&mut r.lunar_dirs);
                return r;
            }
        }

        let home = std::env::var_os("USERPROFILE")
            .or_else(|| std::env::var_os("HOME"))
            .map(PathBuf::from);
        let roaming = std::env::var_os("APPDATA").map(PathBuf::from);
        let local = std::env::var_os("LOCALAPPDATA").map(PathBuf::from);
        let xdg_data = std::env::var_os("XDG_DATA_HOME")
            .filter(|v| !v.is_empty())
            .map(PathBuf::from);
        let xdg_config = std::env::var_os("XDG_CONFIG_HOME")
            .filter(|v| !v.is_empty())
            .map(PathBuf::from);
        Self::from_base_dirs_with_xdg(
            home.as_deref(),
            roaming.as_deref(),
            local.as_deref(),
            xdg_data.as_deref(),
            xdg_config.as_deref(),
        )
    }
}

pub fn discover_external_launchers() -> Vec<DetectedLauncher> {
    discover_external_launchers_in(&MigrationSearchRoots::system_default())
}

pub fn discover_external_launchers_in(roots: &MigrationSearchRoots) -> Vec<DetectedLauncher> {
    let mut found = Vec::new();
    let mut seen_roots = BTreeSet::new();

    for root in &roots.prism_roots {
        if let Some(l) = scan_prism_root(root)
            && seen_roots.insert(canonical_key(&l.root_dir))
        {
            found.push(l);
        }
    }

    for root in &roots.modrinth_roots {
        if let Some(l) = scan_modrinth_root(root)
            && seen_roots.insert(canonical_key(&l.root_dir))
        {
            found.push(l);
        }
    }

    for game_dir in &roots.legacy_game_dirs {
        if let Some(l) = scan_versioned_mc_root(game_dir, ExternalLauncherKind::LegacyLauncher)
            && seen_roots.insert(canonical_key(&l.root_dir))
        {
            found.push(l);
        }
    }

    let has_tlauncher_dir = roots.tlauncher_dot_dirs.iter().any(|p| is_tlauncher_dot_dir(p));
    let mut primary_mc_dir: Option<PathBuf> = None;

    for mc_dir in &roots.minecraft_dirs {
        if !mc_dir.is_dir() {
            continue;
        }
        if primary_mc_dir.is_none() {
            primary_mc_dir = Some(mc_dir.clone());
        }
        let is_tl = has_tlauncher_dir
            || mc_dir.join("TLauncherAdditional.json").is_file()
            || mc_dir.join("TlauncherProfiles.json").is_file()
            || mc_dir.join("TLauncherProfiles.json").is_file();
        let kind = if is_tl {
            ExternalLauncherKind::TLauncher
        } else {
            ExternalLauncherKind::OfficialMinecraft
        };
        if let Some(l) = scan_versioned_mc_root(mc_dir, kind)
            && seen_roots.insert(canonical_key(&l.root_dir))
        {
            found.push(l);
        }
    }

    for lunar_dir in &roots.lunar_dirs {
        if let Some(l) = scan_lunar_root(lunar_dir, primary_mc_dir.as_deref())
            && seen_roots.insert(canonical_key(&l.root_dir))
        {
            found.push(l);
        }
    }

    found
}

fn is_tlauncher_dot_dir(dir: &Path) -> bool {
    if !is_regular_dir(dir) {
        return false;
    }
    if is_regular_file(&dir.join("tlauncher-2.0.properties"))
        || is_regular_file(&dir.join("tlauncher.properties"))
        || is_regular_file(&dir.join("tlauncher-2.0.jar"))
    {
        return true;
    }
    let Ok(entries) = fs::read_dir(dir) else {
        return false;
    };
    entries.flatten().any(|entry| {
        let p = entry.path();
        if is_symlink(&p) {
            return false;
        }
        entry.file_name().to_str().is_some_and(|name| {
            let lower = name.to_ascii_lowercase();
            !lower.starts_with('.')
                && lower != "legacy"
                && lower != "desktop.ini"
                && lower != "thumbs.db"
        })
    })
}

pub fn inspect_custom_folder(path: &Path) -> Option<DetectedLauncher> {
    if !path.is_dir() {
        return None;
    }
    if let Some(prism) = scan_prism_root(path) {
        return Some(prism);
    }
    if looks_like_lunar_root(path)
        && let Some(lunar) = scan_lunar_root(path, None)
    {
        return Some(lunar);
    }
    if (path.join("instance.cfg").is_file() || path.join("mmc-pack.json").is_file())
        && let Some(p) = parse_prism_instance_dir(path)
    {
        return Some(DetectedLauncher {
            kind: ExternalLauncherKind::PrismLauncher,
            root_dir: path.to_path_buf(),
            profiles: vec![p],
        });
    }
    if let Some(mr) = scan_modrinth_root(path) {
        return Some(mr);
    }
    if path.join("versions").is_dir() {
        let kind = if path.join("TLauncherAdditional.json").is_file()
            || path.join("TlauncherProfiles.json").is_file()
            || path.join("TLauncherProfiles.json").is_file()
        {
            ExternalLauncherKind::TLauncher
        } else {
            ExternalLauncherKind::CustomFolder
        };
        if let Some(l) = scan_versioned_mc_root(path, kind) {
            return Some(l);
        }
    }

    let name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("Imported Instance")
        .to_string();
    let (mc_ver, loader, loader_ver) = infer_profile_metadata_safe(path);
    let profile = build_profile_stats(
        format!("custom:{}", path.display()),
        ExternalLauncherKind::CustomFolder,
        name,
        mc_ver,
        loader,
        loader_ver,
        path.to_path_buf(),
        false,
    );
    Some(DetectedLauncher {
        kind: ExternalLauncherKind::CustomFolder,
        root_dir: path.to_path_buf(),
        profiles: vec![profile],
    })
}

pub fn execute_migration(
    paths: &LauncherPaths,
    profile: &DetectedProfile,
    selection: &MigrationSelection,
) -> std::io::Result<(InstanceRecord, MigrationResult)> {
    let chosen_name = if selection.custom_name.trim().is_empty() {
        profile.name.clone()
    } else {
        selection.custom_name.trim().to_string()
    };

    let record = create_instance(
        paths,
        CreateInstanceParams {
            name: chosen_name,
            mc_version: profile.mc_version.clone(),
            loader: profile.loader,
            loader_version: profile.loader_version.clone(),
            nightclient_enabled: selection.enable_nightclient
                && profile.loader == LoaderKind::Fabric,
            group: Some(profile.launcher.display_name().to_string()),
        },
    )?;

    let mut result = MigrationResult {
        instance_id: record.config.id.clone(),
        instance_name: record.config.name.clone(),
        files_copied: 0,
        bytes_copied: 0,
        skipped_nightclient_duplicates: 0,
    };

    if let Err(err) =
        copy_selected_profile_data(&profile.game_dir, &record.dir, selection, &mut result)
    {
        let _ = delete_instance(&record.dir);
        return Err(err);
    }

    Ok((record, result))
}

fn copy_selected_profile_data(
    src: &Path,
    dst: &Path,
    selection: &MigrationSelection,
    result: &mut MigrationResult,
) -> std::io::Result<()> {
    if selection.copy_mods {
        copy_mods_dir(&src.join("mods"), &dst.join("mods"), result)?;
    }
    if selection.copy_config {
        copy_safe_dir(
            &src.join("config"),
            &dst.join("config"),
            0,
            CopyDirPolicy::Config,
            result,
        )?;
    }
    if selection.copy_resourcepacks {
        copy_safe_dir(
            &src.join("resourcepacks"),
            &dst.join("resourcepacks"),
            0,
            CopyDirPolicy::Standard,
            result,
        )?;
    }
    if selection.copy_shaderpacks {
        copy_safe_dir(
            &src.join("shaderpacks"),
            &dst.join("shaderpacks"),
            0,
            CopyDirPolicy::Standard,
            result,
        )?;
    }
    if selection.copy_saves {
        copy_safe_dir(
            &src.join("saves"),
            &dst.join("saves"),
            0,
            CopyDirPolicy::Saves,
            result,
        )?;
    }
    if selection.copy_screenshots {
        copy_safe_dir(
            &src.join("screenshots"),
            &dst.join("screenshots"),
            0,
            CopyDirPolicy::Standard,
            result,
        )?;
    }
    if selection.copy_options_txt {
        copy_single_safe_file(&src.join("options.txt"), &dst.join("options.txt"), result)?;
    }
    if selection.copy_servers_dat {
        copy_single_safe_file(&src.join("servers.dat"), &dst.join("servers.dat"), result)?;
    }

    Ok(())
}

fn scan_prism_root(root: &Path) -> Option<DetectedLauncher> {
    let instances_dir = root.join("instances");
    if !instances_dir.is_dir() {
        return None;
    }
    let mut profiles = Vec::new();
    let entries = fs::read_dir(&instances_dir).ok()?;
    for entry in entries.flatten() {
        let dir = entry.path();
        if !dir.is_dir() || is_symlink(&dir) {
            continue;
        }
        let Some(fname) = dir.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if fname.starts_with('.') || fname.starts_with('_') {
            continue;
        }
        if let Some(p) = parse_prism_instance_dir(&dir) {
            profiles.push(p);
        }
    }
    if profiles.is_empty() {
        return None;
    }
    profiles.sort_by_key(|a| a.name.to_lowercase());
    Some(DetectedLauncher {
        kind: ExternalLauncherKind::PrismLauncher,
        root_dir: root.to_path_buf(),
        profiles,
    })
}

fn parse_prism_instance_dir(dir: &Path) -> Option<DetectedProfile> {
    let cfg_path = dir.join("instance.cfg");
    let pack_path = dir.join("mmc-pack.json");
    if !cfg_path.is_file() && !pack_path.is_file() {
        return None;
    }

    let mut name = dir
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("Prism Instance")
        .to_string();
    let mut cfg_mc_ver: Option<String> = None;

    if let Ok(text) = fs::read_to_string(&cfg_path) {
        for line in text.lines() {
            if let Some((k, v)) = line.split_once('=') {
                let key = k.trim();
                let val = v.trim();
                if key == "name" && !val.is_empty() {
                    name = val.to_string();
                } else if key == "IntendedVersion" && !val.is_empty() {
                    cfg_mc_ver = Some(val.to_string());
                }
            }
        }
    }

    #[derive(Deserialize)]
    struct MmcPack {
        #[serde(default)]
        components: Vec<MmcComponent>,
    }
    #[derive(Deserialize)]
    struct MmcComponent {
        uid: String,
        #[serde(default)]
        version: String,
        #[serde(default)]
        disabled: bool,
    }

    let mut mc_version = cfg_mc_ver.unwrap_or_default();
    let mut loader = LoaderKind::Vanilla;
    let mut loader_version: Option<String> = None;
    let mut has_mmc_components = false;

    if let Ok(raw) = fs::read(&pack_path)
        && let Ok(pack) = serde_json::from_slice::<MmcPack>(&raw)
        && !pack.components.is_empty()
    {
        has_mmc_components = true;
        for comp in pack.components {
            if comp.disabled {
                continue;
            }
            let ver = comp.version.trim();
            match comp.uid.as_str() {
                "net.minecraft" if !ver.is_empty() => {
                    mc_version = ver.to_string();
                }
                "net.fabricmc.fabric-loader" => {
                    loader = LoaderKind::Fabric;
                    loader_version = (!ver.is_empty()).then(|| ver.to_string());
                }
                "org.quiltmc.quilt-loader" => {
                    loader = LoaderKind::Quilt;
                    loader_version = (!ver.is_empty()).then(|| ver.to_string());
                }
                "net.neoforged" => {
                    loader = LoaderKind::NeoForge;
                    loader_version = (!ver.is_empty()).then(|| ver.to_string());
                }
                "net.minecraftforge" => {
                    loader = LoaderKind::Forge;
                    loader_version = (!ver.is_empty()).then(|| ver.to_string());
                }
                _ => {}
            }
        }
    }

    let game_dir = if dir.join(".minecraft").is_dir() {
        dir.join(".minecraft")
    } else if dir.join("minecraft").is_dir() {
        dir.join("minecraft")
    } else {
        dir.to_path_buf()
    };

    if mc_version.is_empty() || (!has_mmc_components && loader == LoaderKind::Vanilla) {
        let (inferred_mc, inferred_loader, inferred_lv) = infer_profile_metadata_safe(&game_dir);
        if mc_version.is_empty() {
            mc_version = inferred_mc;
        }
        if !has_mmc_components
            && loader == LoaderKind::Vanilla
            && inferred_loader != LoaderKind::Vanilla
        {
            loader = inferred_loader;
            loader_version = inferred_lv;
        }
    }

    Some(build_profile_stats(
        format!("prism:{}", dir.display()),
        ExternalLauncherKind::PrismLauncher,
        name,
        mc_version,
        loader,
        loader_version,
        game_dir,
        false,
    ))
}

fn has_mc_profile_content(dir: &Path) -> bool {
    dir.join("mods").is_dir()
        || dir.join("config").is_dir()
        || dir.join("resourcepacks").is_dir()
        || dir.join("shaderpacks").is_dir()
        || dir.join("saves").is_dir()
        || dir.join("screenshots").is_dir()
        || dir.join("options.txt").is_file()
        || dir.join("servers.dat").is_file()
        || dir.join(".fabric").is_dir()
        || dir.join(".quilt").is_dir()
        || dir.join("logs").is_dir()
}

fn scan_modrinth_root(root: &Path) -> Option<DetectedLauncher> {
    if looks_like_lunar_root(root) {
        return None;
    }
    let profiles_dir = root.join("profiles");
    if !is_regular_dir(&profiles_dir) {
        return None;
    }

    let has_app_db = root.join("app.db").is_file();
    let root_looks_like_game_dir = root.join("versions").is_dir()
        || root.join("mods").is_dir()
        || root.join("saves").is_dir()
        || root.join("instance.cfg").is_file()
        || root.join("mmc-pack.json").is_file();
    if !has_app_db && root_looks_like_game_dir {
        return None;
    }

    let root_is_named_modrinth = root
        .file_name()
        .and_then(|n| n.to_str())
        .is_some_and(|n| {
            let lower = n.to_ascii_lowercase();
            lower == "modrinthapp" || lower == "com.modrinth.theseus"
        });
    let has_modrinth_root_marker = has_app_db
        || root.join("meta").is_dir()
        || root.join("caches").is_dir()
        || root_is_named_modrinth;

    let mut profiles = Vec::new();
    let entries = fs::read_dir(&profiles_dir).ok()?;
    for entry in entries.flatten() {
        let dir = entry.path();
        if !is_regular_dir(&dir) {
            continue;
        }
        let Some(fname) = dir.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if fname.starts_with('.') {
            continue;
        }

        let legacy_profile_json = dir.join("profile.json");
        let parsed_profile_json = if is_regular_file(&legacy_profile_json) {
            fs::read(&legacy_profile_json)
                .ok()
                .and_then(|raw| serde_json::from_slice::<serde_json::Value>(&raw).ok())
        } else {
            None
        };
        let has_mr_profile_json = parsed_profile_json.as_ref().is_some_and(|val| {
            val.is_object()
                && (val.get("metadata").is_some()
                    || val.get("game_version").is_some()
                    || val.get("loader").is_some())
        });

        if !has_modrinth_root_marker && !has_mr_profile_json {
            continue;
        }
        if !has_app_db && !has_mr_profile_json && !has_mc_profile_content(&dir) {
            continue;
        }

        let mut name = fname.to_string();
        let mut mc_version = String::new();
        let mut loader = LoaderKind::Vanilla;
        let mut loader_version: Option<String> = None;

        if let Some(val) = parsed_profile_json {
            if let Some(n) = val
                .get("metadata")
                .and_then(|m| m.get("name"))
                .or_else(|| val.get("name"))
                .and_then(|v| v.as_str())
                .filter(|s| !s.trim().is_empty())
            {
                name = n.trim().to_string();
            }
            if let Some(v) = val
                .get("metadata")
                .and_then(|m| m.get("game_version"))
                .or_else(|| val.get("game_version"))
                .and_then(|v| v.as_str())
                .filter(|s| !s.trim().is_empty())
            {
                mc_version = v.trim().to_string();
            }
            if let Some(l) = val
                .get("metadata")
                .and_then(|m| m.get("loader"))
                .or_else(|| val.get("loader"))
                .and_then(|v| v.as_str())
            {
                loader = parse_loader_str(l);
            }
            if let Some(lv) = val
                .get("metadata")
                .and_then(|m| m.get("loader_version"))
                .and_then(|m| m.get("id").or(Some(m)))
                .or_else(|| val.get("loader_version"))
                .and_then(|v| v.as_str())
                .filter(|s| !s.trim().is_empty())
            {
                loader_version = Some(lv.trim().to_string());
            }
        }

        if mc_version.is_empty() || loader == LoaderKind::Vanilla {
            let (inferred_mc, inferred_loader, inferred_lv) = infer_profile_metadata_safe(&dir);
            if mc_version.is_empty() {
                mc_version = inferred_mc;
            }
            if loader == LoaderKind::Vanilla && inferred_loader != LoaderKind::Vanilla {
                loader = inferred_loader;
                if loader_version.is_none() {
                    loader_version = inferred_lv;
                }
            }
        }

        profiles.push(build_profile_stats(
            format!("modrinth:{}", dir.display()),
            ExternalLauncherKind::ModrinthApp,
            name,
            mc_version,
            loader,
            loader_version,
            dir,
            false,
        ));
    }

    if profiles.is_empty() {
        return None;
    }
    profiles.sort_by_key(|a| a.name.to_lowercase());
    Some(DetectedLauncher {
        kind: ExternalLauncherKind::ModrinthApp,
        root_dir: root.to_path_buf(),
        profiles,
    })
}

fn scan_versioned_mc_root(root: &Path, kind: ExternalLauncherKind) -> Option<DetectedLauncher> {
    if !root.is_dir() {
        return None;
    }
    let versions_dir = root.join("versions");
    let mut profiles = Vec::new();

    if versions_dir.is_dir()
        && let Ok(entries) = fs::read_dir(&versions_dir)
    {
        for entry in entries.flatten() {
            let vdir = entry.path();
            if !vdir.is_dir() || is_symlink(&vdir) {
                continue;
            }
            let Some(folder_name) = vdir.file_name().and_then(|n| n.to_str()) else {
                continue;
            };
            if folder_name.starts_with('.') {
                continue;
            }
            let json_path = vdir.join(format!("{folder_name}.json"));
            if !json_path.is_file() {
                continue;
            }
            let Ok(raw) = fs::read(&json_path) else {
                continue;
            };
            let Ok(val) = serde_json::from_slice::<serde_json::Value>(&raw) else {
                continue;
            };
            let (mc_ver, loader, loader_ver) = parse_version_json_meta(folder_name, &val);
            let isolated = vdir.join("mods").is_dir()
                || vdir.join("config").is_dir()
                || vdir.join("options.txt").is_file()
                || vdir.join("servers.dat").is_file();
            let game_dir = if isolated { vdir.clone() } else { root.to_path_buf() };

            profiles.push(build_profile_stats(
                format!("{}:{}", kind.id(), vdir.display()),
                kind,
                folder_name.to_string(),
                mc_ver,
                loader,
                loader_ver,
                game_dir,
                false,
            ));
        }
    }

    if profiles.is_empty() {
        let has_any_content = root.join("mods").is_dir()
            || root.join("resourcepacks").is_dir()
            || root.join("shaderpacks").is_dir()
            || root.join("servers.dat").is_file()
            || root.join("options.txt").is_file();
        if !has_any_content {
            return None;
        }
        let (mc_ver, loader, loader_ver) = infer_profile_metadata_safe(root);
        profiles.push(build_profile_stats(
            format!("{}:{}", kind.id(), root.display()),
            kind,
            kind.display_name().to_string(),
            mc_ver,
            loader,
            loader_ver,
            root.to_path_buf(),
            false,
        ));
    }

    profiles.sort_by(|a, b| b.mc_version.cmp(&a.mc_version).then_with(|| a.name.cmp(&b.name)));
    Some(DetectedLauncher {
        kind,
        root_dir: root.to_path_buf(),
        profiles,
    })
}

fn looks_like_lunar_root(dir: &Path) -> bool {
    if dir.join("offline").join("multiver").is_dir() || dir.join("settings").join("game").is_dir() {
        return true;
    }
    let name_is_lunar = dir.file_name().and_then(|n| n.to_str()).is_some_and(|n| {
        let lower = n.to_ascii_lowercase();
        lower == ".lunarclient" || lower == "lunarclient" || lower == "lunar client"
    });
    name_is_lunar
        && (dir.join("profiles").is_dir()
            || dir.join("textures").is_dir()
            || dir.join("offline").is_dir()
            || dir.join("settings").is_dir())
}

fn scan_lunar_root(lunar_dir: &Path, shared_mc_dir: Option<&Path>) -> Option<DetectedLauncher> {
    if !lunar_dir.is_dir() {
        return None;
    }

    let mut versions = BTreeSet::new();
    let multiver = lunar_dir.join("offline").join("multiver");
    if multiver.is_dir()
        && let Ok(entries) = fs::read_dir(&multiver)
    {
        for entry in entries.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            if let Some(ver) = extract_mc_version_token(&name) {
                versions.insert(ver);
            }
        }
    }

    let settings_game = lunar_dir.join("settings").join("game");
    if settings_game.is_dir()
        && let Ok(entries) = fs::read_dir(&settings_game)
    {
        for entry in entries.flatten() {
            let p = entry.path();
            if p.is_dir() {
                let name = entry.file_name().to_string_lossy().to_string();
                if let Some(ver) = extract_mc_version_token(&name) {
                    versions.insert(ver);
                }
            }
        }
    }

    let profiles_dir = lunar_dir.join("profiles");
    if is_regular_dir(&profiles_dir)
        && let Ok(entries) = fs::read_dir(&profiles_dir)
    {
        for entry in entries.flatten() {
            let p = entry.path();
            if is_regular_dir(&p) {
                let name = entry.file_name().to_string_lossy().to_string();
                if let Some(ver) = extract_mc_version_token(&name) {
                    versions.insert(ver);
                }
            }
        }
    }

    let game_dir = shared_mc_dir
        .filter(|d| d.is_dir())
        .map(Path::to_path_buf)
        .unwrap_or_else(|| lunar_dir.to_path_buf());

    if versions.is_empty() {
        let has_lunar_marker = multiver.is_dir()
            || lunar_dir.join("textures").is_dir()
            || lunar_dir.join("profiles").is_dir()
            || settings_game.is_dir();
        if !has_lunar_marker {
            return None;
        }
        let (inferred_mc, _, _) = infer_profile_metadata_safe(&game_dir);
        versions.insert(inferred_mc);
    }

    let mut profiles: Vec<DetectedProfile> = versions
        .into_iter()
        .rev()
        .map(|ver| {
            let ver_profile_dir = lunar_dir.join("profiles").join(&ver);
            let effective_dir = if ver_profile_dir.is_dir() {
                ver_profile_dir
            } else {
                game_dir.clone()
            };
            build_profile_stats(
                format!("lunar:{}:{}", lunar_dir.display(), ver),
                ExternalLauncherKind::LunarClient,
                format!("Lunar {ver}"),
                ver,
                LoaderKind::Fabric,
                None,
                effective_dir,
                true,
            )
        })
        .collect();

    profiles.sort_by(|a, b| b.mc_version.cmp(&a.mc_version));
    Some(DetectedLauncher {
        kind: ExternalLauncherKind::LunarClient,
        root_dir: lunar_dir.to_path_buf(),
        profiles,
    })
}

fn strip_maven_version_suffix(raw: &str) -> &str {
    let without_ext = raw.split('@').next().unwrap_or(raw);
    without_ext.split(':').next().unwrap_or(without_ext).trim()
}

fn strip_mc_prefix_from_forge_ver<'a>(clean: &'a str, mc_ver: &str) -> &'a str {
    if let Some(rest) = clean.strip_prefix(mc_ver).and_then(|s| s.strip_prefix('-')) {
        return rest;
    }
    if let Some((prefix, rest)) = clean.split_once('-')
        && extract_mc_version_token(prefix).as_deref() == Some(prefix)
    {
        return rest;
    }
    clean
}

fn parse_version_json_meta(
    folder_name: &str,
    val: &serde_json::Value,
) -> (String, LoaderKind, Option<String>) {
    let id_str = val
        .get("id")
        .and_then(|v| v.as_str())
        .unwrap_or(folder_name);
    let inherits = val.get("inheritsFrom").and_then(|v| v.as_str());

    let mc_ver = inherits
        .and_then(extract_mc_version_token)
        .or_else(|| extract_mc_version_token(id_str))
        .or_else(|| extract_mc_version_token(folder_name))
        .unwrap_or_else(|| "1.21.4".to_string());

    let mut loader = LoaderKind::Vanilla;
    let mut loader_version = None;

    let lower_id = format!("{} {}", folder_name, id_str).to_ascii_lowercase();
    if lower_id.contains("fabric") {
        loader = LoaderKind::Fabric;
    } else if lower_id.contains("quilt") {
        loader = LoaderKind::Quilt;
    } else if lower_id.contains("neoforge") {
        loader = LoaderKind::NeoForge;
    } else if lower_id.contains("forge") {
        loader = LoaderKind::Forge;
    }

    if let Some(libs) = val.get("libraries").and_then(|v| v.as_array()) {
        for lib in libs {
            let Some(name) = lib.get("name").and_then(|v| v.as_str()) else {
                continue;
            };
            if let Some(ver) = name.strip_prefix("net.fabricmc:fabric-loader:") {
                loader = LoaderKind::Fabric;
                let clean = strip_maven_version_suffix(ver);
                loader_version = (!clean.is_empty()).then(|| clean.to_string());
                break;
            }
            if let Some(ver) = name.strip_prefix("org.quiltmc:quilt-loader:") {
                loader = LoaderKind::Quilt;
                let clean = strip_maven_version_suffix(ver);
                loader_version = (!clean.is_empty()).then(|| clean.to_string());
                break;
            }
            if let Some(ver) = name.strip_prefix("net.neoforged:neoforge:") {
                loader = LoaderKind::NeoForge;
                let clean = strip_maven_version_suffix(ver);
                loader_version = (!clean.is_empty()).then(|| clean.to_string());
                break;
            }
            if let Some(ver) = name.strip_prefix("net.neoforged:forge:") {
                loader = LoaderKind::NeoForge;
                let clean = strip_maven_version_suffix(ver);
                let lv = strip_mc_prefix_from_forge_ver(clean, &mc_ver);
                loader_version = (!lv.is_empty()).then(|| lv.to_string());
                break;
            }
            if let Some(ver) = name.strip_prefix("net.minecraftforge:forge:") {
                loader = LoaderKind::Forge;
                let clean = strip_maven_version_suffix(ver);
                let lv = strip_mc_prefix_from_forge_ver(clean, &mc_ver);
                loader_version = (!lv.is_empty()).then(|| lv.to_string());
                break;
            }
        }
    }

    (mc_ver, loader, loader_version)
}

fn is_fabric_loader_version(s: &str) -> bool {
    let base = s.split(['-', '+']).next().unwrap_or("");
    let mut parts = base.split('.');
    let Some(major) = parts.next() else {
        return false;
    };
    let Some(minor) = parts.next() else {
        return false;
    };
    if major.is_empty() || minor.is_empty() {
        return false;
    }
    base.split('.')
        .all(|seg| !seg.is_empty() && seg.bytes().all(|b| b.is_ascii_digit()))
}

fn is_valid_mc_version_prefix(s: &str) -> bool {
    let Some(tok) = extract_mc_version_token(s) else {
        return false;
    };
    let Some(rest) = s.strip_prefix(&tok) else {
        return false;
    };
    rest.is_empty() || rest.starts_with('-')
}

fn parse_fabric_remapped_dir_name(fname: &str) -> Option<(String, Option<String>)> {
    let rest = fname.strip_prefix("minecraft-")?;
    for (idx, _) in rest.match_indices('-') {
        let mc_part = &rest[..idx];
        let lv_part = &rest[idx + 1..];
        if !mc_part.is_empty()
            && is_fabric_loader_version(lv_part)
            && is_valid_mc_version_prefix(mc_part)
        {
            return Some((mc_part.to_string(), Some(lv_part.to_string())));
        }
    }
    if is_valid_mc_version_prefix(rest) {
        return Some((rest.to_string(), None));
    }
    None
}

fn compare_version_str(a: &str, b: &str) -> std::cmp::Ordering {
    let split = |s: &str| -> (Vec<u32>, bool, u8, Vec<u32>) {
        let (base, pre) = match s.split_once('-') {
            Some((l, r)) => (l, Some(r)),
            None => (s, None),
        };
        let parse_nums = |part: &str| -> Vec<u32> {
            part.split(|c: char| !c.is_ascii_digit())
                .filter(|p| !p.is_empty())
                .filter_map(|p| p.parse::<u32>().ok())
                .collect()
        };
        let pre_rank = pre.map_or(0, |p| {
            let l = p.to_ascii_lowercase();
            if l.starts_with("rc") {
                3
            } else if l.starts_with("pre") {
                2
            } else if l.starts_with("beta") {
                1
            } else {
                0
            }
        });
        (
            parse_nums(base),
            pre.is_none(),
            pre_rank,
            pre.map(parse_nums).unwrap_or_default(),
        )
    };
    let (ba, sa, ra, pa) = split(a);
    let (bb, sb, rb, pb) = split(b);
    ba.cmp(&bb)
        .then_with(|| sa.cmp(&sb))
        .then_with(|| ra.cmp(&rb))
        .then_with(|| pa.cmp(&pb))
        .then_with(|| a.cmp(b))
}

fn infer_profile_metadata_safe(game_dir: &Path) -> (String, LoaderKind, Option<String>) {
    let mut mc_ver: Option<String> = None;
    let mut loader = LoaderKind::Vanilla;
    let mut loader_ver: Option<String> = None;

    let mut options_mc: Option<String> = None;
    let options_txt = game_dir.join("options.txt");
    if is_regular_file(&options_txt)
        && let Ok(text) = fs::read_to_string(&options_txt)
    {
        for line in text.lines() {
            if let Some(val) = line.strip_prefix("version:")
                && let Ok(dv) = val.trim().parse::<u32>()
                && let Some(mapped) = data_version_to_mc(dv)
            {
                options_mc = Some(mapped.to_string());
                break;
            }
        }
    }

    let remapped = game_dir.join(".fabric").join("remappedJars");
    if is_regular_dir(&remapped)
        && let Ok(entries) = fs::read_dir(&remapped)
    {
        struct RemappedCandidate {
            mc_ver: String,
            loader_ver: Option<String>,
            mtime: Option<std::time::SystemTime>,
            fname: String,
        }

        let mut best: Option<RemappedCandidate> = None;
        for entry in entries.flatten() {
            let p = entry.path();
            if !is_regular_dir(&p) {
                continue;
            }
            let fname = entry.file_name().to_string_lossy().to_string();
            let Some((cand_mc, cand_lv)) = parse_fabric_remapped_dir_name(&fname) else {
                continue;
            };
            let mtime = fs::symlink_metadata(&p).ok().and_then(|m| m.modified().ok());
            let cand = RemappedCandidate {
                mc_ver: cand_mc,
                loader_ver: cand_lv,
                mtime,
                fname,
            };
            let take_cand = match &best {
                None => true,
                Some(curr) => {
                    let cand_matches_opt = options_mc.as_deref() == Some(cand.mc_ver.as_str());
                    let curr_matches_opt = options_mc.as_deref() == Some(curr.mc_ver.as_str());
                    cand_matches_opt
                        .cmp(&curr_matches_opt)
                        .then_with(|| compare_version_str(&cand.mc_ver, &curr.mc_ver))
                        .then_with(|| match (&cand.loader_ver, &curr.loader_ver) {
                            (Some(a), Some(b)) => compare_version_str(a, b),
                            (Some(_), None) => std::cmp::Ordering::Greater,
                            (None, Some(_)) => std::cmp::Ordering::Less,
                            (None, None) => std::cmp::Ordering::Equal,
                        })
                        .then_with(|| cand.mtime.cmp(&curr.mtime))
                        .then_with(|| cand.fname.cmp(&curr.fname))
                        .is_gt()
                }
            };
            if take_cand {
                best = Some(cand);
            }
        }
        if let Some(chosen) = best {
            mc_ver = Some(chosen.mc_ver);
            loader = LoaderKind::Fabric;
            loader_ver = chosen.loader_ver;
        }
    }

    if mc_ver.is_none() {
        mc_ver = options_mc;
    }

    if loader == LoaderKind::Vanilla {
        let mods_dir = game_dir.join("mods");
        if is_regular_dir(&mods_dir)
            && let Ok(entries) = fs::read_dir(&mods_dir)
        {
            let mut jar_paths: Vec<PathBuf> = entries
                .flatten()
                .map(|e| e.path())
                .filter(|p| {
                    is_regular_file(p)
                        && p.file_name()
                            .and_then(|n| n.to_str())
                            .is_some_and(|n| !n.starts_with('.'))
                        && p.extension()
                            .and_then(|e| e.to_str())
                            .is_some_and(|e| e.eq_ignore_ascii_case("jar"))
                })
                .collect();
            jar_paths.sort();

            let mut quilt_only = 0usize;
            let mut fabric_only = 0usize;
            let mut fabric_dual = 0usize;
            let mut neoforge_only = 0usize;
            let mut forge_only = 0usize;
            let mut neoforge_dual = 0usize;

            for p in jar_paths.into_iter().take(24) {
                if let Some(m) = inspect_mod_jar_markers(&p) {
                    match (m.fabric, m.quilt) {
                        (false, true) => quilt_only += 1,
                        (true, false) => fabric_only += 1,
                        (true, true) => fabric_dual += 1,
                        (false, false) => {}
                    }
                    match (m.neoforge, m.forge) {
                        (true, false) => neoforge_only += 1,
                        (false, true) => forge_only += 1,
                        (true, true) => neoforge_dual += 1,
                        (false, false) => {}
                    }
                }
            }

            let fabric_quilt_total = quilt_only + fabric_only + fabric_dual;
            let forge_neo_total = neoforge_only + forge_only + neoforge_dual;
            if fabric_quilt_total > 0 && fabric_quilt_total >= forge_neo_total {
                loader = if quilt_only > 0
                    || (is_regular_dir(&game_dir.join(".quilt"))
                        && !is_regular_dir(&game_dir.join(".fabric")))
                {
                    LoaderKind::Quilt
                } else {
                    LoaderKind::Fabric
                };
            } else if forge_neo_total > 0 {
                loader = if neoforge_only > 0 || (forge_only == 0 && neoforge_dual > 0) {
                    LoaderKind::NeoForge
                } else {
                    LoaderKind::Forge
                };
            }
        }
    }

    if loader == LoaderKind::Vanilla {
        if is_regular_dir(&game_dir.join(".quilt")) {
            loader = LoaderKind::Quilt;
        } else if is_regular_dir(&game_dir.join(".fabric")) {
            loader = LoaderKind::Fabric;
        }
    }

    if mc_ver.is_none()
        && let Some(fname) = game_dir.file_name().and_then(|n| n.to_str())
    {
        mc_ver = extract_mc_version_token(fname);
    }

    (mc_ver.unwrap_or_else(|| "1.21.4".to_string()), loader, loader_ver)
}

struct JarLoaderMarkers {
    fabric: bool,
    quilt: bool,
    neoforge: bool,
    forge: bool,
}

fn inspect_mod_jar_markers(jar_path: &Path) -> Option<JarLoaderMarkers> {
    let file = fs::File::open(jar_path).ok()?;
    let mut zip = zip::ZipArchive::new(file).ok()?;
    let fabric = zip.by_name("fabric.mod.json").is_ok();
    let quilt = zip.by_name("quilt.mod.json").is_ok();
    let neoforge = zip.by_name("META-INF/neoforge.mods.toml").is_ok();
    let forge = zip.by_name("META-INF/mods.toml").is_ok();
    let markers = JarLoaderMarkers {
        fabric,
        quilt,
        neoforge,
        forge,
    };
    if markers.fabric || markers.quilt || markers.neoforge || markers.forge {
        Some(markers)
    } else {
        None
    }
}

fn is_nightclient_mod_jar(jar_path: &Path) -> bool {
    let Ok(file) = fs::File::open(jar_path) else {
        return false;
    };
    let Ok(mut zip) = zip::ZipArchive::new(file) else {
        return false;
    };
    let Ok(mut entry) = zip.by_name("fabric.mod.json") else {
        return false;
    };
    let mut text = String::new();
    if entry.read_to_string(&mut text).is_err() {
        return false;
    }
    let Ok(val) = serde_json::from_str::<serde_json::Value>(&text) else {
        return false;
    };
    val.get("id")
        .and_then(|v| v.as_str())
        .is_some_and(|id| id.eq_ignore_ascii_case("nightclient"))
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum CopyDirPolicy {
    Config,
    Saves,
    Standard,
}

fn is_sensitive_config_file(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    SENSITIVE_FILENAMES.contains(&lower.as_str())
}

fn is_symlink(path: &Path) -> bool {
    fs::symlink_metadata(path)
        .map(|m| m.file_type().is_symlink())
        .unwrap_or(false)
}

fn is_regular_file(path: &Path) -> bool {
    fs::symlink_metadata(path)
        .map(|m| {
            let ft = m.file_type();
            ft.is_file() && !ft.is_symlink()
        })
        .unwrap_or(false)
}

fn is_regular_dir(path: &Path) -> bool {
    fs::symlink_metadata(path)
        .map(|m| {
            let ft = m.file_type();
            ft.is_dir() && !ft.is_symlink()
        })
        .unwrap_or(false)
}

fn copy_mods_dir(src: &Path, dst: &Path, result: &mut MigrationResult) -> std::io::Result<()> {
    if !is_regular_dir(src) {
        return Ok(());
    }
    fs::create_dir_all(dst)?;
    for entry in fs::read_dir(src)? {
        let entry = entry?;
        let p = entry.path();
        if !is_regular_file(&p) {
            continue;
        }
        let Some(fname) = p.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if fname.starts_with('.') {
            continue;
        }
        let lower = fname.to_ascii_lowercase();
        if !(lower.ends_with(".jar") || lower.ends_with(".jar.disabled")) {
            continue;
        }
        if lower.ends_with(".jar") && is_nightclient_mod_jar(&p) {
            result.skipped_nightclient_duplicates += 1;
            continue;
        }
        let target = dst.join(fname);
        let bytes = fs::copy(&p, &target)?;
        result.files_copied += 1;
        result.bytes_copied = result.bytes_copied.saturating_add(bytes);
    }
    Ok(())
}

fn copy_safe_dir(
    src: &Path,
    dst: &Path,
    depth: usize,
    policy: CopyDirPolicy,
    result: &mut MigrationResult,
) -> std::io::Result<()> {
    if depth > 16 || !is_regular_dir(src) {
        return Ok(());
    }
    fs::create_dir_all(dst)?;
    for entry in fs::read_dir(src)? {
        let entry = entry?;
        let p = entry.path();
        let meta = match fs::symlink_metadata(&p) {
            Ok(m) => m,
            Err(err) if err.kind() == std::io::ErrorKind::NotFound => continue,
            Err(err) => return Err(err),
        };
        let ft = meta.file_type();
        if ft.is_symlink() {
            continue;
        }
        let Some(fname) = p.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if fname.starts_with('.') {
            continue;
        }
        let target = dst.join(fname);
        if ft.is_dir() {
            copy_safe_dir(&p, &target, depth + 1, policy, result)?;
        } else if ft.is_file() {
            if (policy == CopyDirPolicy::Config && is_sensitive_config_file(fname))
                || (policy == CopyDirPolicy::Saves && fname.eq_ignore_ascii_case("session.lock"))
            {
                continue;
            }
            let bytes = fs::copy(&p, &target)?;
            result.files_copied += 1;
            result.bytes_copied = result.bytes_copied.saturating_add(bytes);
        }
    }
    Ok(())
}

fn copy_single_safe_file(
    src: &Path,
    dst: &Path,
    result: &mut MigrationResult,
) -> std::io::Result<()> {
    if !is_regular_file(src) {
        return Ok(());
    }
    if let Some(parent) = dst.parent() {
        fs::create_dir_all(parent)?;
    }
    let bytes = fs::copy(src, dst)?;
    result.files_copied += 1;
    result.bytes_copied = result.bytes_copied.saturating_add(bytes);
    Ok(())
}

#[allow(clippy::too_many_arguments)]
fn build_profile_stats(
    id: String,
    launcher: ExternalLauncherKind,
    name: String,
    mc_version: String,
    loader: LoaderKind,
    loader_version: Option<String>,
    game_dir: PathBuf,
    proprietary_hud_notice: bool,
) -> DetectedProfile {
    let mod_count = count_entries(&game_dir.join("mods"), |p, name| {
        let lower = name.to_ascii_lowercase();
        p.is_file()
            && !lower.starts_with('.')
            && (lower.ends_with(".jar") || lower.ends_with(".jar.disabled"))
    });
    let resourcepack_count = count_entries(&game_dir.join("resourcepacks"), |p, name| {
        let lower = name.to_ascii_lowercase();
        !lower.starts_with('.') && (p.is_dir() || (p.is_file() && lower.ends_with(".zip")))
    });
    let shader_count = count_entries(&game_dir.join("shaderpacks"), |p, name| {
        let lower = name.to_ascii_lowercase();
        !lower.starts_with('.') && (p.is_dir() || (p.is_file() && lower.ends_with(".zip")))
    });
    let world_count = count_entries(&game_dir.join("saves"), |p, name| {
        p.is_dir() && !name.starts_with('.')
    });
    let screenshot_count = count_entries(&game_dir.join("screenshots"), |p, name| {
        p.is_file() && !name.starts_with('.') && name.to_ascii_lowercase().ends_with(".png")
    });
    let server_count = if is_regular_file(&game_dir.join("servers.dat")) {
        read_servers_dat(&game_dir).len()
    } else {
        0
    };
    let has_options_txt = is_regular_file(&game_dir.join("options.txt"));
    let has_config_dir = count_entries(&game_dir.join("config"), |p, name| {
        !name.starts_with('.') && !(p.is_file() && is_sensitive_config_file(name))
    }) > 0;

    DetectedProfile {
        id,
        launcher,
        name,
        mc_version,
        loader,
        loader_version,
        game_dir,
        mod_count,
        resourcepack_count,
        shader_count,
        server_count,
        world_count,
        screenshot_count,
        has_options_txt,
        has_config_dir,
        proprietary_hud_notice,
    }
}

fn count_entries<F>(dir: &Path, pred: F) -> usize
where
    F: Fn(&Path, &str) -> bool,
{
    if !is_regular_dir(dir) {
        return 0;
    }
    let Ok(entries) = fs::read_dir(dir) else {
        return 0;
    };
    entries
        .flatten()
        .filter(|e| {
            let p = e.path();
            !is_symlink(&p)
                && p.file_name()
                    .and_then(|n| n.to_str())
                    .is_some_and(|n| pred(&p, n))
        })
        .count()
}

fn parse_loader_str(raw: &str) -> LoaderKind {
    match raw.trim().to_ascii_lowercase().as_str() {
        "fabric" => LoaderKind::Fabric,
        "quilt" => LoaderKind::Quilt,
        "neoforge" => LoaderKind::NeoForge,
        "forge" => LoaderKind::Forge,
        _ => LoaderKind::Vanilla,
    }
}

fn extract_mc_version_token(raw: &str) -> Option<String> {
    let bytes = raw.as_bytes();
    for i in 0..bytes.len() {
        let starts_one = bytes[i..].starts_with(b"1.");
        let starts_twenty_six = bytes[i..].starts_with(b"26.");
        if !(starts_one || starts_twenty_six) {
            continue;
        }
        if i > 0 && (bytes[i - 1].is_ascii_digit() || bytes[i - 1] == b'.') {
            continue;
        }
        let mut end = i;
        let mut dots = 0usize;
        while end < bytes.len() {
            let b = bytes[end];
            if b.is_ascii_digit() {
                end += 1;
            } else if b == b'.' && dots < 2 && end + 1 < bytes.len() && bytes[end + 1].is_ascii_digit()
            {
                dots += 1;
                end += 1;
            } else {
                break;
            }
        }
        if end < bytes.len()
            && bytes[end] == b'.'
            && bytes.get(end + 1).is_some_and(u8::is_ascii_digit)
        {
            continue;
        }
        let candidate = &raw[i..end];
        if candidate.starts_with("1.") && candidate.len() >= 3 {
            let minor = candidate[2..].split('.').next().and_then(|s| s.parse::<u32>().ok());
            if minor.is_some_and(|m| (7..=25).contains(&m)) {
                return Some(candidate.to_string());
            }
        } else if candidate.starts_with("26.") && candidate.len() >= 4 {
            return Some(candidate.to_string());
        }
    }
    None
}

fn data_version_to_mc(dv: u32) -> Option<&'static str> {
    match dv {
        2586 => Some("1.16.5"),
        2975 => Some("1.18.2"),
        3337 => Some("1.19.4"),
        3463 => Some("1.20"),
        3465 => Some("1.20.1"),
        3578 => Some("1.20.2"),
        3698 => Some("1.20.3"),
        3700 => Some("1.20.4"),
        3837 => Some("1.20.5"),
        3839 => Some("1.20.6"),
        3953 => Some("1.21"),
        3955 => Some("1.21.1"),
        4080 => Some("1.21.2"),
        4082 => Some("1.21.3"),
        4189 => Some("1.21.4"),
        4325 => Some("1.21.5"),
        4435 => Some("1.21.6"),
        4438 => Some("1.21.7"),
        4440 => Some("1.21.8"),
        4554 => Some("1.21.9"),
        4556 => Some("1.21.10"),
        4671 => Some("1.21.11"),
        _ => None,
    }
}

fn canonical_key(path: &Path) -> PathBuf {
    fs::canonicalize(path).unwrap_or_else(|_| path.to_path_buf())
}

fn dedup_paths(list: &mut Vec<PathBuf>) {
    let mut seen = BTreeSet::new();
    list.retain(|p| seen.insert(p.clone()));
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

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
    fn discovers_all_five_launchers_and_migrates_safely_without_touching_auth_files() {
        let sandbox = tempfile::tempdir().unwrap();
        let root = sandbox.path();

        let prism_inst = root.join("PrismLauncher/instances/HolyWorld");
        fs::create_dir_all(prism_inst.join(".minecraft/mods")).unwrap();
        fs::create_dir_all(prism_inst.join(".minecraft/resourcepacks")).unwrap();
        fs::create_dir_all(prism_inst.join(".minecraft/config")).unwrap();
        fs::write(prism_inst.join("instance.cfg"), "name=HolyWorld PvP\n").unwrap();
        fs::write(
            prism_inst.join("mmc-pack.json"),
            r#"{"components":[
                {"uid":"net.minecraft","version":"1.21.4"},
                {"uid":"net.fabricmc.fabric-loader","version":"0.16.10"}
            ]}"#,
        )
        .unwrap();
        make_mod_jar(&prism_inst.join(".minecraft/mods/sodium.jar"), "sodium");
        make_mod_jar(&prism_inst.join(".minecraft/mods/nightclient-old.jar"), "nightclient");
        fs::write(prism_inst.join(".minecraft/resourcepacks/pvp.zip"), b"zip").unwrap();
        fs::write(prism_inst.join(".minecraft/options.txt"), "fov:0.25\n").unwrap();
        fs::write(prism_inst.join(".minecraft/config/accounts.json"), r#"{"token":"SECRET"}"#).unwrap();
        fs::write(prism_inst.join(".minecraft/config/sodium.json"), r#"{"ok":true}"#).unwrap();
        fs::write(root.join("PrismLauncher/accounts.json"), r#"{"token":"SECRET"}"#).unwrap();

        let mr_prof = root.join("ModrinthApp/profiles/My Modrinth Pack");
        fs::create_dir_all(mr_prof.join(".fabric/remappedJars/minecraft-1.21.1-0.16.9")).unwrap();
        fs::create_dir_all(mr_prof.join("mods")).unwrap();
        make_mod_jar(&mr_prof.join("mods/lithium.jar"), "lithium");
        fs::write(root.join("ModrinthApp/app.db"), b"SQLITE_AUTH_DECOY").unwrap();

        let tl_mc = root.join(".minecraft");
        let tl_ver = tl_mc.join("versions/Fabric 1.21.4");
        fs::create_dir_all(tl_ver.join("mods")).unwrap();
        fs::write(tl_mc.join("TLauncherAdditional.json"), r#"{}"#).unwrap();
        fs::write(
            tl_ver.join("Fabric 1.21.4.json"),
            r#"{"id":"Fabric 1.21.4","inheritsFrom":"1.21.4","libraries":[{"name":"net.fabricmc:fabric-loader:0.16.10"}]}"#,
        )
        .unwrap();
        make_mod_jar(&tl_ver.join("mods/iris.jar"), "iris");

        let legacy_ver = root.join(".tlauncher/legacy/Minecraft/game/versions/1.20.1-forge-47.3.0");
        fs::create_dir_all(legacy_ver.join("mods")).unwrap();
        fs::write(
            legacy_ver.join("1.20.1-forge-47.3.0.json"),
            r#"{"id":"1.20.1-forge-47.3.0","inheritsFrom":"1.20.1","libraries":[{"name":"net.minecraftforge:forge:1.20.1-47.3.0"}]}"#,
        )
        .unwrap();

        let lunar = root.join(".lunarclient");
        fs::create_dir_all(lunar.join("offline/multiver/lunar-prod-optifine-1.21.4")).unwrap();
        fs::create_dir_all(lunar.join("settings/game")).unwrap();
        fs::write(lunar.join("settings/game/accounts.json"), r#"{"secret":1}"#).unwrap();

        let search = MigrationSearchRoots::from_base_dirs(Some(root), Some(root), Some(root));
        let detected = discover_external_launchers_in(&search);
        let kinds: BTreeSet<ExternalLauncherKind> = detected.iter().map(|d| d.kind).collect();
        assert!(kinds.contains(&ExternalLauncherKind::PrismLauncher));
        assert!(kinds.contains(&ExternalLauncherKind::ModrinthApp));
        assert!(kinds.contains(&ExternalLauncherKind::TLauncher));
        assert!(kinds.contains(&ExternalLauncherKind::LegacyLauncher));
        assert!(kinds.contains(&ExternalLauncherKind::LunarClient));

        let mr = detected
            .iter()
            .find(|d| d.kind == ExternalLauncherKind::ModrinthApp)
            .unwrap();
        assert_eq!(mr.profiles[0].mc_version, "1.21.1");
        assert_eq!(mr.profiles[0].loader, LoaderKind::Fabric);
        assert_eq!(mr.profiles[0].loader_version.as_deref(), Some("0.16.9"));

        let lunar_det = detected
            .iter()
            .find(|d| d.kind == ExternalLauncherKind::LunarClient)
            .unwrap();
        assert!(lunar_det.profiles[0].proprietary_hud_notice);
        assert_eq!(lunar_det.profiles[0].mc_version, "1.21.4");

        let prism = detected
            .iter()
            .find(|d| d.kind == ExternalLauncherKind::PrismLauncher)
            .unwrap();
        let target_home = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(target_home.path().to_path_buf());
        paths.ensure_all().unwrap();

        let (rec, res) =
            execute_migration(&paths, &prism.profiles[0], &MigrationSelection::default()).unwrap();
        assert_eq!(rec.config.mc_version, "1.21.4");
        assert_eq!(rec.config.loader, LoaderKind::Fabric);
        assert_eq!(res.skipped_nightclient_duplicates, 1);
        assert!(rec.dir.join("mods/sodium.jar").is_file());
        assert!(!rec.dir.join("mods/nightclient-old.jar").exists());
        assert!(rec.dir.join("resourcepacks/pvp.zip").is_file());
        assert!(rec.dir.join("config/sodium.json").is_file());
        assert!(!rec.dir.join("config/accounts.json").exists());
        assert!(rec.dir.join("options.txt").is_file());
    }

    fn make_custom_mod_jar(path: &Path, entries: &[(&str, &str)]) {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent).unwrap();
        }
        let f = fs::File::create(path).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        for (name, body) in entries {
            zw.start_file(*name, zip::write::SimpleFileOptions::default())
                .unwrap();
            zw.write_all(body.as_bytes()).unwrap();
        }
        zw.finish().unwrap();
    }

    #[test]
    fn from_base_dirs_is_isolated_from_ambient_xdg_and_supports_explicit_xdg() {
        let sandbox = tempfile::tempdir().unwrap();
        let home = sandbox.path().join("home");
        let roots = MigrationSearchRoots::from_base_dirs(Some(&home), None, None);

        assert!(
            roots
                .prism_roots
                .contains(&home.join(".local/share/PrismLauncher"))
        );
        assert!(
            roots
                .modrinth_roots
                .contains(&home.join(".local/share/ModrinthApp"))
        );
        assert!(
            roots
                .modrinth_roots
                .contains(&home.join(".config/ModrinthApp"))
        );
        assert!(
            roots
                .modrinth_roots
                .contains(&home.join(".config/com.modrinth.theseus"))
        );
        assert!(roots.prism_roots.iter().all(|p| p.starts_with(&home)));
        assert!(roots.modrinth_roots.iter().all(|p| p.starts_with(&home)));

        let custom_data = sandbox.path().join("xdg_data");
        let custom_cfg = sandbox.path().join("xdg_cfg");
        let xdg_roots = MigrationSearchRoots::from_base_dirs_with_xdg(
            Some(&home),
            None,
            None,
            Some(&custom_data),
            Some(&custom_cfg),
        );
        assert!(
            xdg_roots
                .prism_roots
                .contains(&custom_data.join("PrismLauncher"))
        );
        assert!(
            xdg_roots
                .modrinth_roots
                .contains(&custom_cfg.join("com.modrinth.theseus"))
        );
    }

    #[test]
    fn legacy_launcher_does_not_misclassify_official_minecraft_as_tlauncher() {
        let sandbox = tempfile::tempdir().unwrap();
        let root = sandbox.path();

        let legacy_ver = root.join(".tlauncher/legacy/Minecraft/game/versions/1.20.1");
        fs::create_dir_all(&legacy_ver).unwrap();
        fs::write(legacy_ver.join("1.20.1.json"), r#"{"id":"1.20.1"}"#).unwrap();

        let mc_ver = root.join(".minecraft/versions/1.21.4");
        fs::create_dir_all(&mc_ver).unwrap();
        fs::write(mc_ver.join("1.21.4.json"), r#"{"id":"1.21.4"}"#).unwrap();

        let roots = MigrationSearchRoots::from_base_dirs(Some(root), Some(root), Some(root));
        let detected = discover_external_launchers_in(&roots);
        let kinds: BTreeSet<ExternalLauncherKind> = detected.iter().map(|d| d.kind).collect();
        assert!(kinds.contains(&ExternalLauncherKind::LegacyLauncher));
        assert!(kinds.contains(&ExternalLauncherKind::OfficialMinecraft));
        assert!(!kinds.contains(&ExternalLauncherKind::TLauncher));

        fs::write(root.join(".tlauncher/tlauncher-2.0.properties"), "ok=1\n").unwrap();
        let detected_tl = discover_external_launchers_in(&roots);
        let kinds_tl: BTreeSet<ExternalLauncherKind> = detected_tl.iter().map(|d| d.kind).collect();
        assert!(kinds_tl.contains(&ExternalLauncherKind::TLauncher));
        assert!(!kinds_tl.contains(&ExternalLauncherKind::OfficialMinecraft));
    }

    #[test]
    fn inspect_custom_folder_distinguishes_lunar_and_custom_folders_from_modrinth() {
        let sandbox = tempfile::tempdir().unwrap();
        let root = sandbox.path();

        let lunar = root.join(".lunarclient");
        fs::create_dir_all(lunar.join("profiles/1.21.4/mods")).unwrap();
        make_mod_jar(&lunar.join("profiles/1.21.4/mods/sodium.jar"), "sodium");
        let lunar_det = inspect_custom_folder(&lunar).unwrap();
        assert_eq!(lunar_det.kind, ExternalLauncherKind::LunarClient);
        assert_eq!(lunar_det.profiles.len(), 1);
        assert_eq!(lunar_det.profiles[0].mc_version, "1.21.4");
        assert_eq!(lunar_det.profiles[0].loader, LoaderKind::Fabric);
        assert!(lunar_det.profiles[0].proprietary_hud_notice);

        let custom = root.join("MyPack");
        fs::create_dir_all(custom.join("mods")).unwrap();
        fs::create_dir_all(custom.join("profiles/sub")).unwrap();
        make_mod_jar(&custom.join("mods/sodium.jar"), "sodium");
        fs::write(custom.join("profiles/sub/readme.txt"), "hi").unwrap();
        let custom_det = inspect_custom_folder(&custom).unwrap();
        assert_eq!(custom_det.kind, ExternalLauncherKind::CustomFolder);
        assert_eq!(custom_det.profiles.len(), 1);
        assert_eq!(custom_det.profiles[0].mod_count, 1);

        let random = root.join("RandomDir");
        fs::create_dir_all(random.join("profiles/alice")).unwrap();
        assert!(scan_modrinth_root(&random).is_none());
    }

    #[test]
    fn prism_parser_ignores_disabled_components_resets_loader_version_and_infers_missing_pack() {
        let sandbox = tempfile::tempdir().unwrap();
        let root = sandbox.path();

        let inst_disabled = root.join("inst_disabled");
        fs::create_dir_all(inst_disabled.join(".minecraft/mods")).unwrap();
        make_mod_jar(&inst_disabled.join(".minecraft/mods/sodium.jar"), "sodium");
        fs::write(
            inst_disabled.join("mmc-pack.json"),
            r#"{"components":[
                {"uid":"net.minecraft","version":"1.21.4"},
                {"uid":"net.fabricmc.fabric-loader","version":"0.16.10","disabled":true}
            ]}"#,
        )
        .unwrap();
        let p_disabled = parse_prism_instance_dir(&inst_disabled).unwrap();
        assert_eq!(p_disabled.mc_version, "1.21.4");
        assert_eq!(p_disabled.loader, LoaderKind::Vanilla);
        assert_eq!(p_disabled.loader_version, None);

        let inst_switch = root.join("inst_switch");
        fs::create_dir_all(&inst_switch).unwrap();
        fs::write(
            inst_switch.join("mmc-pack.json"),
            r#"{"components":[
                {"uid":"net.minecraft","version":"1.21.4"},
                {"uid":"net.minecraftforge","version":"47.3.0"},
                {"uid":"net.fabricmc.fabric-loader","version":""}
            ]}"#,
        )
        .unwrap();
        let p_switch = parse_prism_instance_dir(&inst_switch).unwrap();
        assert_eq!(p_switch.loader, LoaderKind::Fabric);
        assert_eq!(p_switch.loader_version, None);

        let inst_cfg_only = root.join("inst_cfg_only");
        fs::create_dir_all(inst_cfg_only.join(".minecraft/mods")).unwrap();
        fs::write(
            inst_cfg_only.join("instance.cfg"),
            "name=CfgOnly\nIntendedVersion=1.21.4\n",
        )
        .unwrap();
        make_mod_jar(&inst_cfg_only.join(".minecraft/mods/sodium.jar"), "sodium");
        let p_cfg = parse_prism_instance_dir(&inst_cfg_only).unwrap();
        assert_eq!(p_cfg.mc_version, "1.21.4");
        assert_eq!(p_cfg.loader, LoaderKind::Fabric);
    }

    #[test]
    fn parse_version_json_meta_handles_neoforge_1201_and_maven_ext() {
        let nf_val: serde_json::Value = serde_json::json!({
            "id": "forge-1.20.1-47.1.106",
            "inheritsFrom": "1.20.1",
            "libraries": [
                {"name": "net.neoforged:forge:1.20.1-47.1.106:universal@jar"}
            ]
        });
        let (mc, loader, lv) = parse_version_json_meta("forge-1.20.1-47.1.106", &nf_val);
        assert_eq!(mc, "1.20.1");
        assert_eq!(loader, LoaderKind::NeoForge);
        assert_eq!(lv.as_deref(), Some("47.1.106"));

        let fab_val: serde_json::Value = serde_json::json!({
            "id": "fabric-loader-0.16.10-1.21.4",
            "inheritsFrom": "1.21.4",
            "libraries": [
                {"name": "net.fabricmc:fabric-loader:0.16.10@jar"}
            ]
        });
        let (mc2, loader2, lv2) = parse_version_json_meta("fabric-loader-0.16.10-1.21.4", &fab_val);
        assert_eq!(mc2, "1.21.4");
        assert_eq!(loader2, LoaderKind::Fabric);
        assert_eq!(lv2.as_deref(), Some("0.16.10"));

        let forge_val: serde_json::Value = serde_json::json!({
            "id": "1.20.1-forge-47.3.0",
            "inheritsFrom": "1.20.1",
            "libraries": [
                {"name": "net.minecraftforge:forge:1.20.1-47.3.0@jar"}
            ]
        });
        let (mc3, loader3, lv3) = parse_version_json_meta("1.20.1-forge-47.3.0", &forge_val);
        assert_eq!(mc3, "1.20.1");
        assert_eq!(loader3, LoaderKind::Forge);
        assert_eq!(lv3.as_deref(), Some("47.3.0"));
    }

    #[test]
    fn infer_profile_metadata_parses_rc_remapped_jars_picks_latest_and_handles_dual_mods() {
        let sandbox = tempfile::tempdir().unwrap();
        let root = sandbox.path();

        let rc_dir = root.join("rc_prof");
        fs::create_dir_all(rc_dir.join(".fabric/remappedJars/minecraft-1.21.4-rc1-0.16.10"))
            .unwrap();
        let (mc, loader, lv) = infer_profile_metadata_safe(&rc_dir);
        assert_eq!(mc, "1.21.4-rc1");
        assert_eq!(loader, LoaderKind::Fabric);
        assert_eq!(lv.as_deref(), Some("0.16.10"));

        let upgraded = root.join("upgraded_prof");
        fs::create_dir_all(upgraded.join(".fabric/remappedJars/minecraft-1.20.1-0.15.11")).unwrap();
        fs::create_dir_all(upgraded.join(".fabric/remappedJars/minecraft-1.21.4-0.16.10")).unwrap();
        fs::write(
            upgraded.join(".fabric/remappedJars/minecraft-1.21.9-0.99.0"),
            b"not-a-dir",
        )
        .unwrap();
        let (mc_up, loader_up, lv_up) = infer_profile_metadata_safe(&upgraded);
        assert_eq!(mc_up, "1.21.4");
        assert_eq!(loader_up, LoaderKind::Fabric);
        assert_eq!(lv_up.as_deref(), Some("0.16.10"));

        let dual_pack = root.join("dual_pack");
        fs::create_dir_all(dual_pack.join("mods")).unwrap();
        for i in 0..26 {
            fs::write(
                dual_pack.join(format!("mods/00_disabled_{i:02}.jar.disabled")),
                b"disabled",
            )
            .unwrap();
        }
        make_custom_mod_jar(
            &dual_pack.join("mods/a-dual-mod.jar"),
            &[
                ("fabric.mod.json", r#"{"schemaVersion":1,"id":"dual"}"#),
                ("quilt.mod.json", r#"{"schema_version":1}"#),
            ],
        );
        make_mod_jar(&dual_pack.join("mods/SODIUM.JAR"), "sodium");
        let (_, dual_loader, _) = infer_profile_metadata_safe(&dual_pack);
        assert_eq!(dual_loader, LoaderKind::Fabric);

        let quilt_pack = root.join("quilt_pack");
        make_mod_jar(&quilt_pack.join("mods/a-sodium.jar"), "sodium");
        make_custom_mod_jar(
            &quilt_pack.join("mods/z-qsl.jar"),
            &[("quilt.mod.json", r#"{"schema_version":1}"#)],
        );
        let (_, quilt_loader, _) = infer_profile_metadata_safe(&quilt_pack);
        assert_eq!(quilt_loader, LoaderKind::Quilt);
    }

    #[test]
    fn migration_preserves_legitimate_secret_and_sqlite_files_skips_session_lock_and_counts_uppercase()
    {
        let sandbox = tempfile::tempdir().unwrap();
        let game_dir = sandbox.path().join("game");
        fs::create_dir_all(game_dir.join("mods")).unwrap();
        fs::create_dir_all(game_dir.join("config")).unwrap();
        fs::create_dir_all(game_dir.join("resourcepacks/Unzipped/assets/mod")).unwrap();
        fs::create_dir_all(game_dir.join("shaderpacks")).unwrap();
        fs::create_dir_all(game_dir.join("saves/My Secret Base/data")).unwrap();
        fs::create_dir_all(game_dir.join("screenshots")).unwrap();

        make_mod_jar(&game_dir.join("mods/secretroomsmod-1.20.1.JAR"), "secretrooms");
        fs::write(game_dir.join("mods/OLD.JAR.DISABLED"), b"disabled").unwrap();
        fs::write(game_dir.join("config/secretrooms.toml"), "ok = true\n").unwrap();
        fs::write(game_dir.join("config/accounts.json"), r#"{"token":"x"}"#).unwrap();
        fs::write(game_dir.join("resourcepacks/PACK.ZIP"), b"zip").unwrap();
        fs::write(
            game_dir.join("resourcepacks/Unzipped/assets/mod/token.png"),
            b"png",
        )
        .unwrap();
        fs::write(game_dir.join("shaderpacks/SHADER.ZIP"), b"zip").unwrap();
        fs::write(game_dir.join("saves/My Secret Base/level.dat"), b"nbt").unwrap();
        fs::write(
            game_dir.join("saves/My Secret Base/data/DistantHorizons.sqlite"),
            b"sqlite",
        )
        .unwrap();
        fs::write(game_dir.join("saves/My Secret Base/session.lock"), b"lock").unwrap();
        fs::write(game_dir.join("screenshots/my_secret_base.PNG"), b"png").unwrap();

        let profile = build_profile_stats(
            "test:1".to_string(),
            ExternalLauncherKind::CustomFolder,
            "MyPack".to_string(),
            "1.20.1".to_string(),
            LoaderKind::Fabric,
            None,
            game_dir,
            false,
        );
        assert_eq!(profile.mod_count, 2);
        assert_eq!(profile.resourcepack_count, 2);
        assert_eq!(profile.shader_count, 1);
        assert_eq!(profile.world_count, 1);
        assert_eq!(profile.screenshot_count, 1);
        assert!(profile.has_config_dir);

        let target_home = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(target_home.path().to_path_buf());
        paths.ensure_all().unwrap();
        let selection = MigrationSelection {
            copy_saves: true,
            copy_screenshots: true,
            ..MigrationSelection::default()
        };
        let (rec, _) = execute_migration(&paths, &profile, &selection).unwrap();

        assert!(rec.dir.join("mods/secretroomsmod-1.20.1.JAR").is_file());
        assert!(rec.dir.join("mods/OLD.JAR.DISABLED").is_file());
        assert!(rec.dir.join("config/secretrooms.toml").is_file());
        assert!(!rec.dir.join("config/accounts.json").exists());
        assert!(rec.dir.join("resourcepacks/PACK.ZIP").is_file());
        assert!(
            rec.dir
                .join("resourcepacks/Unzipped/assets/mod/token.png")
                .is_file()
        );
        assert!(rec.dir.join("shaderpacks/SHADER.ZIP").is_file());
        assert!(rec.dir.join("saves/My Secret Base/level.dat").is_file());
        assert!(
            rec.dir
                .join("saves/My Secret Base/data/DistantHorizons.sqlite")
                .is_file()
        );
        assert!(!rec.dir.join("saves/My Secret Base/session.lock").exists());
        assert!(rec.dir.join("screenshots/my_secret_base.PNG").is_file());
    }

    #[cfg(unix)]
    #[test]
    fn build_profile_stats_ignores_top_level_symlinks_and_migration_rolls_back_on_error() {
        use std::os::unix::fs::{PermissionsExt, symlink};

        let sandbox = tempfile::tempdir().unwrap();
        let external = sandbox.path().join("external");
        fs::create_dir_all(external.join("mods")).unwrap();
        fs::create_dir_all(external.join("config")).unwrap();
        fs::create_dir_all(external.join("resourcepacks")).unwrap();
        fs::create_dir_all(external.join("shaderpacks")).unwrap();
        fs::create_dir_all(external.join("saves/World1")).unwrap();
        fs::create_dir_all(external.join("screenshots")).unwrap();
        make_mod_jar(&external.join("mods/sodium.jar"), "sodium");
        fs::write(external.join("config/sodium.json"), "{}").unwrap();
        fs::write(external.join("resourcepacks/p.zip"), b"zip").unwrap();
        fs::write(external.join("shaderpacks/s.zip"), b"zip").unwrap();
        fs::write(external.join("screenshots/a.png"), b"png").unwrap();
        fs::write(external.join("options.txt"), "fov:0.5\n").unwrap();
        let mut servers_nbt = vec![10u8];
        servers_nbt.extend_from_slice(&0u16.to_be_bytes());
        servers_nbt.push(9);
        servers_nbt.extend_from_slice(&7u16.to_be_bytes());
        servers_nbt.extend_from_slice(b"servers");
        servers_nbt.push(10);
        servers_nbt.extend_from_slice(&1i32.to_be_bytes());
        servers_nbt.push(8);
        servers_nbt.extend_from_slice(&4u16.to_be_bytes());
        servers_nbt.extend_from_slice(b"name");
        servers_nbt.extend_from_slice(&4u16.to_be_bytes());
        servers_nbt.extend_from_slice(b"Test");
        servers_nbt.push(8);
        servers_nbt.extend_from_slice(&2u16.to_be_bytes());
        servers_nbt.extend_from_slice(b"ip");
        servers_nbt.extend_from_slice(&9u16.to_be_bytes());
        servers_nbt.extend_from_slice(b"localhost");
        servers_nbt.push(0);
        servers_nbt.push(0);
        fs::write(external.join("servers.dat"), &servers_nbt).unwrap();
        assert_eq!(read_servers_dat(&external).len(), 1);

        let game_dir = sandbox.path().join("linked_game");
        fs::create_dir_all(&game_dir).unwrap();
        for name in [
            "mods",
            "config",
            "resourcepacks",
            "shaderpacks",
            "saves",
            "screenshots",
            "options.txt",
            "servers.dat",
        ] {
            symlink(external.join(name), game_dir.join(name)).unwrap();
        }

        let stats = build_profile_stats(
            "test:sym".to_string(),
            ExternalLauncherKind::CustomFolder,
            "Linked".to_string(),
            "1.21.4".to_string(),
            LoaderKind::Fabric,
            None,
            game_dir,
            false,
        );
        assert_eq!(stats.mod_count, 0);
        assert_eq!(stats.resourcepack_count, 0);
        assert_eq!(stats.shader_count, 0);
        assert_eq!(stats.world_count, 0);
        assert_eq!(stats.screenshot_count, 0);
        assert_eq!(stats.server_count, 0);
        assert!(!stats.has_options_txt);
        assert!(!stats.has_config_dir);

        let failing_game = sandbox.path().join("failing_game");
        fs::create_dir_all(failing_game.join("config")).unwrap();
        let unreadable = failing_game.join("config/locked.toml");
        fs::write(&unreadable, "secret = 1\n").unwrap();
        fs::set_permissions(&unreadable, fs::Permissions::from_mode(0o000)).unwrap();

        if fs::File::open(&unreadable).is_err() {
            let target_home = tempfile::tempdir().unwrap();
            let paths = LauncherPaths::new(target_home.path().to_path_buf());
            paths.ensure_all().unwrap();
            let failing_profile = build_profile_stats(
                "test:fail".to_string(),
                ExternalLauncherKind::CustomFolder,
                "WillFail".to_string(),
                "1.21.4".to_string(),
                LoaderKind::Fabric,
                None,
                failing_game,
                false,
            );
            let res = execute_migration(&paths, &failing_profile, &MigrationSelection::default());
            assert!(res.is_err());
            let remaining: Vec<_> = fs::read_dir(paths.instances_dir())
                .unwrap()
                .flatten()
                .collect();
            assert!(remaining.is_empty());
        }

        let _ = fs::set_permissions(&unreadable, fs::Permissions::from_mode(0o644));
    }

    #[test]
    fn extract_mc_version_token_handles_17_18_19_and_rejects_mid_semver() {
        assert_eq!(
            extract_mc_version_token("quilt-loader-0.26.4-1.21.1").as_deref(),
            Some("1.21.1")
        );
        assert_eq!(
            extract_mc_version_token("neoforge-21.1.15-1.21.1").as_deref(),
            Some("1.21.1")
        );
        assert_eq!(
            extract_mc_version_token("forge-47.1.10-1.20.1").as_deref(),
            Some("1.20.1")
        );
        assert_eq!(extract_mc_version_token("21.1.15"), None);
        assert_eq!(extract_mc_version_token("0.26.4"), None);
        assert_eq!(extract_mc_version_token("1.7").as_deref(), Some("1.7"));
        assert_eq!(extract_mc_version_token("1.8").as_deref(), Some("1.8"));
        assert_eq!(extract_mc_version_token("1.9").as_deref(), Some("1.9"));
        assert_eq!(
            extract_mc_version_token("1.8-OptiFine_HD_U_M5").as_deref(),
            Some("1.8")
        );
        assert_eq!(extract_mc_version_token("26.1").as_deref(), Some("26.1"));
    }
}
