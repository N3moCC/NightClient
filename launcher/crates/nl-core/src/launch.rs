use crate::config::LauncherConfig;
use crate::crash::{CrashDiagnosis, analyze_crash, has_fresh_crash_report};
use crate::instance::{
    INSTANCE_FILE_NAME, InstanceConfig, InstanceRecord, LoaderKind, save_instance_config,
};
use crate::loaders::resolve_loader_profile;
use crate::mojang::{
    AssetIndexFile, VersionProfile, ensure_vanilla_profile, expand_profile_arguments,
    extract_native_jar, required_java_for_profile, resolve_libraries,
};
use crate::redact::redact_log_line;
use chrono::Utc;
use nl_auth::{
    Account, AccountKind, LaunchCredentials, load_accounts, resolve_launch_credentials,
    save_accounts,
};
use nl_java::{
    JavaRuntime, build_jvm_args_for_launch, install_java_runtime, probe_java_runtime, scan_java_runtimes,
    select_best_runtime, split_shell_args,
};
use nl_net::{DownloadItem, ExpectedHash, NetClient, compute_sha256_file, verify_file_sync};
use nl_night::{
    JarResolveRequest, NightClientManifest, VisualsCompatibility, evaluate_compatibility,
    install_mod_jar, remove_managed_mod, resolve_or_download_jar, sync_after_exit,
    sync_before_launch,
};
use nl_platform::{
    LaunchEnvironment, LauncherPaths, SecretStore, available_memory_mb, configure_game_command,
    current_mojang_os, read_json_with_backup, terminate_process,
};
use std::collections::{HashMap, HashSet};
use std::fs;
use std::io::Write;
use std::path::{Component, Path, PathBuf};
use std::process::Stdio;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::time::{Duration, Instant, SystemTime};
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::sync::mpsc;
use tokio_util::sync::CancellationToken;

const SHUTDOWN_QUIET_GRACE: Duration = Duration::from_secs(30);
const SHUTDOWN_SIGKILL_GRACE: Duration = Duration::from_secs(15);

#[derive(Debug, Clone)]
pub enum LaunchStage {
    Authenticating { username: String },
    CheckingJava,
    ResolvingProfile { mc_version: String, loader: LoaderKind },
    InstallingJava { major: u32, downloaded_mb: f32, total_mb: f32 },
    VerifyingFiles,
    DownloadingFiles { completed: usize, total: usize, mb_per_sec: f32, current: String },
    PreparingNightClient,
    StartingJvm { runtime_label: String },
}

#[derive(Debug, Clone, Default)]
pub struct LaunchOptions {
    pub quick_play_server: Option<String>,
    pub active_nc_theme_path: Option<PathBuf>,
    pub repair_files: bool,
    pub repair_only: bool,
}

#[derive(Debug, Clone)]
pub struct LaunchRequest {
    pub instance: InstanceRecord,
    pub account: Account,
    pub config: LauncherConfig,
    pub night_manifest: NightClientManifest,
    pub options: LaunchOptions,
}

#[derive(Debug, Clone)]
pub enum LaunchEvent {
    Progress {
        instance_id: String,
        stage: LaunchStage,
        progress: f32,
    },
    LogLine {
        instance_id: String,
        line: String,
    },
    RepairCompleted {
        instance_id: String,
        repaired_files: usize,
    },
    Started {
        instance_id: String,
        pid: u32,
    },
    Exited {
        instance_id: String,
        exit_code: Option<i32>,
        playtime_secs: u64,
        diagnosis: Option<CrashDiagnosis>,
    },
    Failed {
        instance_id: String,
        message: String,
    },
}

pub async fn prepare_and_launch_instance(
    paths: LauncherPaths,
    net: NetClient,
    mut req: LaunchRequest,
    cancel: CancellationToken,
    user_stopped: Arc<AtomicBool>,
    tx: mpsc::UnboundedSender<LaunchEvent>,
) {
    let instance_id = req.instance.config.id.clone();
    let emit = |stage: LaunchStage, progress: f32| {
        if cancel.is_cancelled() {
            return;
        }
        let _ = tx.send(LaunchEvent::Progress {
            instance_id: instance_id.clone(),
            stage,
            progress: progress.clamp(0.0, 1.0),
        });
    };

    if let Err(err) = run_pipeline(&paths, &net, &mut req, &cancel, &user_stopped, &tx, &emit).await
        && !cancel.is_cancelled()
    {
        let _ = tx.send(LaunchEvent::Failed {
            instance_id,
            message: err,
        });
    }
}

async fn run_pipeline(
    paths: &LauncherPaths,
    net: &NetClient,
    req: &mut LaunchRequest,
    cancel: &CancellationToken,
    user_stopped: &Arc<AtomicBool>,
    tx: &mpsc::UnboundedSender<LaunchEvent>,
    emit: &impl Fn(LaunchStage, f32),
) -> Result<(), String> {
    check_cancelled(cancel)?;
    let instance_id = req.instance.config.id.clone();
    let instance_dir = req.instance.dir.clone();
    let mc_ver = req.instance.config.mc_version.clone();
    if !is_safe_path_segment(&mc_ver) {
        return Err(format!("Invalid Minecraft version identifier: {mc_ver:?}"));
    }
    if let Some(lv) = req
        .instance
        .config
        .loader_version
        .as_deref()
        .filter(|s| !s.trim().is_empty())
        && !is_safe_path_segment(lv)
    {
        return Err(format!("Invalid loader version identifier: {lv:?}"));
    }

    paths.ensure_all().map_err(|e| e.to_string())?;
    if !instance_dir.is_dir() {
        return Err("Instance folder no longer exists".to_string());
    }

    let creds = if req.options.repair_only {
        None
    } else {
        check_cancelled(cancel)?;
        hydrate_account_from_disk(paths, &mut req.account);
        emit(
            LaunchStage::Authenticating {
                username: req.account.username.clone(),
            },
            0.04,
        );
        let secrets = SecretStore::new(paths.vault_file());
        let prev_username = req.account.username.clone();
        let prev_skin_url = req.account.skin_url.clone();
        let prev_token_expires_at = req.account.token_expires_at;
        let resolved = resolve_launch_credentials(
            net,
            &secrets,
            &mut req.account,
            req.config.ms_client_id.as_deref(),
            cancel,
        )
        .await
        .map_err(|e| e.to_string())?;
        if req.account.username != prev_username
            || req.account.skin_url != prev_skin_url
            || req.account.token_expires_at != prev_token_expires_at
        {
            persist_refreshed_account(paths, &req.account);
        }
        Some(resolved)
    };
    check_cancelled(cancel)?;

    emit(LaunchStage::CheckingJava, 0.08);
    let mut runtimes = scan_java_runtimes(&paths.runtimes_dir(), &paths.java_probes_file());
    check_cancelled(cancel)?;

    emit(
        LaunchStage::ResolvingProfile {
            mc_version: mc_ver.clone(),
            loader: req.instance.config.loader,
        },
        0.10,
    );
    let vanilla_profile = ensure_vanilla_profile(net, paths, &mc_ver, cancel)
        .await
        .map_err(|e| e.to_string())?;
    check_cancelled(cancel)?;
    let required_java = required_java_for_profile(&vanilla_profile);

    let chosen_runtime = if let Some(override_path) = req
        .instance
        .config
        .java_path_override
        .as_deref()
        .filter(|p| !p.trim().is_empty())
        .or_else(|| {
            req.config
                .default_java_path
                .as_deref()
                .filter(|p| !p.trim().is_empty())
        }) {
        resolve_override_runtime(override_path, &runtimes, required_java)
    } else if let Some(rt) = select_best_runtime(&runtimes, required_java) {
        rt.clone()
    } else {
        check_cancelled(cancel)?;
        emit(
            LaunchStage::InstallingJava {
                major: required_java,
                downloaded_mb: 0.0,
                total_mb: 0.0,
            },
            0.14,
        );
        let tx_java = tx.clone();
        let iid = instance_id.clone();
        let cancel_java = cancel.clone();
        let installed = install_java_runtime(
            net,
            &paths.runtimes_dir(),
            required_java,
            cancel,
            move |done, total| {
                if cancel_java.is_cancelled() {
                    return;
                }
                let frac = if total > 0 {
                    done as f32 / total as f32
                } else {
                    0.0
                };
                let _ = tx_java.send(LaunchEvent::Progress {
                    instance_id: iid.clone(),
                    stage: LaunchStage::InstallingJava {
                        major: required_java,
                        downloaded_mb: done as f32 / 1_048_576.0,
                        total_mb: total as f32 / 1_048_576.0,
                    },
                    progress: 0.14 + frac * 0.12,
                });
            },
        )
        .await
        .map_err(|e| e.to_string())?;
        runtimes.push(installed.clone());
        installed
    };
    check_cancelled(cancel)?;

    emit(
        LaunchStage::ResolvingProfile {
            mc_version: mc_ver.clone(),
            loader: req.instance.config.loader,
        },
        0.28,
    );
    let (profile, resolved_loader_ver) = resolve_loader_profile(
        net,
        paths,
        &mc_ver,
        req.instance.config.loader,
        req.instance.config.loader_version.as_deref(),
        Some(chosen_runtime.path.as_path()),
        cancel,
    )
    .await
    .map_err(|e| e.to_string())?;
    check_cancelled(cancel)?;
    if !is_safe_path_segment(&profile.id) {
        return Err(format!("Invalid version profile id: {:?}", profile.id));
    }

    emit(LaunchStage::VerifyingFiles, 0.32);
    let mut download_queue: Vec<DownloadItem> = Vec::new();

    let versions_dir = paths.versions_dir();
    let client_jar = versions_dir.join(&mc_ver).join(format!("{mc_ver}.jar"));
    ensure_path_within_base(&versions_dir, &client_jar, "client jar")?;
    if let Some(ref dl) = profile.downloads
        && let Some(ref client) = dl.client
    {
        check_cancelled(cancel)?;
        let expected_hash = client.sha1.clone().map(ExpectedHash::Sha1);
        let needs_dl = (req.options.repair_files && expected_hash.is_none())
            || !verify_file_sync(&client_jar, expected_hash.as_ref(), client.size);
        if needs_dl {
            download_queue.push(DownloadItem {
                urls: vec![client.url.clone()],
                dest: client_jar.clone(),
                expected_hash,
                expected_size: client.size,
                label: format!("client-{mc_ver}.jar"),
            });
        }
    }

    let libraries_dir = paths.libraries_dir();
    let resolved_libs = resolve_libraries(&profile, &libraries_dir);
    for lib in &resolved_libs {
        check_cancelled(cancel)?;
        ensure_path_within_base(&libraries_dir, &lib.local_path, "library")?;
        if let Some(ref dl) = lib.download {
            ensure_path_within_base(&libraries_dir, &dl.dest, &dl.label)?;
            let needs_dl = (req.options.repair_files && dl.expected_hash.is_none())
                || !verify_file_sync(&dl.dest, dl.expected_hash.as_ref(), dl.expected_size);
            if needs_dl {
                download_queue.push(dl.clone());
            }
        }
    }

    let mut asset_index_id = profile.assets.clone().unwrap_or_else(|| mc_ver.clone());
    let mut idx_repaired = 0usize;
    if let Some(ref idx) = profile.asset_index {
        check_cancelled(cancel)?;
        if !is_safe_path_segment(&idx.id) {
            return Err(format!("Invalid asset index id: {:?}", idx.id));
        }
        asset_index_id = idx.id.clone();
        let indexes_dir = paths.assets_dir().join("indexes");
        let idx_dest = indexes_dir.join(format!("{}.json", idx.id));
        ensure_path_within_base(&indexes_dir, &idx_dest, "asset index")?;
        let idx_item = DownloadItem {
            urls: vec![idx.url.clone()],
            dest: idx_dest.clone(),
            expected_hash: idx.sha1.clone().map(ExpectedHash::Sha1),
            expected_size: idx.size,
            label: format!("assets-{}.json", idx.id),
        };
        let idx_needs_dl = (req.options.repair_files && idx_item.expected_hash.is_none())
            || !verify_file_sync(
                &idx_dest,
                idx_item.expected_hash.as_ref(),
                idx_item.expected_size,
            );
        if idx_needs_dl {
            let mut idx_guard = RepairBackupGuard::new();
            if req.options.repair_files && idx_item.expected_hash.is_none() {
                idx_guard.stage(&idx_dest).map_err(|e| {
                    format!("Failed to prepare {} for repair: {e}", idx_dest.display())
                })?;
            }
            net.download_file(&idx_item, cancel, |_| {})
                .await
                .map_err(|e| e.to_string())?;
            if idx_guard.commit_and_count_unchanged() == 0 {
                idx_repaired = 1;
            }
        }
        check_cancelled(cancel)?;

        if let Ok(raw) = fs::read(&idx_dest)
            && let Ok(parsed) = serde_json::from_slice::<AssetIndexFile>(&raw)
        {
            let objects_dir = paths.assets_dir().join("objects");
            for obj in parsed.objects.values() {
                check_cancelled(cancel)?;
                if !is_valid_sha1_hex(&obj.hash) {
                    return Err(format!(
                        "Invalid asset object hash in asset index: {:?}",
                        obj.hash
                    ));
                }
                let hash_lower = obj.hash.to_ascii_lowercase();
                let prefix = &hash_lower[..2];
                let dest = objects_dir.join(prefix).join(&hash_lower);
                let expected = ExpectedHash::Sha1(hash_lower.clone());
                let needs_dl = if req.options.repair_files {
                    !verify_file_sync(&dest, Some(&expected), Some(obj.size))
                } else {
                    !dest.is_file()
                };
                if needs_dl {
                    download_queue.push(DownloadItem {
                        urls: vec![format!(
                            "https://resources.download.minecraft.net/{prefix}/{hash_lower}"
                        )],
                        dest,
                        expected_hash: Some(expected),
                        expected_size: Some(obj.size),
                        label: hash_lower[..8].to_string(),
                    });
                }
            }
        }
    }

    let mut seen_dests: HashSet<PathBuf> = HashSet::with_capacity(download_queue.len());
    download_queue.retain(|item| seen_dests.insert(item.dest.clone()));
    check_cancelled(cancel)?;

    let mut repair_guard = RepairBackupGuard::new();
    if req.options.repair_files {
        for item in &download_queue {
            check_cancelled(cancel)?;
            if item.expected_hash.is_none() {
                repair_guard.stage(&item.dest).map_err(|e| {
                    format!("Failed to prepare {} for repair: {e}", item.dest.display())
                })?;
            } else {
                let name = item
                    .dest
                    .file_name()
                    .and_then(|n| n.to_str())
                    .unwrap_or("download");
                let _ = fs::remove_file(item.dest.with_file_name(format!("{name}.part")));
            }
        }
    }

    let queued_count = download_queue.len();
    if !download_queue.is_empty() {
        let tx_dl = tx.clone();
        let iid = instance_id.clone();
        let cancel_dl = cancel.clone();
        net.download_batch(download_queue, cancel, move |p| {
            if cancel_dl.is_cancelled() {
                return;
            }
            let frac = if p.total_files > 0 {
                p.completed_files as f32 / p.total_files as f32
            } else {
                1.0
            };
            let _ = tx_dl.send(LaunchEvent::Progress {
                instance_id: iid.clone(),
                stage: LaunchStage::DownloadingFiles {
                    completed: p.completed_files,
                    total: p.total_files,
                    mb_per_sec: p.bytes_per_sec as f32 / 1_048_576.0,
                    current: p.current_label,
                },
                progress: 0.34 + frac * 0.50,
            });
        })
        .await
        .map_err(|e| e.to_string())?;
    }
    let unchanged_unhashed = repair_guard.commit_and_count_unchanged();
    let repaired_count = queued_count
        .saturating_sub(unchanged_unhashed)
        .saturating_add(idx_repaired);
    check_cancelled(cancel)?;

    let natives_dir = versions_dir.join(&profile.id).join("natives");
    ensure_path_within_base(&versions_dir, &natives_dir, "natives directory")?;
    fs::create_dir_all(&natives_dir).map_err(|e| e.to_string())?;
    for lib in &resolved_libs {
        check_cancelled(cancel)?;
        if lib.extract_to_natives && lib.local_path.is_file() {
            extract_native_jar(&lib.local_path, &natives_dir).map_err(|e| {
                format!(
                    "Failed to extract native library {}: {e}",
                    lib.local_path.display()
                )
            })?;
        }
    }
    check_cancelled(cancel)?;

    if req.options.repair_only {
        let _ = tx.send(LaunchEvent::RepairCompleted {
            instance_id,
            repaired_files: repaired_count,
        });
        return Ok(());
    }

    let creds = creds.ok_or_else(|| "missing account credentials".to_string())?;

    if req.instance.config.nightclient_enabled {
        check_cancelled(cancel)?;
        emit(LaunchStage::PreparingNightClient, 0.88);
        let compat = evaluate_compatibility(
            &req.night_manifest,
            req.config.nightclient_channel,
            &mc_ver,
            req.instance.config.loader.id(),
            resolved_loader_ver
                .as_deref()
                .or(req.instance.config.loader_version.as_deref()),
        );
        match compat {
            VisualsCompatibility::Ready => {
                let local_override = std::env::var("NIGHTLAUNCHER_LOCAL_JAR")
                    .ok()
                    .filter(|s| !s.trim().is_empty())
                    .map(PathBuf::from);
                let jar_path = resolve_or_download_jar(
                    net,
                    paths,
                    &JarResolveRequest {
                        manifest: &req.night_manifest,
                        channel: req.config.nightclient_channel,
                        mc_version: &mc_ver,
                        local_override: local_override.as_deref(),
                        public_key_hex: None,
                    },
                    cancel,
                )
                .await
                .map_err(|e| e.to_string())?;
                check_cancelled(cancel)?;

                let installed_name = install_mod_jar(
                    &jar_path,
                    &instance_dir,
                    req.instance
                        .config
                        .nightclient_managed_jar
                        .as_deref()
                        .filter(|n| is_safe_path_segment(n)),
                )
                .map_err(|e| e.to_string())?;
                if req.instance.config.nightclient_managed_jar.as_deref()
                    != Some(installed_name.as_str())
                {
                    req.instance.config.nightclient_managed_jar = Some(installed_name.clone());
                    let _ = update_instance_config_on_disk(&instance_dir, |cfg| {
                        if cfg.nightclient_enabled {
                            cfg.nightclient_managed_jar = Some(installed_name);
                        }
                    });
                }

                check_cancelled(cancel)?;
                if req.instance.config.nightclient_shared_profile {
                    let _ = sync_before_launch(
                        &paths.nightclient_shared_config_dir(),
                        &instance_dir,
                        req.options.active_nc_theme_path.as_deref(),
                    );
                }
            }
            other => {
                return Err(format!(
                    "NightClient visuals incompatible with this instance: {other:?}"
                ));
            }
        }
    } else {
        check_cancelled(cancel)?;
        remove_managed_mod(
            &instance_dir,
            req.instance
                .config
                .nightclient_managed_jar
                .as_deref()
                .filter(|n| is_safe_path_segment(n)),
        );
        if req.instance.config.nightclient_managed_jar.is_some() {
            req.instance.config.nightclient_managed_jar = None;
            let _ = update_instance_config_on_disk(&instance_dir, |cfg| {
                if !cfg.nightclient_enabled {
                    cfg.nightclient_managed_jar = None;
                }
            });
        }
    }

    check_cancelled(cancel)?;
    emit(
        LaunchStage::StartingJvm {
            runtime_label: chosen_runtime.version_label.clone(),
        },
        0.94,
    );
    let cp_sep = current_mojang_os().classpath_separator();
    let mut cp_entries: Vec<String> = resolved_libs
        .iter()
        .filter(|l| !l.extract_to_natives && l.local_path.is_file())
        .map(|l| l.local_path.to_string_lossy().to_string())
        .collect();
    if client_jar.is_file() {
        cp_entries.push(client_jar.to_string_lossy().to_string());
    }
    let classpath = cp_entries.join(cp_sep);

    let vars = build_launch_vars(&LaunchVarsContext {
        paths,
        instance_dir: &instance_dir,
        profile: &profile,
        creds: &creds,
        natives_dir: &natives_dir,
        asset_index_id: &asset_index_id,
        classpath: &classpath,
        cp_sep,
        nightclient_enabled: req.instance.config.nightclient_enabled,
    });

    let (mut profile_jvm_args, mut game_args) = expand_profile_arguments(&profile, &vars);

    check_cancelled(cancel)?;
    if chosen_runtime.major >= 9 && classpath.len() > 8000 {
        let argfile_path = instance_dir.join(".nightclient-cp.args");
        if write_classpath_argfile(&argfile_path, &classpath).is_ok() {
            replace_cp_with_argfile(&mut profile_jvm_args, &argfile_path);
        }
    }

    let memory_mb = req
        .instance
        .config
        .memory_mb_override
        .unwrap_or(req.config.default_memory_mb);
    let perf_profile = req
        .instance
        .config
        .performance_profile_override
        .unwrap_or(req.config.performance_profile);
    let turbo_active = req.instance.config.nightclient_enabled
        && req
            .instance
            .config
            .effective_turbo_mode(req.config.default_turbo_mode);
    let combined_extra_jvm = format!(
        "{} {}",
        req.config.extra_jvm_args, req.instance.config.extra_jvm_args
    );

    let available_mb = available_memory_mb();
    let (mut final_args, initial_heap_adjustment) = build_jvm_args_for_launch(
        &chosen_runtime, perf_profile, memory_mb, &combined_extra_jvm, available_mb,
    );
    if let (Some(available), Some(initial)) = (available_mb, initial_heap_adjustment) {
        let _ = tx.send(LaunchEvent::LogLine {
            instance_id: instance_id.clone(),
            line: format!(
                "[Launcher] {available} MiB RAM available. Starting Java with {initial} MiB initial heap and {} MiB maximum heap.",
                memory_mb.max(1024),
            ),
        });
    }
    if req.config.use_mangohud && std::thread::available_parallelism().is_ok_and(|cpus| cpus.get() <= 2) {
        let _ = tx.send(LaunchEvent::LogLine {
            instance_id: instance_id.clone(),
            line: "[Launcher] One or two logical CPUs are available. If frames stutter, compare frame times with the MangoHud overlay disabled.".to_string(),
        });
    }
    if turbo_active {
        final_args.push("-Dnightclient.turbo=true".to_string());
        final_args.push("-Dnightclient.native.enabled=true".to_string());
        if let Some(native_lib) = discover_local_native_lib(paths) {
            final_args.push(format!(
                "-Dnightclient.native.path={}",
                native_lib.to_string_lossy()
            ));
        }
        let _ = tx.send(LaunchEvent::LogLine {
            instance_id: instance_id.clone(),
            line: format!(
                "[NightClient Turbo] Native acceleration requested; JVM profile: {perf_profile:?}"
            ),
        });
    }
    final_args.extend(profile_jvm_args);
    final_args.push(
        profile
            .main_class
            .clone()
            .unwrap_or_else(|| "net.minecraft.client.main.Main".to_string()),
    );

    if let Some(ref srv) = req.options.quick_play_server
        && !srv.trim().is_empty()
    {
        append_quick_play_args(&mut game_args, &mc_ver, srv.trim());
    }

    let combined_extra_game = format!(
        "{} {}",
        req.config.extra_game_args, req.instance.config.extra_game_args
    );
    game_args.extend(split_shell_args(&combined_extra_game));
    final_args.extend(game_args);

    let env = LaunchEnvironment {
        gpu_preference: req.config.gpu_preference,
        use_gamemode: req.config.use_gamemode,
        use_mangohud: req.config.use_mangohud,
        extra_env: Vec::new(),
    };
    let mut cmd = configure_game_command(
        &chosen_runtime.path.to_string_lossy(),
        &final_args,
        &env,
    );
    cmd.current_dir(&instance_dir)
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());

    check_cancelled(cancel)?;
    let mut child = cmd
        .spawn()
        .map_err(|e| format!("Failed to spawn Java ({}): {e}", chosen_runtime.path.display()))?;
    if cancel.is_cancelled() {
        let cancel_pid = child.id().unwrap_or(0);
        if cancel_pid > 0 {
            let _ =
                tokio::task::spawn_blocking(move || terminate_process(cancel_pid, true)).await;
        } else {
            let _ = child.start_kill();
        }
        let _ = child.wait().await;
        return Err("Operation cancelled".to_string());
    }
    let pid = child.id().unwrap_or(0);
    let started_sys = SystemTime::now();
    let started_inst = Instant::now();

    let _ = tx.send(LaunchEvent::Started {
        instance_id: instance_id.clone(),
        pid,
    });

    let log_dir = instance_dir.join("logs");
    let _ = fs::create_dir_all(&log_dir);
    let process_log_file = fs::File::create(log_dir.join("launcher-process.log")).ok();
    let shared_log_file = Arc::new(std::sync::Mutex::new(process_log_file));
    let tail_buf = Arc::new(std::sync::Mutex::new(Vec::<String>::new()));
    let stopping_seen = Arc::new(AtomicBool::new(false));
    let last_output_ms = Arc::new(AtomicU64::new(0));

    let spawn_reader = |reader: Option<tokio::process::ChildStdout>,
                        err_reader: Option<tokio::process::ChildStderr>| {
        let tx_l = tx.clone();
        let iid = instance_id.clone();
        let lf = Arc::clone(&shared_log_file);
        let tb = Arc::clone(&tail_buf);
        let stop_flag = Arc::clone(&stopping_seen);
        let last_out = Arc::clone(&last_output_ms);

        tokio::spawn(async move {
            let mut in_chat_burst = false;
            let mut handle_line = |raw: String, has_more_buffered: bool| {
                let clean = redact_log_line(&raw);
                if clean.contains("[CHAT]") {
                    stop_flag.store(false, Ordering::Release);
                    in_chat_burst = has_more_buffered;
                } else if in_chat_burst {
                    in_chat_burst = has_more_buffered;
                } else if is_client_shutdown_line(&clean) {
                    stop_flag.store(true, Ordering::Release);
                }
                last_out.store(started_inst.elapsed().as_millis() as u64, Ordering::Release);
                if let Ok(mut guard) = lf.lock()
                    && let Some(ref mut f) = *guard
                {
                    let _ = writeln!(f, "{clean}");
                }
                if let Ok(mut buf) = tb.lock() {
                    if buf.len() >= 400 {
                        buf.remove(0);
                    }
                    buf.push(clean.clone());
                }
                let _ = tx_l.send(LaunchEvent::LogLine {
                    instance_id: iid.clone(),
                    line: clean,
                });
            };

            if let Some(out) = reader {
                let mut br = BufReader::new(out);
                let mut raw = Vec::new();
                while br.read_until(b'\n', &mut raw).await.unwrap_or(0) > 0 {
                    while matches!(raw.last(), Some(b'\n' | b'\r')) {
                        raw.pop();
                    }
                    let has_more = !br.buffer().is_empty();
                    handle_line(String::from_utf8_lossy(&raw).into_owned(), has_more);
                    raw.clear();
                }
            }
            if let Some(err) = err_reader {
                let mut br = BufReader::new(err);
                let mut raw = Vec::new();
                while br.read_until(b'\n', &mut raw).await.unwrap_or(0) > 0 {
                    while matches!(raw.last(), Some(b'\n' | b'\r')) {
                        raw.pop();
                    }
                    let has_more = !br.buffer().is_empty();
                    handle_line(String::from_utf8_lossy(&raw).into_owned(), has_more);
                    raw.clear();
                }
            }
        })
    };

    let t_out = spawn_reader(child.stdout.take(), None);
    let t_err = spawn_reader(None, child.stderr.take());

    let mut wd_tick = tokio::time::interval_at(
        tokio::time::Instant::now() + Duration::from_millis(500),
        Duration::from_millis(500),
    );
    wd_tick.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
    let mut sigterm_sent_at: Option<Instant> = None;
    let mut sigkill_sent = false;
    let mut was_watchdog = false;

    let wait_res = loop {
        tokio::select! {
            biased;
            res = child.wait() => break res,
            _ = wd_tick.tick(), if !sigkill_sent => {
                if !stopping_seen.load(Ordering::Acquire) {
                    sigterm_sent_at = None;
                    continue;
                }
                if pid == 0 {
                    continue;
                }
                let now_ms = started_inst.elapsed().as_millis() as u64;
                let last_ms = last_output_ms.load(Ordering::Acquire);
                let quiet_ms = now_ms.saturating_sub(last_ms);
                match sigterm_sent_at {
                    Some(term_at) if term_at.elapsed() >= SHUTDOWN_SIGKILL_GRACE => {
                        match child.try_wait() {
                            Ok(Some(st)) => break Ok(st),
                            Err(e) => break Err(e),
                            Ok(None) => {}
                        }
                        tracing::warn!(
                            "Watchdog: JVM pid {pid} ignored SIGTERM for {}s, sending SIGKILL",
                            SHUTDOWN_SIGKILL_GRACE.as_secs()
                        );
                        let signalled =
                            tokio::task::spawn_blocking(move || terminate_process(pid, true))
                                .await
                                .unwrap_or(false);
                        if signalled {
                            was_watchdog = true;
                        }
                        sigkill_sent = true;
                    }
                    Some(_) => {}
                    None if quiet_ms >= SHUTDOWN_QUIET_GRACE.as_millis() as u64 => {
                        match child.try_wait() {
                            Ok(Some(st)) => break Ok(st),
                            Err(e) => break Err(e),
                            Ok(None) => {}
                        }
                        tracing::warn!(
                            "Watchdog: JVM pid {pid} hung quietly for {}s after Stopping, sending SIGTERM",
                            SHUTDOWN_QUIET_GRACE.as_secs()
                        );
                        let signalled =
                            tokio::task::spawn_blocking(move || terminate_process(pid, false))
                                .await
                                .unwrap_or(false);
                        if signalled {
                            was_watchdog = true;
                        }
                        sigterm_sent_at = Some(Instant::now());
                    }
                    None => {}
                }
            }
        }
    };

    let status = match wait_res {
        Ok(s) => s,
        Err(e) => {
            t_out.abort();
            t_err.abort();
            return Err(e.to_string());
        }
    };
    let _ = t_out.await;
    let _ = t_err.await;

    let playtime_secs = started_inst.elapsed().as_secs();
    let exit_code = extract_exit_code(&status);

    if req.instance.config.nightclient_enabled && req.instance.config.nightclient_shared_profile {
        let _ = sync_after_exit(&paths.nightclient_shared_config_dir(), &instance_dir);
    }

    let played_at = Utc::now();
    let launch_loader = req.instance.config.loader;
    let resolved_loader_for_disk = resolved_loader_ver.clone();
    if let Some(updated_cfg) = update_instance_config_on_disk(&instance_dir, |cfg| {
        cfg.last_played_at = Some(played_at);
        cfg.playtime_secs = cfg.playtime_secs.saturating_add(playtime_secs);
        let disk_loader_unset = cfg
            .loader_version
            .as_deref()
            .map(str::trim)
            .is_none_or(str::is_empty);
        if cfg.loader == launch_loader
            && cfg.loader != LoaderKind::Vanilla
            && disk_loader_unset
            && resolved_loader_for_disk.is_some()
        {
            cfg.loader_version = resolved_loader_for_disk;
        }
    }) {
        req.instance.config = updated_cfg;
    } else {
        req.instance.config.last_played_at = Some(played_at);
        req.instance.config.playtime_secs = req
            .instance
            .config
            .playtime_secs
            .saturating_add(playtime_secs);
        if req.instance.config.loader != LoaderKind::Vanilla && resolved_loader_ver.is_some() {
            req.instance.config.loader_version = resolved_loader_ver;
        }
    }

    let mut clean_shutdown_seen = stopping_seen.load(Ordering::Acquire);
    if !clean_shutdown_seen {
        let latest_log = instance_dir.join("logs/latest.log");
        if fs::metadata(&latest_log)
            .and_then(|m| m.modified())
            .is_ok_and(|mtime| mtime >= started_sys)
            && let Ok(bytes) = fs::read(&latest_log)
        {
            let slice = if bytes.len() > 8192 {
                &bytes[bytes.len() - 8192..]
            } else {
                &bytes
            };
            let tail = String::from_utf8_lossy(slice);
            let mut tail_clean = false;
            for line in tail.lines() {
                if line.contains("[CHAT]") {
                    tail_clean = false;
                } else if is_client_shutdown_line(line) {
                    tail_clean = true;
                }
            }
            if tail_clean {
                clean_shutdown_seen = true;
            }
        }
    }

    let was_user_stopped = user_stopped.load(Ordering::Acquire);
    let fresh_crash = has_fresh_crash_report(&instance_dir, started_sys);

    let diagnosis = if is_normal_game_exit(
        exit_code,
        status.success(),
        was_user_stopped,
        clean_shutdown_seen,
        was_watchdog,
        fresh_crash,
    ) {
        None
    } else {
        let tail_text = tail_buf
            .lock()
            .map(|b| b.join("\n"))
            .unwrap_or_default();
        Some(analyze_crash(&instance_dir, started_sys, &tail_text, exit_code))
    };

    let _ = tx.send(LaunchEvent::Exited {
        instance_id,
        exit_code,
        playtime_secs,
        diagnosis,
    });

    Ok(())
}

fn check_cancelled(cancel: &CancellationToken) -> Result<(), String> {
    if cancel.is_cancelled() {
        Err("Operation cancelled".to_string())
    } else {
        Ok(())
    }
}

fn hydrate_account_from_disk(paths: &LauncherPaths, account: &mut Account) {
    if account.kind != AccountKind::Microsoft {
        return;
    }
    let book = load_accounts(paths);
    if let Some(disk) = book.accounts.iter().find(|a| a.id == account.id)
        && disk.kind == AccountKind::Microsoft
        && disk.token_expires_at > account.token_expires_at
    {
        account.username = disk.username.clone();
        account.skin_url = disk.skin_url.clone();
        account.token_expires_at = disk.token_expires_at;
    }
}

fn persist_refreshed_account(paths: &LauncherPaths, account: &Account) {
    let mut book = load_accounts(paths);
    if let Some(existing) = book.accounts.iter_mut().find(|a| a.id == account.id) {
        existing.username = account.username.clone();
        existing.skin_url = account.skin_url.clone();
        existing.token_expires_at = account.token_expires_at;
        existing.last_used_at = Some(Utc::now());
        if let Err(err) = save_accounts(paths, &book) {
            tracing::warn!("Failed to persist refreshed account metadata: {err}");
        }
    }
}

fn update_instance_config_on_disk(
    instance_dir: &Path,
    mutate: impl FnOnce(&mut InstanceConfig),
) -> Option<InstanceConfig> {
    let cfg_path = instance_dir.join(INSTANCE_FILE_NAME);
    if !instance_dir.is_dir() || !cfg_path.is_file() {
        return None;
    }
    let mut disk_cfg = read_json_with_backup::<InstanceConfig>(&cfg_path)?;
    mutate(&mut disk_cfg);
    if save_instance_config(instance_dir, &disk_cfg).is_ok() {
        Some(disk_cfg)
    } else {
        None
    }
}

fn is_safe_path_segment(seg: &str) -> bool {
    if seg.is_empty()
        || seg == "."
        || seg == ".."
        || seg != seg.trim()
        || seg.starts_with('.')
        || seg.ends_with('.')
        || seg.contains(['/', '\\', ':', '*', '?', '"', '<', '>', '|', '\0'])
        || seg.chars().any(char::is_control)
    {
        return false;
    }
    let stem = seg.split('.').next().unwrap_or(seg).to_ascii_lowercase();
    if matches!(
        stem.as_str(),
        "con"
            | "prn"
            | "aux"
            | "nul"
            | "com1"
            | "com2"
            | "com3"
            | "com4"
            | "com5"
            | "com6"
            | "com7"
            | "com8"
            | "com9"
            | "lpt1"
            | "lpt2"
            | "lpt3"
            | "lpt4"
            | "lpt5"
            | "lpt6"
            | "lpt7"
            | "lpt8"
            | "lpt9"
    ) {
        return false;
    }
    let mut comps = Path::new(seg).components();
    matches!(comps.next(), Some(Component::Normal(_))) && comps.next().is_none()
}

fn is_valid_sha1_hex(hash: &str) -> bool {
    hash.len() == 40 && hash.bytes().all(|b| b.is_ascii_hexdigit())
}

fn ensure_path_within_base(base: &Path, candidate: &Path, label: &str) -> Result<(), String> {
    let Ok(rel) = candidate.strip_prefix(base) else {
        return Err(format!(
            "Refusing path outside {}: {} ({label})",
            base.display(),
            candidate.display()
        ));
    };
    let mut has_normal = false;
    for comp in rel.components() {
        match comp {
            Component::Normal(seg) => {
                let s = seg.to_string_lossy();
                if s.contains(['/', '\\', ':', '\0']) || s.chars().any(char::is_control) {
                    return Err(format!("Invalid path segment in {label}: {s:?}"));
                }
                has_normal = true;
            }
            _ => {
                return Err(format!(
                    "Refusing traversal or non-relative component in {label}: {}",
                    candidate.display()
                ));
            }
        }
    }
    if !has_normal {
        return Err(format!("Empty relative path for {label}"));
    }
    Ok(())
}

fn files_have_same_content(a: &Path, b: &Path) -> bool {
    let (Ok(ma), Ok(mb)) = (fs::metadata(a), fs::metadata(b)) else {
        return false;
    };
    if ma.len() != mb.len() {
        return false;
    }
    match (compute_sha256_file(a), compute_sha256_file(b)) {
        (Ok(ha), Ok(hb)) => ha == hb,
        _ => false,
    }
}

struct RepairBackupGuard {
    backups: Vec<(PathBuf, PathBuf)>,
}

impl RepairBackupGuard {
    fn new() -> Self {
        Self {
            backups: Vec::new(),
        }
    }

    fn stage(&mut self, dest: &Path) -> std::io::Result<()> {
        let name = dest
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("download");
        let _ = fs::remove_file(dest.with_file_name(format!("{name}.part")));
        if !dest.is_file() {
            return Ok(());
        }
        let seq = self.backups.len();
        let bak_path =
            dest.with_file_name(format!(".{name}.{}.{seq}.repair-bak", std::process::id()));
        let _ = fs::remove_file(&bak_path);
        fs::rename(dest, &bak_path)?;
        self.backups.push((dest.to_path_buf(), bak_path));
        Ok(())
    }

    fn commit_and_count_unchanged(mut self) -> usize {
        let mut unchanged = 0usize;
        for (orig, bak) in self.backups.drain(..) {
            if files_have_same_content(&orig, &bak) {
                unchanged += 1;
            }
            let _ = fs::remove_file(&bak);
        }
        unchanged
    }
}

impl Drop for RepairBackupGuard {
    fn drop(&mut self) {
        for (orig, bak) in self.backups.drain(..) {
            if !orig.is_file() && bak.is_file() {
                let _ = fs::rename(&bak, &orig);
            } else {
                let _ = fs::remove_file(&bak);
            }
        }
    }
}

struct LaunchVarsContext<'a> {
    paths: &'a LauncherPaths,
    instance_dir: &'a Path,
    profile: &'a VersionProfile,
    creds: &'a LaunchCredentials,
    natives_dir: &'a Path,
    asset_index_id: &'a str,
    classpath: &'a str,
    cp_sep: &'a str,
    nightclient_enabled: bool,
}

fn build_launch_vars(ctx: &LaunchVarsContext<'_>) -> HashMap<&'static str, String> {
    let mut vars: HashMap<&'static str, String> = HashMap::new();
    vars.insert("auth_player_name", ctx.creds.username.clone());
    vars.insert("version_name", ctx.profile.id.clone());
    vars.insert(
        "game_directory",
        ctx.instance_dir.to_string_lossy().to_string(),
    );
    vars.insert(
        "assets_root",
        ctx.paths.assets_dir().to_string_lossy().to_string(),
    );
    vars.insert("assets_index_name", ctx.asset_index_id.to_string());
    vars.insert(
        "game_assets",
        ctx.paths
            .assets_dir()
            .join("virtual")
            .join("legacy")
            .to_string_lossy()
            .to_string(),
    );
    vars.insert("auth_uuid", ctx.creds.uuid.clone());
    vars.insert("auth_access_token", ctx.creds.access_token.clone());
    vars.insert(
        "auth_session",
        format!("token:{}:{}", ctx.creds.access_token, ctx.creds.uuid),
    );
    vars.insert("user_type", ctx.creds.user_type.to_string());
    vars.insert("user_properties", "{}".to_string());
    vars.insert("clientid", String::new());
    vars.insert("auth_xuid", String::new());
    vars.insert(
        "version_type",
        if ctx.nightclient_enabled {
            "NightClient".to_string()
        } else {
            ctx.profile
                .kind
                .clone()
                .unwrap_or_else(|| "release".to_string())
        },
    );
    vars.insert(
        "natives_directory",
        ctx.natives_dir.to_string_lossy().to_string(),
    );
    vars.insert("launcher_name", "NightClientLauncher".to_string());
    vars.insert("launcher_version", env!("CARGO_PKG_VERSION").to_string());
    vars.insert("classpath", ctx.classpath.to_string());
    vars.insert(
        "library_directory",
        ctx.paths.libraries_dir().to_string_lossy().to_string(),
    );
    vars.insert("classpath_separator", ctx.cp_sep.to_string());
    vars
}

fn extract_exit_code(status: &std::process::ExitStatus) -> Option<i32> {
    #[cfg(unix)]
    {
        use std::os::unix::process::ExitStatusExt;
        status
            .code()
            .or_else(|| status.signal().map(|sig| 128_i32.saturating_add(sig)))
    }
    #[cfg(not(unix))]
    {
        status.code()
    }
}

fn format_java_argfile_token(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len() + 2);
    out.push('"');
    for ch in raw.chars() {
        if ch == '\\' || ch == '"' {
            out.push('\\');
        }
        out.push(ch);
    }
    out.push('"');
    out
}

fn write_classpath_argfile(path: &std::path::Path, classpath: &str) -> std::io::Result<()> {
    let content = format!("-cp\n{}\n", format_java_argfile_token(classpath));
    fs::write(path, content)
}

fn replace_cp_with_argfile(jvm_args: &mut Vec<String>, argfile_path: &std::path::Path) {
    let mut i = 0;
    while i + 1 < jvm_args.len() {
        if jvm_args[i] == "-cp" || jvm_args[i] == "-classpath" {
            jvm_args[i] = format!("@{}", argfile_path.to_string_lossy());
            jvm_args.remove(i + 1);
            return;
        }
        i += 1;
    }
}

fn supports_quick_play(mc_version: &str) -> bool {
    let v = mc_version.trim();
    if let Some(rest) = v.strip_prefix("1.") {
        let minor_len = rest.bytes().take_while(u8::is_ascii_digit).count();
        if minor_len > 0
            && let Ok(minor) = rest[..minor_len].parse::<u32>()
        {
            return minor >= 20;
        }
        return false;
    }
    let bytes = v.as_bytes();
    if bytes.len() >= 5
        && bytes[0].is_ascii_digit()
        && bytes[1].is_ascii_digit()
        && matches!(bytes[2], b'w' | b'W')
        && bytes[3].is_ascii_digit()
        && bytes[4].is_ascii_digit()
    {
        if let (Ok(year), Ok(week)) = (v[0..2].parse::<u32>(), v[3..5].parse::<u32>()) {
            return (year, week) >= (23, 14);
        }
        return false;
    }
    let major_len = v.bytes().take_while(u8::is_ascii_digit).count();
    if major_len >= 2
        && v.as_bytes().get(major_len) == Some(&b'.')
        && let Ok(major) = v[..major_len].parse::<u32>()
    {
        return major >= 26;
    }
    false
}

fn is_valid_port(port: &str) -> bool {
    !port.is_empty() && port.bytes().all(|b| b.is_ascii_digit()) && port.parse::<u16>().is_ok()
}

fn append_quick_play_args(game_args: &mut Vec<String>, mc_version: &str, address: &str) {
    if supports_quick_play(mc_version) {
        game_args.push("--quickPlayMultiplayer".to_string());
        game_args.push(address.to_string());
    } else if let Some(rest) = address.strip_prefix('[')
        && let Some((host, tail)) = rest.split_once(']')
    {
        game_args.push("--server".to_string());
        game_args.push(host.to_string());
        if let Some(port) = tail.strip_prefix(':')
            && is_valid_port(port)
        {
            game_args.push("--port".to_string());
            game_args.push(port.to_string());
        }
    } else if let Some((host, port)) = address.rsplit_once(':')
        && !host.is_empty()
        && !host.contains(':')
    {
        if is_valid_port(port) {
            game_args.push("--server".to_string());
            game_args.push(host.to_string());
            game_args.push("--port".to_string());
            game_args.push(port.to_string());
        } else if port.is_empty() {
            game_args.push("--server".to_string());
            game_args.push(host.to_string());
        } else {
            game_args.push("--server".to_string());
            game_args.push(address.to_string());
        }
    } else {
        game_args.push("--server".to_string());
        game_args.push(address.to_string());
    }
}

fn discover_local_native_lib(paths: &LauncherPaths) -> Option<PathBuf> {
    let lib_name = if cfg!(target_os = "windows") {
        "nightclient_native.dll"
    } else if cfg!(target_os = "macos") {
        "libnightclient_native.dylib"
    } else {
        "libnightclient_native.so"
    };

    let mut candidates = vec![paths.root.join("natives").join(lib_name)];
    if let Ok(exe) = std::env::current_exe()
        && let Some(dir) = exe.parent()
    {
        candidates.push(dir.join(lib_name));
        candidates.push(dir.join("natives").join(lib_name));
        let mut walk = Some(dir);
        for _ in 0..5 {
            if let Some(p) = walk {
                candidates.push(
                    p.join("native")
                        .join("nightclient-native")
                        .join("target")
                        .join("release")
                        .join(lib_name),
                );
                walk = p.parent();
            }
        }
    }
    candidates.into_iter().find(|p| p.is_file())
}

fn resolve_override_runtime(
    override_path: &str,
    runtimes: &[JavaRuntime],
    required_java: u32,
) -> JavaRuntime {
    let trimmed = override_path.trim();
    let override_pb = PathBuf::from(trimmed);
    let canonical = fs::canonicalize(&override_pb).ok();

    if let Some(found) = runtimes.iter().find(|r| {
        r.path == override_pb
            || canonical.as_ref().is_some_and(|c| {
                r.path == *c || fs::canonicalize(&r.path).ok().as_ref() == Some(c)
            })
    }) {
        return found.clone();
    }

    if let Some(probed) = probe_java_runtime(&override_pb) {
        return probed;
    }

    JavaRuntime {
        path: override_pb,
        major: required_java,
        version_label: format!("Java {required_java}"),
        supports_shenandoah: false,
        supports_gen_shenandoah: false,
        supports_gen_zgc: false,
        supports_compact_headers: false,
    }
}

fn is_valid_log_timestamp(ts: &str) -> bool {
    if ts.is_empty() || ts.contains(['[', ']']) {
        return false;
    }
    ts.as_bytes().windows(8).any(|w| {
        w[0].is_ascii_digit()
            && w[1].is_ascii_digit()
            && w[2] == b':'
            && w[3].is_ascii_digit()
            && w[4].is_ascii_digit()
            && w[5] == b':'
            && w[6].is_ascii_digit()
            && w[7].is_ascii_digit()
    })
}

pub fn is_client_shutdown_line(line: &str) -> bool {
    let trimmed = line.trim_end();
    let Some(after_open) = trimmed.strip_prefix('[') else {
        return false;
    };
    let Some((timestamp, after_ts)) = after_open.split_once("] ") else {
        return false;
    };
    if !is_valid_log_timestamp(timestamp) {
        return false;
    }
    let Some(after_thread) = after_ts
        .strip_prefix("[Render thread/INFO]")
        .or_else(|| after_ts.strip_prefix("[Client thread/INFO]"))
        .or_else(|| after_ts.strip_prefix("[main/INFO]"))
    else {
        return false;
    };
    matches!(
        after_thread,
        ": Stopping!"
            | " (Minecraft) Stopping!"
            | " [minecraft/Minecraft]: Stopping!"
            | " [net.minecraft.client.Minecraft/]: Stopping!"
            | " [net.minecraft.client.Minecraft]: Stopping!"
    )
}

pub fn is_normal_game_exit(
    exit_code: Option<i32>,
    success: bool,
    user_stopped: bool,
    clean_shutdown_seen: bool,
    watchdog_cleaned_up: bool,
    has_fresh_crash_artifact: bool,
) -> bool {
    if success || user_stopped {
        return true;
    }
    if has_fresh_crash_artifact {
        return false;
    }
    if clean_shutdown_seen || watchdog_cleaned_up {
        return true;
    }
    matches!(
        exit_code,
        Some(0) | Some(130) | Some(143) | Some(-1073741510) | Some(1073807364)
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normal_user_quit_and_stop_are_not_reported_as_crashes() {
        assert!(is_normal_game_exit(Some(1), false, true, false, false, false));
        assert!(is_normal_game_exit(None, false, true, false, false, false));
        assert!(is_normal_game_exit(Some(137), false, true, false, false, false));
        assert!(is_normal_game_exit(Some(143), false, false, true, true, false));
        assert!(is_normal_game_exit(Some(-1), false, false, true, false, false));
        assert!(is_normal_game_exit(Some(130), false, false, false, false, false));
        assert!(is_normal_game_exit(Some(143), false, false, false, false, false));
        // Unexplained signal terminations (None, OOM SIGKILL=137, SIGSEGV=139, SIGABRT=134) are crashes
        assert!(!is_normal_game_exit(None, false, false, false, false, false));
        assert!(!is_normal_game_exit(Some(137), false, false, false, false, false));
        assert!(!is_normal_game_exit(Some(139), false, false, false, false, false));
        assert!(!is_normal_game_exit(Some(134), false, false, false, false, false));
        assert!(!is_normal_game_exit(Some(1), false, false, false, false, false));
        // Fresh crash reports override both clean shutdown and watchdog cleanup
        assert!(!is_normal_game_exit(Some(1), false, false, true, false, true));
        assert!(!is_normal_game_exit(Some(143), false, false, true, true, true));

        #[cfg(unix)]
        {
            use std::os::unix::process::ExitStatusExt;
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(0)), Some(0));
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(1 << 8)), Some(1));
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(9)), Some(137));
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(11)), Some(139));
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(6)), Some(134));
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(15)), Some(143));
            assert_eq!(extract_exit_code(&std::process::ExitStatus::from_raw(2)), Some(130));
        }
    }

    #[test]
    fn client_shutdown_marker_ignores_chat_and_integrated_server() {
        assert!(is_client_shutdown_line("[22:41:10] [Render thread/INFO]: Stopping!"));
        assert!(is_client_shutdown_line("[22:41:10] [Client thread/INFO]: Stopping!"));
        assert!(is_client_shutdown_line("[22:41:10] [main/INFO]: Stopping!"));
        assert!(is_client_shutdown_line(
            "[12Jan2026 22:41:10.123] [Render thread/INFO] [net.minecraft.client.Minecraft/]: Stopping!"
        ));
        assert!(is_client_shutdown_line(
            "[22:41:10] [Render thread/INFO] (Minecraft) Stopping!"
        ));

        assert!(!is_client_shutdown_line("[22:41:10] [Render thread/INFO]: [CHAT] <Steve> Stopping!"));
        assert!(!is_client_shutdown_line("[22:41:10] [Server thread/INFO]: Stopping server"));
        assert!(!is_client_shutdown_line("[22:41:10] [Server thread/INFO]: Stopping!"));
        assert!(!is_client_shutdown_line("]: Stopping!"));
        assert!(!is_client_shutdown_line("spoofed continuation]: Stopping!"));
        assert!(!is_client_shutdown_line("[22:41:10] [Render thread/INFO]: Sound engine shut down"));
        assert!(!is_client_shutdown_line("[22:41:10] [Render thread/INFO]: [SomeMod] Stopping!"));
        assert!(!is_client_shutdown_line(
            "[22:41:10] [Render thread/INFO] [com.example.Mod/]: Stopping!"
        ));
        assert!(!is_client_shutdown_line("[22:41:10] [Render thread/INFO]: Stopping! extra"));
    }

    #[test]
    fn override_runtime_uses_cache_probes_uncached_and_falls_back() {
        let cached = JavaRuntime {
            path: PathBuf::from("/opt/custom-jdk-25/bin/java"),
            major: 25,
            version_label: "Java 25 (25.0.5.1)".into(),
            supports_shenandoah: true,
            supports_gen_shenandoah: true,
            supports_gen_zgc: true,
            supports_compact_headers: true,
        };
        let resolved_cached = resolve_override_runtime(
            "/opt/custom-jdk-25/bin/java",
            std::slice::from_ref(&cached),
            21,
        );
        assert_eq!(resolved_cached.major, 25);
        assert!(resolved_cached.supports_compact_headers);
        assert!(resolved_cached.supports_gen_zgc);

        let fallback = resolve_override_runtime("/nonexistent/path/to/java", &[], 21);
        assert_eq!(fallback.path, PathBuf::from("/nonexistent/path/to/java"));
        assert_eq!(fallback.major, 21);
        assert!(!fallback.supports_compact_headers);
        assert!(!fallback.supports_gen_zgc);

        let real_jdk25 = "/usr/lib/jvm/java-25-openjdk/bin/java";
        if Path::new(real_jdk25).is_file() {
            let probed = resolve_override_runtime(real_jdk25, &[], 21);
            assert_eq!(probed.major, 25);
            assert!(probed.supports_compact_headers);
            assert!(probed.supports_gen_zgc);
        }
    }

    #[test]
    fn quick_play_uses_legacy_flags_for_pre_1_20() {
        let mut modern = Vec::new();
        append_quick_play_args(&mut modern, "1.21.4", "play.holyworld.ru:25565");
        assert_eq!(modern, vec!["--quickPlayMultiplayer", "play.holyworld.ru:25565"]);

        let mut legacy = Vec::new();
        append_quick_play_args(&mut legacy, "1.19.4", "play.holyworld.ru:25565");
        assert_eq!(legacy, vec!["--server", "play.holyworld.ru", "--port", "25565"]);

        let mut modern_yr = Vec::new();
        append_quick_play_args(&mut modern_yr, "26.1", "mc.example.net");
        assert_eq!(modern_yr, vec!["--quickPlayMultiplayer", "mc.example.net"]);

        // Trailing colon must not emit --port ""
        let mut trailing_colon = Vec::new();
        append_quick_play_args(&mut trailing_colon, "1.19.4", "play.example.com:");
        assert_eq!(trailing_colon, vec!["--server", "play.example.com"]);

        // Unbracketed IPv6 must not be split on the last colon
        let mut ipv6_loopback = Vec::new();
        append_quick_play_args(&mut ipv6_loopback, "1.19.4", "::1");
        assert_eq!(ipv6_loopback, vec!["--server", "::1"]);

        let mut ipv6_addr = Vec::new();
        append_quick_play_args(&mut ipv6_addr, "1.19.4", "2001:db8::1");
        assert_eq!(ipv6_addr, vec!["--server", "2001:db8::1"]);

        let mut ipv6_bracketed = Vec::new();
        append_quick_play_args(&mut ipv6_bracketed, "1.19.4", "[2001:db8::1]:25565");
        assert_eq!(
            ipv6_bracketed,
            vec!["--server", "2001:db8::1", "--port", "25565"]
        );

        let mut ipv6_bracketed_empty_port = Vec::new();
        append_quick_play_args(&mut ipv6_bracketed_empty_port, "1.19.4", "[::1]:");
        assert_eq!(ipv6_bracketed_empty_port, vec!["--server", "::1"]);

        // Pre-1.20 pre-releases and snapshots use legacy flags; 23w14a+ and 1.20-pre1 use quickPlay
        assert!(!supports_quick_play("1.19-pre1"));
        assert!(!supports_quick_play("1.19-rc1"));
        assert!(!supports_quick_play("22w45a"));
        assert!(!supports_quick_play("23w13a"));
        assert!(!supports_quick_play("b1.7.3"));
        assert!(supports_quick_play("23w14a"));
        assert!(supports_quick_play("1.20-pre1"));
        assert!(supports_quick_play("26.1-snapshot-1"));

        assert_eq!(
            format_java_argfile_token(r#"C:\Users\My Name\a.jar;C:\b.jar"#),
            r#""C:\\Users\\My Name\\a.jar;C:\\b.jar""#
        );
    }

    #[test]
    fn path_validation_blocks_traversal_and_invalid_asset_hashes() {
        assert!(is_safe_path_segment("1.21.4"));
        assert!(is_safe_path_segment("26.1"));
        assert!(is_safe_path_segment("fabric-loader-0.19.5-1.21.4"));
        assert!(is_safe_path_segment("1.14.3 - Combat Test"));
        assert!(is_safe_path_segment("17"));

        assert!(!is_safe_path_segment(""));
        assert!(!is_safe_path_segment("."));
        assert!(!is_safe_path_segment(".."));
        assert!(!is_safe_path_segment("../instances/pack/evil"));
        assert!(!is_safe_path_segment(r"..\instances\pack\evil"));
        assert!(!is_safe_path_segment("/etc/passwd"));
        assert!(!is_safe_path_segment("C:evil"));
        assert!(!is_safe_path_segment("CON"));
        assert!(!is_safe_path_segment(".hidden"));
        assert!(!is_safe_path_segment("1.21."));
        assert!(!is_safe_path_segment("foo\0bar"));

        assert!(is_valid_sha1_hex("0123456789abcdef0123456789abcdef01234567"));
        assert!(!is_valid_sha1_hex(""));
        assert!(!is_valid_sha1_hex("a"));
        assert!(!is_valid_sha1_hex("abc"));
        assert!(!is_valid_sha1_hex("1234567"));
        assert!(!is_valid_sha1_hex(&"🔥".repeat(10)));
        assert!(!is_valid_sha1_hex("../../etc/passwd000000000000000000000000"));

        let base = PathBuf::from("/tmp/launcher/libraries");
        assert!(
            ensure_path_within_base(&base, &base.join("org/lwjgl/lwjgl/3.3.2/lwjgl.jar"), "lib")
                .is_ok()
        );
        assert!(ensure_path_within_base(&base, &base.join("../evil.jar"), "lib").is_err());
        assert!(ensure_path_within_base(&base, Path::new("/etc/evil.jar"), "lib").is_err());
        assert!(ensure_path_within_base(&base, &base, "lib").is_err());
    }

    #[test]
    fn launch_vars_expand_legacy_and_modern_mojang_placeholders() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        let inst_dir = paths.instances_dir().join("test");
        let natives_dir = paths.versions_dir().join("1.8.9/natives");
        let creds = LaunchCredentials {
            username: "Steve".to_string(),
            uuid: "0123456789abcdef0123456789abcdef".to_string(),
            access_token: "tok".to_string(),
            user_type: "msa",
        };

        let legacy_profile: VersionProfile = serde_json::from_str(
            r#"{
                "id": "1.8.9",
                "mainClass": "net.minecraft.client.main.Main",
                "minecraftArguments": "--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory} --assetsDir ${assets_root} --assetIndex ${assets_index_name} --uuid ${auth_uuid} --accessToken ${auth_access_token} --userProperties ${user_properties} --userType ${user_type}"
            }"#,
        )
        .unwrap();
        let vars = build_launch_vars(&LaunchVarsContext {
            paths: &paths,
            instance_dir: &inst_dir,
            profile: &legacy_profile,
            creds: &creds,
            natives_dir: &natives_dir,
            asset_index_id: "1.8",
            classpath: "a.jar",
            cp_sep: ":",
            nightclient_enabled: false,
        });
        let (_, legacy_game) = expand_profile_arguments(&legacy_profile, &vars);
        assert!(!legacy_game.iter().any(|a| a.contains("${")));
        let prop_idx = legacy_game
            .iter()
            .position(|a| a == "--userProperties")
            .unwrap();
        assert_eq!(legacy_game[prop_idx + 1], "{}");

        let modern_profile: VersionProfile = serde_json::from_str(
            r#"{
                "id": "1.21.4",
                "mainClass": "net.minecraft.client.main.Main",
                "arguments": {
                    "game": ["--username", "${auth_player_name}", "--clientId", "${clientid}", "--xuid", "${auth_xuid}"]
                }
            }"#,
        )
        .unwrap();
        let modern_vars = build_launch_vars(&LaunchVarsContext {
            paths: &paths,
            instance_dir: &inst_dir,
            profile: &modern_profile,
            creds: &creds,
            natives_dir: &natives_dir,
            asset_index_id: "19",
            classpath: "a.jar",
            cp_sep: ":",
            nightclient_enabled: false,
        });
        let (_, modern_game) = expand_profile_arguments(&modern_profile, &modern_vars);
        assert!(!modern_game.iter().any(|a| a.contains("${")));
        let cid_idx = modern_game.iter().position(|a| a == "--clientId").unwrap();
        assert_eq!(modern_game[cid_idx + 1], "");
        let xuid_idx = modern_game.iter().position(|a| a == "--xuid").unwrap();
        assert_eq!(modern_game[xuid_idx + 1], "");
    }

    #[test]
    fn account_persistence_and_hydration_preserve_refreshed_metadata() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        paths.ensure_all().unwrap();

        let old_exp = Utc::now() - chrono::Duration::hours(2);
        let new_exp = Utc::now() + chrono::Duration::hours(24);
        let original = Account {
            id: "ms-user-1".to_string(),
            username: "OldName".to_string(),
            kind: AccountKind::Microsoft,
            added_at: old_exp,
            last_used_at: None,
            skin_url: None,
            token_expires_at: Some(old_exp),
        };
        let book = nl_auth::AccountBook {
            schema_version: 1,
            active_account_id: Some(original.id.clone()),
            accounts: vec![original.clone()],
        };
        save_accounts(&paths, &book).unwrap();

        let mut refreshed = original.clone();
        refreshed.username = "NewName".to_string();
        refreshed.skin_url = Some("https://textures.minecraft.net/skin.png".to_string());
        refreshed.token_expires_at = Some(new_exp);
        persist_refreshed_account(&paths, &refreshed);

        let reloaded = load_accounts(&paths);
        assert_eq!(reloaded.accounts[0].username, "NewName");
        assert_eq!(
            reloaded.accounts[0].skin_url.as_deref(),
            Some("https://textures.minecraft.net/skin.png")
        );
        assert_eq!(reloaded.accounts[0].token_expires_at, Some(new_exp));

        let mut stale_clone = original;
        hydrate_account_from_disk(&paths, &mut stale_clone);
        assert_eq!(stale_clone.username, "NewName");
        assert_eq!(stale_clone.token_expires_at, Some(new_exp));
    }

    #[test]
    fn instance_config_disk_update_preserves_concurrent_edits_and_managed_jar() {
        let dir = tempfile::tempdir().unwrap();
        let inst_dir = dir.path().join("inst");
        fs::create_dir_all(&inst_dir).unwrap();
        let cfg = InstanceConfig {
            memory_mb_override: Some(8192),
            nightclient_managed_jar: Some("NightClient-1.5.0.jar".to_string()),
            ..InstanceConfig::default()
        };
        save_instance_config(&inst_dir, &cfg).unwrap();

        let updated = update_instance_config_on_disk(&inst_dir, |disk| {
            disk.playtime_secs = disk.playtime_secs.saturating_add(120);
        })
        .unwrap();
        assert_eq!(updated.memory_mb_override, Some(8192));
        assert_eq!(
            updated.nightclient_managed_jar.as_deref(),
            Some("NightClient-1.5.0.jar")
        );
        assert_eq!(updated.playtime_secs, 120);
    }

    #[test]
    fn repair_backup_guard_restores_on_drop_and_counts_changes_on_commit() {
        let dir = tempfile::tempdir().unwrap();
        let lib_a = dir.path().join("fabric-loader.jar");
        let lib_b = dir.path().join("asm.jar");
        fs::write(&lib_a, b"corrupted").unwrap();
        fs::write(&lib_b, b"intact-jar").unwrap();

        // Dropping without commit restores staged files
        {
            let mut guard = RepairBackupGuard::new();
            guard.stage(&lib_a).unwrap();
            assert!(!lib_a.exists());
        }
        assert_eq!(fs::read(&lib_a).unwrap(), b"corrupted");

        // Committing counts unchanged vs replaced files accurately
        let mut guard = RepairBackupGuard::new();
        guard.stage(&lib_a).unwrap();
        guard.stage(&lib_b).unwrap();
        fs::write(&lib_a, b"repaired-jar-bytes").unwrap();
        fs::write(&lib_b, b"intact-jar").unwrap();
        let unchanged = guard.commit_and_count_unchanged();
        assert_eq!(unchanged, 1);
    }

    #[tokio::test]
    async fn prepare_and_launch_honors_precancelled_token() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        let inst_dir = paths.instances_dir().join("cached");
        fs::create_dir_all(&inst_dir).unwrap();

        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let req = LaunchRequest {
            instance: InstanceRecord {
                config: InstanceConfig::default(),
                dir: inst_dir,
                mod_count: 0,
                resource_pack_count: 0,
                shader_count: 0,
                screenshot_count: 0,
            },
            account: nl_auth::create_offline_account("Steve").unwrap(),
            config: LauncherConfig::default(),
            night_manifest: nl_night::default_embedded_manifest(),
            options: LaunchOptions {
                repair_files: true,
                repair_only: true,
                ..LaunchOptions::default()
            },
        };
        let cancel = CancellationToken::new();
        cancel.cancel();
        let user_stopped = Arc::new(AtomicBool::new(false));
        let (tx, mut rx) = mpsc::unbounded_channel();

        prepare_and_launch_instance(paths, net, req, cancel, user_stopped, tx).await;
        assert!(rx.try_recv().is_err());
    }

    #[tokio::test]
    async fn prepare_and_launch_rejects_traversal_mc_version() {
        let dir = tempfile::tempdir().unwrap();
        let paths = LauncherPaths::new(dir.path().to_path_buf());
        let inst_dir = paths.instances_dir().join("evil");
        fs::create_dir_all(&inst_dir).unwrap();

        let net = NetClient::new(nl_net::NetConfig::default()).unwrap();
        let req = LaunchRequest {
            instance: InstanceRecord {
                config: InstanceConfig {
                    mc_version: "../instances/evil/payload".to_string(),
                    ..InstanceConfig::default()
                },
                dir: inst_dir,
                mod_count: 0,
                resource_pack_count: 0,
                shader_count: 0,
                screenshot_count: 0,
            },
            account: nl_auth::create_offline_account("Steve").unwrap(),
            config: LauncherConfig::default(),
            night_manifest: nl_night::default_embedded_manifest(),
            options: LaunchOptions {
                repair_files: true,
                repair_only: true,
                ..LaunchOptions::default()
            },
        };
        let cancel = CancellationToken::new();
        let user_stopped = Arc::new(AtomicBool::new(false));
        let (tx, mut rx) = mpsc::unbounded_channel();

        prepare_and_launch_instance(paths, net, req, cancel, user_stopped, tx).await;
        let ev = rx.try_recv().unwrap();
        assert!(matches!(ev, LaunchEvent::Failed { .. }));
    }
}
