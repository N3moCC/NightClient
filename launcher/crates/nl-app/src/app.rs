use crate::blur;
use crate::discord_rpc::{DiscordRpcHandle, LauncherPresence};
use crate::i18n::{I18nCatalog, LocaleMeta};
use crate::icons::APP_ICON_PNG;
use crate::markdown_view::{MdBlock, RemoteImage, extract_image_urls, parse_modrinth_markdown};
use crate::theme::Palette;
use crate::video_bg::{BackgroundVideoPlayer, HOME_BG_POSTER_WEBP};
use crate::views;
use iced::futures::SinkExt;
use iced::widget::image;
use iced::{Element, Event, Size, Subscription, Task, Theme, keyboard, window};
use nl_auth::{
    Account, AccountBook, DeviceCodePrompt, complete_device_code_login, create_offline_account,
    default_steve_head_png, fetch_avatar_png, load_accounts, remove_account_secrets,
    resolve_client_id, run_pkce_browser_login, save_accounts, start_device_code_login,
};
use nl_content::{
    ContentKind, ContentRegistry, DroppedFileAction, InstalledMod, ModMetaCache,
    ModrinthProjectDetails, ModrinthSearchHit, ModrinthSearchQuery, ModrinthSort, ModrinthVersion,
    ScreenshotEntry, check_mod_updates, classify_dropped_file, delete_mod_file,
    download_modpack_mrpack, export_mrpack, fetch_project_icon, fetch_project_versions,
    fetch_remote_image, get_project_details, import_mrpack, install_modrinth_project,
    install_modrinth_version, install_optimization_pack, migrate_mods_to_version,
    scan_screenshots, search_modrinth, toggle_mod_enabled,
};
use nl_core::{
    CrashFixAction, CreateInstanceParams, DetectedLauncher, InstanceConfig, InstanceRecord,
    InstanceSort, InstanceStatus, LaunchEvent, LaunchOptions, LaunchRequest, LaunchStage,
    LauncherConfig, LoaderKind, LoaderVersionOption, ManifestVersionEntry, MigrationResult,
    MigrationSelection, SavedServer, ThemeMode, clone_instance, create_instance, delete_instance,
    discover_external_launchers, execute_migration, fetch_loader_versions, fetch_version_manifest,
    inspect_custom_folder, load_config, prepare_and_launch_instance, read_servers_dat,
    rename_instance, save_config, save_instance_config, scan_instances, switch_instance_loader,
    upload_to_mclogs,
};
use nl_java::{JavaRuntime, PerformanceProfile, install_java_runtime, scan_java_runtimes};
use nl_net::NetClient;
use nl_night::{
    GitHubReleaseBundle, InstalledNcTheme, LauncherUpdateInfo, NightClientChannel,
    NightClientManifest, VisualsCompatibility, default_embedded_manifest,
    detect_duplicate_nightclient_jars, download_and_apply_launcher_update, evaluate_compatibility,
    fetch_github_releases_bundle, find_cached_jar, has_nightclient_mod, install_mod_jar,
    install_nc_theme_file, list_installed_themes, parse_nc_tokens, remove_all_nightclient_mods,
};
#[cfg(target_os = "linux")]
use nl_platform::GpuPreference;
use nl_platform::{
    DeepLink, LauncherPaths, SecretBackend, SecretStore, copy_image_to_clipboard,
    install_app_shortcut, read_json_with_backup, sanitize_filename, terminate_process,
    total_memory_mb,
};
use std::collections::{BTreeSet, HashMap, HashSet, VecDeque};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use tokio::sync::mpsc;
use tokio_util::sync::CancellationToken;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Page {
    Home,
    Workspace,
    Settings,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum InstanceTab {
    Mods,
    ResourcePacks,
    Shaders,
    Themes,
    Screenshots,
    Console,
    Options,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ModDetailsTab {
    Description,
    Gallery,
    Versions,
}

#[derive(Debug, Clone)]
pub enum PendingDelete {
    Instance { id: String, name: String },
    ContentFile { path: PathBuf, name: String },
    Screenshot { path: PathBuf, name: String },
    Account { id: String, name: String },
}

#[derive(Debug, Clone)]
pub enum ActiveModal {
    CreateInstance(CreateInstanceForm),
    CloneInstance(CloneInstanceForm),
    RenameInstance { id: String, draft: String },
    InstanceContextMenu(String),
    ScreenshotLightbox(PathBuf),
    ConfirmDelete(PendingDelete),
    LauncherUpdate,
}

#[derive(Debug, Clone)]
pub struct CreateInstanceForm {
    pub name: String,
    pub mc_version: String,
    pub version_filter: String,
    pub version_expanded: bool,
    pub show_snapshots: bool,
    pub loader: LoaderKind,
    pub loader_version: Option<String>,
    pub nightclient_enabled: bool,
}

impl Default for CreateInstanceForm {
    fn default() -> Self {
        Self {
            name: String::new(),
            mc_version: "1.21.4".to_string(),
            version_filter: String::new(),
            version_expanded: false,
            show_snapshots: false,
            loader: LoaderKind::Fabric,
            loader_version: None,
            nightclient_enabled: true,
        }
    }
}

#[derive(Debug, Clone)]
pub struct CloneInstanceForm {
    pub source_id: String,
    pub new_name: String,
    pub target_mc: String,
    pub target_loader: LoaderKind,
    pub target_loader_version: Option<String>,
    pub version_filter: String,
    pub version_expanded: bool,
    pub show_snapshots: bool,
    pub migrate_mods: bool,
}

#[derive(Debug, Clone)]
pub enum WelcomeStep {
    Intro,
    Scanning,
    Pick,
    Importing { name: String },
    Done(MigrationResult),
}

#[derive(Debug, Clone)]
pub struct WelcomeState {
    pub step: WelcomeStep,
    pub detected: Vec<DetectedLauncher>,
    pub selected_launcher: Option<usize>,
    pub selected_profile: Option<usize>,
    pub selection: MigrationSelection,
    pub last_imported_id: Option<String>,
}

impl WelcomeState {
    pub fn intro() -> Self {
        Self {
            step: WelcomeStep::Intro,
            detected: Vec::new(),
            selected_launcher: None,
            selected_profile: None,
            selection: MigrationSelection::default(),
            last_imported_id: None,
        }
    }

    pub fn sync_selection_from_current(&mut self) {
        let Some(prof) = self
            .selected_launcher
            .and_then(|li| self.detected.get(li))
            .and_then(|l| self.selected_profile.and_then(|pi| l.profiles.get(pi)))
        else {
            return;
        };
        self.selection = MigrationSelection {
            custom_name: prof.name.clone(),
            copy_mods: prof.mod_count > 0,
            copy_config: prof.has_config_dir,
            copy_resourcepacks: prof.resourcepack_count > 0,
            copy_shaderpacks: prof.shader_count > 0,
            copy_options_txt: prof.has_options_txt,
            copy_servers_dat: prof.server_count > 0,
            copy_saves: false,
            copy_screenshots: false,
            enable_nightclient: prof.loader == LoaderKind::Fabric,
        };
    }
}

#[derive(Debug, Clone)]
pub struct Toast {
    pub message: String,
    pub is_error: bool,
}

#[derive(Debug, Clone)]
pub struct InstanceScanSnapshot {
    pub seq: u64,
    pub instance_id: String,
    pub mods: Vec<InstalledMod>,
    pub packs: Vec<InstalledMod>,
    pub shaders: Vec<InstalledMod>,
    pub screenshots: Vec<ScreenshotEntry>,
    pub servers: Vec<SavedServer>,
    pub registry_ids: BTreeSet<String>,
}

#[derive(Debug, Clone, Default)]
pub struct DroppedFilesSummary {
    pub added_names: Vec<String>,
    pub mrpacks: Vec<PathBuf>,
    pub installed_theme: Option<(String, String)>,
    pub unsupported_count: usize,
    pub missing_instance: bool,
    pub first_error: Option<String>,
}

#[derive(Debug, Clone)]
pub struct TaggedLaunchEvent {
    pub run_id: u64,
    pub event: LaunchEvent,
}

#[derive(Debug, Clone)]
pub enum Message {
    TitleBarPressed,
    MinimizeWindow,
    MaximizeWindow,
    CloseWindow,
    ResizeWindow(window::Direction),
    WindowResized(Size),
    WindowMaximizedState(bool),
    BlurApplied,

    SelectPage(Page),
    SelectInstance(String),
    SelectHomeInstance(String),
    SelectInstanceTab(InstanceTab),
    ToggleHomeBgPaused,
    SidebarFilterChanged(String),
    CycleInstanceSort,
    RefreshAll,

    NoOp,
    OpenCreateModal,
    OpenModal(ActiveModal),
    CloseModal,
    RequestDelete(PendingDelete),
    ConfirmDeleteExecute,
    InstanceDeleted {
        id: String,
        result: Result<(), String>,
    },
    ToggleAccountPopover,
    CloseAccountPopover,

    CreateFormName(String),
    CreateFormMcVersion(String),
    CreateFormToggleVersionList,
    CreateFormCloseVersionList,
    CreateFormVersionFilter(String),
    CreateFormShowSnapshots(bool),
    CreateFormLoader(LoaderKind),
    CreateFormLoaderVersionLabel(String),
    CreateFormNightClient(bool),
    SubmitCreateInstance,

    LoaderVersionsLoaded {
        loader: LoaderKind,
        mc_version: String,
        result: Result<Vec<LoaderVersionOption>, String>,
    },

    OptionsDraftLoader(LoaderKind),
    OptionsDraftLoaderVersionLabel(String),
    ApplyOptionsLoader(String),

    RenameDraftChanged(String),
    SubmitRename,
    CloneFormName(String),
    CloneFormMc(String),
    CloneFormToggleVersionList,
    CloneFormCloseVersionList,
    CloneFormVersionFilter(String),
    CloneFormShowSnapshots(bool),
    CloneFormLoader(LoaderKind),
    CloneFormLoaderVersionLabel(String),
    CloneFormMigrateMods(bool),
    SubmitCloneInstance,
    CloneFinished(Result<InstanceRecord, String>),

    OpenInstanceFolder(String),
    OpenInstanceModsFolder(String),
    ToggleInstanceVisuals(String, bool),
    ToggleInstanceSharedProfile(String, bool),
    ToggleInstanceTurbo(String, bool),
    UpgradeInstanceFabric(String, String),
    SetInstanceMemory(String, Option<u32>),
    SetInstanceJavaLabel(String, String),
    SetInstanceProfile(String, Option<PerformanceProfile>),
    RepairInstance(String),
    ExportInstanceMrpack(String),
    ExportMrpackPicked(String, Option<PathBuf>),
    ExportMrpackFinished(Result<PathBuf, String>),
    ImportMrpackPick,
    ImportMrpackPicked(Option<PathBuf>),
    MrpackImported(Result<InstanceRecord, String>),

    LaunchInstance {
        id: String,
        quick_play: Option<String>,
    },
    CancelPrepare(String),
    StopInstance {
        id: String,
        force: bool,
    },
    LaunchStreamBatch(Vec<TaggedLaunchEvent>),
    Tick,
    DismissCrash(String),
    UploadCrashLog(String),
    CrashLogUploaded(Result<String, String>),
    ApplyCrashFix(String, CrashFixAction),

    InstanceDataRefreshed(InstanceScanSnapshot),
    DroppedFilesProcessed(DroppedFilesSummary),
    ContentFilterChanged(String),
    ToggleModRowHover(Option<String>),
    ToggleContentFile(PathBuf),
    ImportContentFilePick(String),
    ImportContentFilesPicked(String, Vec<PathBuf>),
    CheckContentUpdates(String),
    ContentUpdatesFinished(Result<usize, String>),
    InstallFpsPack(String),
    FpsPackFinished(Vec<String>),

    SetBrowseModrinth(bool),
    BrowseQueryChanged(String),
    BrowseSortChanged(ModrinthSort),
    BrowseSearchSubmit,
    BrowseSearchFinished(u64, Result<Vec<ModrinthSearchHit>, String>),
    ProjectIconLoaded(String, Option<PathBuf>),
    BrowseOpenProject(String),
    BrowseProjectLoaded(u64, Result<ModrinthProjectDetails, String>),
    BrowseVersionsLoaded(u64, String, Result<Vec<ModrinthVersion>, String>),
    BrowseSelectDetailTab(ModDetailsTab),
    BrowseSelectGalleryIndex(usize),
    BrowseToggleMarkdownDetails(usize),
    RemoteImageLoaded(String, Option<(Vec<u8>, u32, u32)>),
    BrowseCloseProject,
    BrowseInstallProject(String, ContentKind),
    BrowseInstallVersion {
        project_id: String,
        version: ModrinthVersion,
        kind: ContentKind,
    },
    BrowseInstallFinished(Vec<String>, Result<Vec<String>, String>),
    ModpackBrowseInstallFinished(String, Result<InstanceRecord, String>),
    MarkdownLinkClicked(String),

    RefreshScreenshots,
    StepLightboxScreenshot(isize),
    CopyScreenshot(PathBuf),
    CopyScreenshotFinished(Result<(), String>),
    OpenScreenshotsFolder(String),
    ConsoleFilterChanged(String),
    ClearConsole(String),
    CopyConsole(String),

    SelectNcTheme(String),
    ToggleSyncUiWithTheme(bool),
    ImportNcThemePick,
    ImportNcThemePicked(Option<PathBuf>),
    DeepLinkThemeInstalled(Result<InstalledNcTheme, String>),

    SelectAccount(String),
    OfflineNameChanged(String),
    SubmitOfflineAccount,
    StartMicrosoftBrowserLogin,
    StartMicrosoftDeviceLogin,
    CancelMicrosoftLogin,
    DeviceCodeReady(u64, Result<DeviceCodePrompt, String>),
    MicrosoftLoginFinished(u64, Result<(Account, SecretBackend), String>),
    AvatarLoaded(String, Option<Vec<u8>>),

    SelectLocale(LocaleMeta),
    SetThemeMode(ThemeMode),
    SetDefaultMemoryMb(u32),
    SetDefaultProfile(PerformanceProfile),
    ToggleDefaultTurbo(bool),
    SetDefaultJavaLabel(String),
    SetExtraJvmArgs(String),
    SetExtraGameArgs(String),
    #[cfg(target_os = "linux")]
    SetGpuPreference(GpuPreference),
    #[cfg(target_os = "linux")]
    ToggleGamemode(bool),
    #[cfg(target_os = "linux")]
    ToggleMangohud(bool),
    ToggleMinimizeOnLaunch(bool),
    ToggleDiscordRpc(bool),
    ToggleHomeAnimatedBackground(bool),
    SetNightClientChannel(NightClientChannel),
    CheckLauncherUpdates(bool),
    GitHubReleasesLoaded {
        seq: u64,
        channel: NightClientChannel,
        bundle: GitHubReleaseBundle,
        manual: bool,
    },
    OpenLauncherUpdateModal,
    DismissLauncherUpdate(String),
    ToggleChangelogDetails(usize),
    StartLauncherUpdate,
    LauncherUpdateProgress(f32),
    LauncherUpdateFinished(Result<PathBuf, String>),
    SetProxyUrl(String),
    ApplyProxyUrl(u64),
    InstallJavaMajor(u32),
    JavaInstalled {
        major: u32,
        assign_instance_id: Option<String>,
        result: Result<JavaRuntime, String>,
    },
    InstallDesktopShortcut,
    OpenDataFolder,
    OpenLocalesFolder,

    JavaScanned(Vec<JavaRuntime>),
    MojangVersionsLoaded(Result<Vec<ManifestVersionEntry>, String>),
    SystemEvent(Event),
    #[cfg(target_os = "linux")]
    WaylandDnd(smithay_clipboard::WaylandDndEvent),
    CopyText(String),
    OpenUrl(String),
    DismissToast,

    ToggleServersPopover,
    CloseServersPopover,

    OpenMigrationWizard,
    WelcomeBackToIntro,
    WelcomeSkip,
    WelcomeStartScan,
    WelcomeScanFinished(u64, Vec<DetectedLauncher>),
    WelcomeBrowseFolder,
    WelcomeFolderPicked(u64, Option<PathBuf>),
    WelcomeFolderInspected(u64, Option<DetectedLauncher>),
    WelcomeSelectLauncher(usize),
    WelcomeSelectProfile(usize),
    WelcomeCustomNameChanged(String),
    WelcomeToggleOption(&'static str),
    WelcomeStartImport,
    WelcomeImportFinished(u64, Result<(InstanceRecord, MigrationResult), String>),
    WelcomeImportAnother,
    WelcomeFinish,
}

pub struct App {
    pub paths: LauncherPaths,
    pub net: NetClient,
    pub config: LauncherConfig,
    pub i18n: I18nCatalog,
    pub palette: Palette,
    pub page: Page,
    pub last_non_settings_page: Page,
    pub instance_tab: InstanceTab,
    pub home_poster_handle: image::Handle,
    pub home_bg_paused: bool,
    pub home_video: BackgroundVideoPlayer,

    pub window_size: Size,
    pub corner_radius: f32,
    pub is_maximized: bool,
    pub last_titlebar_click: Option<Instant>,
    closing: bool,

    pub instances: Vec<InstanceRecord>,
    pub selected_instance_id: Option<String>,
    pub sidebar_filter: String,
    pub instance_sort: InstanceSort,
    pub statuses: HashMap<String, InstanceStatus>,
    pub logs: HashMap<String, Vec<String>>,
    pub console_filter: String,
    pub servers: HashMap<String, Vec<SavedServer>>,

    pub options_loader_draft: Option<(String, LoaderKind, Option<String>)>,

    pub loader_versions_cache: HashMap<(LoaderKind, String), Vec<LoaderVersionOption>>,
    pub loader_versions_loading: HashSet<(LoaderKind, String)>,

    launch_tx: mpsc::UnboundedSender<TaggedLaunchEvent>,
    launch_rx: Arc<Mutex<Option<mpsc::UnboundedReceiver<TaggedLaunchEvent>>>>,
    #[cfg(target_os = "linux")]
    dnd_rx: Arc<Mutex<Option<mpsc::UnboundedReceiver<smithay_clipboard::WaylandDndEvent>>>>,
    next_launch_run_id: u64,
    active_launch_runs: HashMap<String, u64>,
    launch_locks: HashMap<String, Arc<tokio::sync::Mutex<()>>>,
    deleting_instances: HashSet<String>,
    pending_boot_launch: Option<(String, Option<String>)>,
    prepare_cancels: HashMap<String, CancellationToken>,
    running_pids: HashMap<String, u32>,
    running_has_nightclient: HashSet<String>,
    pub running_started: HashMap<String, Instant>,
    user_stopped_flags: HashMap<String, Arc<AtomicBool>>,
    pub tick_now: Instant,

    pub content_filter: String,
    pub hovered_content_file: Option<String>,
    pub installed_mods: Vec<InstalledMod>,
    pub installed_packs: Vec<InstalledMod>,
    pub installed_shaders: Vec<InstalledMod>,
    pub screenshots: Vec<ScreenshotEntry>,
    loaded_content_instance_id: Option<String>,
    installed_registry_ids: BTreeSet<String>,
    refresh_seq: u64,
    last_focus_refresh: Option<Instant>,
    pub checking_updates: bool,
    pub installing_fps_pack: bool,

    pub browse_content_active: bool,
    browse_seq: u64,
    browse_detail_seq: u64,
    pub browse_query: String,
    pub browse_sort: ModrinthSort,
    pub browse_hits: Vec<ModrinthSearchHit>,
    pub browse_loading: bool,
    pub browse_detail_loading: bool,
    pub browse_detail: Option<ModrinthProjectDetails>,
    pub browse_detail_blocks: Vec<MdBlock>,
    pub browse_detail_tab: ModDetailsTab,
    pub browse_detail_versions: Vec<ModrinthVersion>,
    pub browse_detail_versions_loading: bool,
    pub browse_detail_expanded: HashSet<usize>,
    pub browse_detail_gallery_idx: usize,
    pub project_icons: HashMap<String, PathBuf>,
    pub remote_images: HashMap<String, RemoteImage>,
    remote_images_order: VecDeque<String>,
    remote_images_inflight: HashSet<String>,
    pub installing_projects: HashMap<String, bool>,
    installing_key_counts: HashMap<String, usize>,

    pub account_book: AccountBook,
    pub avatar_handles: HashMap<String, image::Handle>,
    pub default_avatar_handle: image::Handle,
    pub account_popover_open: bool,
    pub offline_name_input: String,
    pub ms_login_busy: bool,
    pub device_code_prompt: Option<DeviceCodePrompt>,
    ms_login_cancel: Option<CancellationToken>,
    ms_login_seq: u64,
    pub secret_backend: SecretBackend,

    pub java_runtimes: Vec<JavaRuntime>,
    pub installing_java_major: Option<u32>,
    pub system_ram_mb: u64,
    pub mojang_versions: Vec<ManifestVersionEntry>,
    pub mojang_loading: bool,
    pub night_manifest: NightClientManifest,
    pub installed_themes: Vec<InstalledNcTheme>,
    pub launcher_update: Option<LauncherUpdateInfo>,
    pub checking_launcher_update: bool,
    github_fetch_seq: u64,
    github_fetch_cancel: Option<CancellationToken>,
    last_github_fetch: Option<Instant>,
    pub update_changelog_blocks: Vec<MdBlock>,
    pub update_changelog_expanded: HashSet<usize>,
    pub installing_launcher_update: bool,
    pub launcher_update_progress: f32,
    pub launcher_update_error: Option<String>,
    update_cancel: Option<CancellationToken>,
    applied_proxy_url: Option<String>,
    proxy_apply_seq: u64,

    pub modal: Option<ActiveModal>,
    pub servers_popover_open: bool,
    pub welcome: Option<WelcomeState>,
    welcome_scan_seq: u64,
    welcome_browse_seq: u64,
    welcome_browse_busy: bool,
    welcome_import_seq: u64,
    pub toast: Option<Toast>,
    pub dragging_files: bool,
    discord_rpc: DiscordRpcHandle,
}

impl App {
    pub fn launcher_version(&self) -> &'static str {
        env!("CARGO_PKG_VERSION")
    }

    pub fn boot(deep_link: Option<DeepLink>, force_welcome: bool) -> (Self, Task<Message>) {
        let paths = LauncherPaths::new(LauncherPaths::default_root());
        let _ = paths.ensure_all();

        let mut config = load_config(&paths);
        let i18n = I18nCatalog::load(Some(&paths.locales_dir()), &config.locale);
        if let Some(meta) = i18n.active_meta() {
            config.locale = meta.code;
        }

        let (net, boot_proxy_error) = match NetClient::new(config.net.clone()) {
            Ok(client) => (client, None),
            Err(err) => {
                let invalid = config.net.proxy_url.take();
                let fallback = NetClient::new(config.net.clone())
                    .unwrap_or_else(|_| NetClient::new(Default::default()).unwrap());
                let msg = invalid.map(|bad| format!("Invalid saved proxy '{bad}': {err}"));
                (fallback, msg)
            }
        };
        let applied_proxy_url = net.config().proxy_url.clone();

        let mut instances = scan_instances(&paths);
        if !config.onboarding_completed && !instances.is_empty() && !force_welcome {
            config.onboarding_completed = true;
            let _ = save_config(&paths, &config);
        }
        let show_welcome = force_welcome || (!config.onboarding_completed && instances.is_empty());
        let selected_instance_id = config
            .selected_instance_id
            .clone()
            .filter(|id| instances.iter().any(|i| &i.config.id == id))
            .or_else(|| instances.first().map(|i| i.config.id.clone()));

        let account_book = load_accounts(&paths);
        let secret_backend = SecretStore::new(paths.vault_file()).detect_backend();
        let night_manifest =
            read_json_with_backup::<NightClientManifest>(&paths.nightclient_manifest_cache())
                .unwrap_or_else(default_embedded_manifest);
        let installed_themes = list_installed_themes(&paths.nightclient_themes_dir());

        let active_tokens = installed_themes
            .iter()
            .find(|t| t.id == config.active_theme_id)
            .map(|t| &t.tokens);
        let palette = Palette::resolve(config.theme_mode, config.sync_ui_with_nc_theme, active_tokens);

        let default_avatar_handle = image::Handle::from_bytes(default_steve_head_png());
        let mut avatar_handles = HashMap::new();
        for acc in &account_book.accounts {
            let cached = paths.skins_cache_dir().join(format!("{}_v2.png", acc.id));
            if let Ok(bytes) = std::fs::read(&cached) {
                avatar_handles.insert(acc.id.clone(), image::Handle::from_bytes(bytes));
            }
        }

        let (launch_tx, launch_rx) = mpsc::unbounded_channel();
        #[cfg(target_os = "linux")]
        let dnd_rx = {
            let (dnd_tx, rx) = mpsc::unbounded_channel();
            smithay_clipboard::register_dnd_listener(move |ev| {
                let _ = dnd_tx.send(ev);
            });
            Arc::new(Mutex::new(Some(rx)))
        };

        let home_animated = config.home_animated_background;
        let home_poster_handle = image::Handle::from_bytes(HOME_BG_POSTER_WEBP);
        let home_video = BackgroundVideoPlayer::spawn(!show_welcome && home_animated);

        let mut app = Self {
            paths,
            net,
            config,
            i18n,
            palette,
            page: Page::Home,
            last_non_settings_page: Page::Home,
            instance_tab: InstanceTab::Mods,
            home_poster_handle,
            home_bg_paused: false,
            home_video,
            window_size: Size::new(1120.0, 720.0),
            corner_radius: 12.0,
            is_maximized: false,
            last_titlebar_click: None,
            closing: false,
            instances: Vec::new(),
            selected_instance_id,
            sidebar_filter: String::new(),
            instance_sort: InstanceSort::LastPlayed,
            statuses: HashMap::new(),
            logs: HashMap::new(),
            console_filter: String::new(),
            servers: HashMap::new(),
            options_loader_draft: None,
            loader_versions_cache: HashMap::new(),
            loader_versions_loading: HashSet::new(),
            launch_tx,
            launch_rx: Arc::new(Mutex::new(Some(launch_rx))),
            #[cfg(target_os = "linux")]
            dnd_rx,
            next_launch_run_id: 0,
            active_launch_runs: HashMap::new(),
            launch_locks: HashMap::new(),
            deleting_instances: HashSet::new(),
            pending_boot_launch: None,
            prepare_cancels: HashMap::new(),
            running_pids: HashMap::new(),
            running_has_nightclient: HashSet::new(),
            running_started: HashMap::new(),
            user_stopped_flags: HashMap::new(),
            tick_now: Instant::now(),
            content_filter: String::new(),
            hovered_content_file: None,
            installed_mods: Vec::new(),
            installed_packs: Vec::new(),
            installed_shaders: Vec::new(),
            screenshots: Vec::new(),
            loaded_content_instance_id: None,
            installed_registry_ids: BTreeSet::new(),
            refresh_seq: 0,
            last_focus_refresh: None,
            checking_updates: false,
            installing_fps_pack: false,
            browse_content_active: false,
            browse_seq: 0,
            browse_detail_seq: 0,
            browse_query: String::new(),
            browse_sort: ModrinthSort::Downloads,
            browse_hits: Vec::new(),
            browse_loading: false,
            browse_detail_loading: false,
            browse_detail: None,
            browse_detail_blocks: Vec::new(),
            browse_detail_tab: ModDetailsTab::Description,
            browse_detail_versions: Vec::new(),
            browse_detail_versions_loading: false,
            browse_detail_expanded: HashSet::new(),
            browse_detail_gallery_idx: 0,
            project_icons: HashMap::new(),
            remote_images: HashMap::new(),
            remote_images_order: VecDeque::new(),
            remote_images_inflight: HashSet::new(),
            installing_projects: HashMap::new(),
            installing_key_counts: HashMap::new(),
            account_book,
            avatar_handles,
            default_avatar_handle,
            account_popover_open: false,
            offline_name_input: String::new(),
            ms_login_busy: false,
            device_code_prompt: None,
            ms_login_cancel: None,
            ms_login_seq: 0,
            secret_backend,
            java_runtimes: Vec::new(),
            installing_java_major: None,
            system_ram_mb: total_memory_mb(),
            mojang_versions: Vec::new(),
            mojang_loading: false,
            night_manifest,
            installed_themes,
            launcher_update: None,
            checking_launcher_update: false,
            github_fetch_seq: 0,
            github_fetch_cancel: None,
            last_github_fetch: None,
            update_changelog_blocks: Vec::new(),
            update_changelog_expanded: HashSet::new(),
            installing_launcher_update: false,
            launcher_update_progress: 0.0,
            launcher_update_error: None,
            update_cancel: None,
            applied_proxy_url,
            proxy_apply_seq: 0,
            modal: None,
            servers_popover_open: false,
            welcome: if show_welcome {
                Some(WelcomeState::intro())
            } else {
                None
            },
            welcome_scan_seq: 0,
            welcome_browse_seq: 0,
            welcome_browse_busy: false,
            welcome_import_seq: 0,
            toast: None,
            dragging_files: false,
            discord_rpc: DiscordRpcHandle::spawn(None),
        };

        if let Some(err) = boot_proxy_error {
            let msg = app.tr_fmt("toast.error_prefix", &[("err", &err)]);
            app.show_toast(msg, true);
        }

        let mut tasks = Vec::new();
        instances.sort_by_key(|a| std::cmp::Reverse(a.config.last_played_at));
        app.instances = instances;
        app.sync_options_loader_draft();
        app.sync_discord_rpc();
        tasks.push(app.spawn_refresh_selected_instance());

        tasks.push(blur::apply_window_blur(
            app.window_size.width as i32,
            app.window_size.height as i32,
            app.corner_radius as i32,
            app.palette.is_dark,
            Message::BlurApplied,
        ));

        let runtimes_dir = app.paths.runtimes_dir();
        let probes_file = app.paths.java_probes_file();
        tasks.push(Task::perform(
            async move {
                tokio::task::spawn_blocking(move || {
                    scan_java_runtimes(&runtimes_dir, &probes_file)
                })
                .await
                .unwrap_or_default()
            },
            Message::JavaScanned,
        ));

        app.mojang_loading = true;
        let net_v = app.net.clone();
        let paths_v = app.paths.clone();
        tasks.push(Task::perform(
            async move {
                let cancel = CancellationToken::new();
                fetch_version_manifest(&net_v, &paths_v, &cancel)
                    .await
                    .map(|m| m.versions)
                    .map_err(|e| e.to_string())
            },
            Message::MojangVersionsLoaded,
        ));

        tasks.push(app.spawn_github_releases_check(false, true));

        for acc in app.account_book.accounts.clone() {
            let net_a = app.net.clone();
            let skins_dir = app.paths.skins_cache_dir();
            let id = acc.id.clone();
            tasks.push(Task::perform(
                async move {
                    let cancel = CancellationToken::new();
                    let path = fetch_avatar_png(&net_a, &skins_dir, &acc, &cancel).await;
                    let bytes = match path {
                        Some(p) => tokio::task::spawn_blocking(move || std::fs::read(&p).ok())
                            .await
                            .ok()
                            .flatten(),
                        None => None,
                    };
                    (id, bytes)
                },
                |(id, bytes)| Message::AvatarLoaded(id, bytes),
            ));
        }

        if let Some(inst) = app.selected_instance().cloned()
            && inst.config.loader != LoaderKind::Vanilla
        {
            tasks.push(app.ensure_loader_versions_task(
                inst.config.loader,
                inst.config.mc_version,
            ));
        }

        if let Some(action) = deep_link {
            match action {
                DeepLink::LaunchInstance(target) => {
                    if let Some(inst) = app.instances.iter().find(|i| {
                        i.config.id == target || i.config.name.eq_ignore_ascii_case(&target)
                    }) {
                        let id = inst.config.id.clone();
                        if inst.config.nightclient_enabled {
                            app.pending_boot_launch = Some((id, None));
                        } else {
                            tasks.push(Task::done(Message::LaunchInstance {
                                id,
                                quick_play: None,
                            }));
                        }
                    }
                }
                DeepLink::JoinServer(addr) => {
                    if let Some(inst) = app.selected_instance() {
                        let id = inst.config.id.clone();
                        if inst.config.nightclient_enabled {
                            app.pending_boot_launch = Some((id, Some(addr)));
                        } else {
                            tasks.push(Task::done(Message::LaunchInstance {
                                id,
                                quick_play: Some(addr),
                            }));
                        }
                    }
                }
                DeepLink::InstallTheme(url) => {
                    let net_t = app.net.clone();
                    let paths_t = app.paths.clone();
                    tasks.push(Task::perform(
                        install_theme_from_deep_link(net_t, paths_t, url),
                        Message::DeepLinkThemeInstalled,
                    ));
                }
            }
        }

        (app, Task::batch(tasks))
    }

    pub fn title(&self) -> String {
        self.tr("app.title").to_string()
    }

    pub fn theme(&self) -> Theme {
        self.palette.iced_theme()
    }

    pub fn tr<'a>(&'a self, key: &'a str) -> &'a str {
        self.i18n.tr(key)
    }

    pub fn tr_fmt(&self, key: &str, args: &[(&str, &str)]) -> String {
        self.i18n.tr_fmt(key, args)
    }

    pub fn selected_instance(&self) -> Option<&InstanceRecord> {
        let id = self.selected_instance_id.as_deref()?;
        self.instances.iter().find(|i| i.config.id == id)
    }

    pub fn active_account(&self) -> Option<&Account> {
        let id = self.account_book.active_account_id.as_deref()?;
        self.account_book.accounts.iter().find(|a| a.id == id)
    }

    pub fn avatar_handle_for(&self, account_id: &str) -> &image::Handle {
        self.avatar_handles
            .get(account_id)
            .unwrap_or(&self.default_avatar_handle)
    }

    pub fn is_visuals_eligible(&self, loader: LoaderKind, mc_version: &str) -> bool {
        loader == LoaderKind::Fabric
            && self
                .night_manifest
                .release(self.config.nightclient_channel)
                .is_some_and(|r| r.supported_mc.iter().any(|v| v == mc_version))
    }

    pub fn elapsed_secs(&self, instance_id: &str) -> Option<u64> {
        if matches!(
            self.statuses.get(instance_id),
            Some(InstanceStatus::Running { .. })
        ) {
            self.running_started
                .get(instance_id)
                .map(|started| self.tick_now.saturating_duration_since(*started).as_secs())
        } else {
            None
        }
    }

    pub fn visuals_compat_for(&self, inst: &InstanceRecord) -> VisualsCompatibility {
        evaluate_compatibility(
            &self.night_manifest,
            self.config.nightclient_channel,
            &inst.config.mc_version,
            inst.config.loader.id(),
            inst.config.loader_version.as_deref(),
        )
    }

    pub fn current_content_kind(&self) -> ContentKind {
        match self.instance_tab {
            InstanceTab::ResourcePacks => ContentKind::ResourcePack,
            InstanceTab::Shaders => ContentKind::Shader,
            _ => ContentKind::Mod,
        }
    }

    pub fn is_compact(&self) -> bool {
        self.window_size.width < 940.0
    }

    pub fn loader_version_dropdown_options(
        &self,
        loader: LoaderKind,
        mc_version: &str,
        current: Option<&str>,
    ) -> (Vec<String>, String) {
        let auto_label = self.tr("options.loader_auto").to_string();
        let mut opts = vec![auto_label.clone()];
        let key = (loader, mc_version.to_string());
        if let Some(list) = self.loader_versions_cache.get(&key) {
            for item in list.iter().take(40) {
                if !opts.contains(&item.version) {
                    opts.push(item.version.clone());
                }
            }
        }
        let selected = match current {
            Some(v) if !v.trim().is_empty() => {
                let s = v.trim().to_string();
                if !opts.contains(&s) {
                    opts.insert(1, s.clone());
                }
                s
            }
            _ => auto_label,
        };
        (opts, selected)
    }

    pub fn java_dropdown_options(
        &self,
        current_path: Option<&str>,
        global_mode: bool,
    ) -> (Vec<String>, String) {
        let auto_label = if global_mode {
            self.tr("settings.java_auto").to_string()
        } else {
            self.tr("options.java_auto").to_string()
        };
        let current_trimmed = current_path.map(str::trim).filter(|s| !s.is_empty());
        let mut opts = vec![auto_label.clone()];
        let mut selected = None;
        for rt in &self.java_runtimes {
            let rt_path = rt.path.to_string_lossy();
            let label = format!("Java {} ({})", rt.major, rt_path);
            if current_trimmed == Some(rt_path.as_ref()) {
                selected = Some(label.clone());
            }
            if !opts.contains(&label) {
                opts.push(label);
            }
        }
        let selected = match (selected, current_trimmed) {
            (Some(label), _) => label,
            (None, Some(path)) => {
                let custom_label = format!("Custom ({path})");
                if !opts.contains(&custom_label) {
                    opts.insert(1, custom_label.clone());
                }
                custom_label
            }
            (None, None) => auto_label,
        };
        (opts, selected)
    }

    fn resolve_java_label_to_path(&self, label: &str) -> Option<String> {
        for rt in &self.java_runtimes {
            let candidate = format!("Java {} ({})", rt.major, rt.path.to_string_lossy());
            if candidate == label {
                return Some(rt.path.to_string_lossy().to_string());
            }
        }
        label
            .strip_prefix("Custom (")
            .and_then(|s| s.strip_suffix(')'))
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
    }

    fn persist_config(&self) {
        let mut to_save = self.config.clone();
        to_save.net.proxy_url = self.applied_proxy_url.clone();
        let _ = save_config(&self.paths, &to_save);
    }

    fn apply_pending_proxy_url(&mut self) -> bool {
        self.proxy_apply_seq = self.proxy_apply_seq.wrapping_add(1);
        let desired = self.config.net.proxy_url.clone();
        if desired == self.applied_proxy_url {
            return true;
        }
        let mut candidate_net = self.config.net.clone();
        candidate_net.proxy_url = desired.clone();
        match NetClient::new(candidate_net) {
            Ok(client) => {
                self.net = client;
                self.applied_proxy_url = desired;
                self.persist_config();
                true
            }
            Err(err) => {
                let msg = self.tr_fmt("toast.error_prefix", &[("err", &err.to_string())]);
                self.show_toast(msg, true);
                false
            }
        }
    }

    fn finalize_proxy_url(&mut self) {
        if !self.apply_pending_proxy_url() {
            self.config.net.proxy_url = self.applied_proxy_url.clone();
        }
    }

    fn refresh_palette(&mut self) {
        let active_tokens = self
            .installed_themes
            .iter()
            .find(|t| t.id == self.config.active_theme_id)
            .map(|t| &t.tokens);
        self.palette = Palette::resolve(
            self.config.theme_mode,
            self.config.sync_ui_with_nc_theme,
            active_tokens,
        );
    }

    pub fn show_toast(&mut self, message: impl Into<String>, is_error: bool) {
        self.toast = Some(Toast {
            message: message.into(),
            is_error,
        });
    }

    fn sort_instances(&mut self) {
        match self.instance_sort {
            InstanceSort::LastPlayed => {
                self.instances
                    .sort_by_key(|a| std::cmp::Reverse(a.config.last_played_at));
            }
            InstanceSort::Name => {
                self.instances.sort_by_key(|a| a.config.name.to_lowercase());
            }
            InstanceSort::Playtime => {
                self.instances
                    .sort_by_key(|a| std::cmp::Reverse(a.config.playtime_secs));
            }
        }
    }

    fn sync_options_loader_draft(&mut self) {
        self.options_loader_draft = self.selected_instance().map(|inst| {
            (
                inst.config.id.clone(),
                inst.config.loader,
                inst.config.loader_version.clone(),
            )
        });
    }

    fn ensure_loader_versions_task(
        &mut self,
        loader: LoaderKind,
        mc_version: String,
    ) -> Task<Message> {
        if loader == LoaderKind::Vanilla {
            return Task::none();
        }
        let key = (loader, mc_version.clone());
        if self.loader_versions_cache.contains_key(&key)
            || !self.loader_versions_loading.insert(key)
        {
            return Task::none();
        }
        let net = self.net.clone();
        let paths = self.paths.clone();
        let mc_req = mc_version.clone();
        Task::perform(
            async move {
                let cancel = CancellationToken::new();
                fetch_loader_versions(&net, &paths, loader, &mc_req, &cancel)
                    .await
                    .map_err(|e| e.to_string())
            },
            move |result| Message::LoaderVersionsLoaded {
                loader,
                mc_version,
                result,
            },
        )
    }

    fn clear_loaded_instance_content(&mut self) {
        self.loaded_content_instance_id = None;
        self.installed_mods.clear();
        self.installed_packs.clear();
        self.installed_shaders.clear();
        self.screenshots.clear();
        self.installed_registry_ids.clear();
        self.hovered_content_file = None;
    }

    fn reset_browse_state(&mut self) {
        self.browse_seq = self.browse_seq.wrapping_add(1);
        self.browse_detail_seq = self.browse_detail_seq.wrapping_add(1);
        self.browse_content_active = false;
        self.browse_loading = false;
        self.browse_hits.clear();
        self.browse_detail = None;
        self.browse_detail_loading = false;
        self.browse_detail_blocks.clear();
        self.browse_detail_versions.clear();
        self.browse_detail_versions_loading = false;
        self.browse_detail_expanded.clear();
        self.browse_detail_gallery_idx = 0;
        self.browse_detail_tab = ModDetailsTab::Description;
        self.content_filter.clear();
        self.clear_remote_images_if_unused();
    }

    fn clear_remote_images_if_unused(&mut self) {
        if self.browse_detail.is_none()
            && !self.browse_detail_loading
            && !matches!(self.modal, Some(ActiveModal::LauncherUpdate))
        {
            self.remote_images.clear();
            self.remote_images_order.clear();
        }
    }

    fn insert_remote_image(&mut self, url: String, img: RemoteImage) {
        if let Some(slot) = self.remote_images.get_mut(&url) {
            *slot = img;
            if let Some(pos) = self.remote_images_order.iter().position(|u| u == &url) {
                self.remote_images_order.remove(pos);
            }
            self.remote_images_order.push_back(url);
            return;
        }
        while self.remote_images.len() >= MAX_REMOTE_IMAGES_CACHED {
            if let Some(oldest) = self.remote_images_order.pop_front() {
                self.remote_images.remove(&oldest);
            } else {
                self.remote_images.clear();
                break;
            }
        }
        self.remote_images.insert(url.clone(), img);
        self.remote_images_order.push_back(url);
    }

    fn mark_installing_keys(&mut self, keys: &[String]) {
        for key in keys {
            let count = self.installing_key_counts.entry(key.clone()).or_insert(0);
            *count += 1;
            self.installing_projects.insert(key.clone(), true);
        }
    }

    fn unmark_installing_keys(&mut self, keys: &[String]) {
        for key in keys {
            if let Some(count) = self.installing_key_counts.get_mut(key) {
                *count = count.saturating_sub(1);
                if *count == 0 {
                    self.installing_key_counts.remove(key);
                    self.installing_projects.remove(key);
                }
            } else {
                self.installing_projects.remove(key);
            }
        }
    }

    fn spawn_github_releases_check(&mut self, manual: bool, force: bool) -> Task<Message> {
        if !force && self.checking_launcher_update {
            return Task::none();
        }
        if let Some(prev) = self.github_fetch_cancel.take() {
            prev.cancel();
        }
        self.github_fetch_seq = self.github_fetch_seq.wrapping_add(1).max(1);
        let seq = self.github_fetch_seq;
        let cancel = CancellationToken::new();
        self.github_fetch_cancel = Some(cancel.clone());
        self.checking_launcher_update = true;
        self.launcher_update_error = None;
        let net = self.net.clone();
        let paths = self.paths.clone();
        let channel = self.config.nightclient_channel;
        let cur_ver = self.launcher_version();
        Task::perform(
            async move {
                fetch_github_releases_bundle(&net, &paths, channel, cur_ver, &cancel).await
            },
            move |bundle| Message::GitHubReleasesLoaded {
                seq,
                channel,
                bundle,
                manual,
            },
        )
    }

    fn spawn_install_java(
        &mut self,
        major: u32,
        assign_instance_id: Option<String>,
    ) -> Task<Message> {
        if let Some(ref inst_id) = assign_instance_id
            && let Some(existing) = self
                .java_runtimes
                .iter()
                .find(|r| r.major == major && r.path.is_file())
                .cloned()
        {
            if let Some(inst) = self.instances.iter_mut().find(|i| &i.config.id == inst_id) {
                inst.config.java_path_override = Some(existing.path.to_string_lossy().to_string());
                let _ = save_instance_config(&inst.dir, &inst.config);
            }
            let msg = self.tr_fmt("toast.java_installed", &[("major", &major.to_string())]);
            self.show_toast(msg, false);
            return Task::none();
        }
        if self.installing_java_major.is_some() {
            return Task::none();
        }
        self.installing_java_major = Some(major);
        let net = self.net.clone();
        let runtimes_dir = self.paths.runtimes_dir();
        Task::perform(
            async move {
                let cancel = CancellationToken::new();
                install_java_runtime(&net, &runtimes_dir, major, &cancel, |_, _| {})
                    .await
                    .map_err(|e| e.to_string())
            },
            move |result| Message::JavaInstalled {
                major,
                assign_instance_id,
                result,
            },
        )
    }

    fn handle_mrpack_imported(&mut self, res: Result<InstanceRecord, String>) -> Task<Message> {
        match res {
            Ok(rec) => {
                let name = rec.config.name.clone();
                let id = rec.config.id.clone();
                self.instances.insert(0, rec);
                self.sort_instances();
                self.selected_instance_id = Some(id.clone());
                self.config.selected_instance_id = Some(id);
                self.reset_browse_state();
                self.persist_config();
                self.sync_options_loader_draft();
                let msg = self.tr_fmt("toast.mrpack_imported", &[("name", &name)]);
                self.show_toast(msg, false);
                return self.spawn_refresh_selected_instance();
            }
            Err(e) => {
                if !e.eq_ignore_ascii_case("login cancelled") {
                    let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                    self.show_toast(msg, true);
                }
            }
        }
        Task::none()
    }

    pub fn spawn_refresh_selected_instance(&mut self) -> Task<Message> {
        let Some(inst) = self.selected_instance().cloned() else {
            self.refresh_seq = self.refresh_seq.wrapping_add(1);
            self.clear_loaded_instance_content();
            return Task::none();
        };

        if self.loaded_content_instance_id.as_deref() != Some(inst.config.id.as_str()) {
            self.clear_loaded_instance_content();
        }

        self.refresh_seq = self.refresh_seq.wrapping_add(1);
        let seq = self.refresh_seq;
        let instance_id = inst.config.id;
        let inst_dir = inst.dir;
        let mod_cache_db = self.paths.mod_cache_db();
        let icons_dir = self.paths.icons_cache_dir();
        let thumbs_dir = self.paths.thumbnails_cache_dir();

        Task::perform(
            async move {
                tokio::task::spawn_blocking(move || {
                    let cache = ModMetaCache::new(mod_cache_db, icons_dir);
                    let mods = cache.scan_mods_dir(&inst_dir.join("mods"));
                    let packs = scan_simple_pack_dir(&inst_dir.join("resourcepacks"));
                    let shaders = scan_simple_pack_dir(&inst_dir.join("shaderpacks"));
                    let screenshots = scan_screenshots(&inst_dir, &thumbs_dir);
                    let servers = read_servers_dat(&inst_dir);
                    let mut existing_files: HashSet<&str> = HashSet::new();
                    for item in mods.iter().chain(packs.iter()).chain(shaders.iter()) {
                        existing_files.insert(item.filename.as_str());
                        if let Some(stripped) = item.filename.strip_suffix(".disabled") {
                            existing_files.insert(stripped);
                        }
                    }
                    let mut registry_ids = BTreeSet::new();
                    let reg = ContentRegistry::load(&inst_dir);
                    for (pid, entry) in reg.entries {
                        let entry_base = entry
                            .filename
                            .strip_suffix(".disabled")
                            .unwrap_or(&entry.filename);
                        if entry_base.is_empty() || !existing_files.contains(entry_base) {
                            continue;
                        }
                        if !pid.is_empty() {
                            registry_ids.insert(pid);
                        }
                        if !entry.version_id.is_empty() {
                            registry_ids.insert(entry.version_id);
                        }
                    }
                    InstanceScanSnapshot {
                        seq,
                        instance_id,
                        mods,
                        packs,
                        shaders,
                        screenshots,
                        servers,
                        registry_ids,
                    }
                })
                .await
                .ok()
            },
            |snap| match snap {
                Some(s) => Message::InstanceDataRefreshed(s),
                None => Message::NoOp,
            },
        )
    }

    pub fn any_instance_running(&self) -> bool {
        !self.running_pids.is_empty()
            || self
                .statuses
                .values()
                .any(|s| matches!(s, InstanceStatus::Running { .. }))
    }

    pub fn should_animate_home_bg(&self) -> bool {
        !self.closing
            && self.page == Page::Home
            && self.welcome.is_none()
            && self.modal.is_none()
            && !self.ms_login_busy
            && self.config.home_animated_background
            && !self.home_bg_paused
            && !self.any_instance_running()
    }

    fn sync_home_video_playback(&mut self) {
        self.home_video.set_playing(self.should_animate_home_bg());
        if !self.config.home_animated_background {
            self.home_video.clear_current_frame();
        }
    }

    fn compute_discord_presence(&self) -> Option<LauncherPresence> {
        if self.closing || !self.config.discord_rpc_enabled {
            return None;
        }
        let large_text = format!("NightClient Launcher v{}", self.launcher_version());
        let start = Some(self.discord_rpc.session_start_sec());

        if !self.running_has_nightclient.is_empty() {
            return None;
        }

        if let Some(id) = self.running_pids.keys().next()
            && let Some(inst) = self.instances.iter().find(|i| &i.config.id == id)
        {
            return Some(LauncherPresence {
                details: format!("{} {}", self.tr("rpc.playing_mc"), inst.config.mc_version),
                state: format!("{} · {}", inst.config.name, inst.config.loader.display_name()),
                large_text,
                start_timestamp_sec: start,
            });
        }

        if let Some(id) = self.prepare_cancels.keys().next()
            && let Some(inst) = self.instances.iter().find(|i| &i.config.id == id)
        {
            return Some(LauncherPresence {
                details: format!("{} {}", self.tr("rpc.launching_mc"), inst.config.mc_version),
                state: "NightClient Launcher".to_string(),
                large_text,
                start_timestamp_sec: start,
            });
        }

        let details = match self.selected_instance() {
            Some(inst) => format!("NightClient Launcher · MC {}", inst.config.mc_version),
            None => "NightClient Launcher".to_string(),
        };
        let state = match self.page {
            Page::Home => self.tr("rpc.browsing").to_string(),
            Page::Workspace => self.tr("rpc.configuring").to_string(),
            Page::Settings => self.tr("rpc.in_settings").to_string(),
        };
        Some(LauncherPresence {
            details,
            state,
            large_text,
            start_timestamp_sec: start,
        })
    }

    fn sync_discord_rpc(&self) {
        self.discord_rpc.update(self.compute_discord_presence());
    }

    pub fn subscription(&self) -> Subscription<Message> {
        let events = iced::event::listen_with(filter_system_event);
        let launch_stream = Subscription::run_with(
            LaunchStreamKey(Arc::as_ptr(&self.launch_rx) as usize, self.launch_rx.clone()),
            build_launch_stream,
        );
        let mut subs = vec![events, launch_stream];

        #[cfg(target_os = "linux")]
        {
            subs.push(Subscription::run_with(
                DndStreamKey(Arc::as_ptr(&self.dnd_rx) as usize, self.dnd_rx.clone()),
                build_dnd_stream,
            ));
        }

        if self.any_instance_running() {
            subs.push(iced::time::every(Duration::from_secs(1)).map(|_| Message::Tick));
        }
        subs.push(
            iced::time::every(Duration::from_secs(900))
                .map(|_| Message::CheckLauncherUpdates(false)),
        );
        Subscription::batch(subs)
    }

    pub fn view(&self) -> Element<'_, Message> {
        views::view_app(self)
    }

    pub fn update(&mut self, message: Message) -> Task<Message> {
        let task = self.update_inner(message);
        self.sync_home_video_playback();
        self.sync_discord_rpc();
        task
    }

    fn update_inner(&mut self, message: Message) -> Task<Message> {
        match message {
            Message::TitleBarPressed => {
                let now = Instant::now();
                let is_double_click = self
                    .last_titlebar_click
                    .replace(now)
                    .is_some_and(|prev| {
                        now.saturating_duration_since(prev) < Duration::from_millis(360)
                    });
                if is_double_click {
                    self.last_titlebar_click = None;
                    return window::latest().and_then(window::toggle_maximize);
                }
                window::latest().and_then(window::drag)
            }
            Message::MinimizeWindow => {
                window::latest().and_then(|id| window::minimize(id, true))
            }
            Message::MaximizeWindow => window::latest().and_then(window::toggle_maximize),
            Message::CloseWindow => {
                self.apply_pending_proxy_url();
                self.closing = true;
                self.discord_rpc.update(None);
                self.ms_login_seq = self.ms_login_seq.wrapping_add(1);
                if let Some(c) = self.ms_login_cancel.take() {
                    c.cancel();
                }
                if let Some(c) = self.update_cancel.take() {
                    c.cancel();
                }
                if let Some(c) = self.github_fetch_cancel.take() {
                    c.cancel();
                }
                for (id, c) in self.prepare_cancels.drain() {
                    c.cancel();
                    self.active_launch_runs.remove(&id);
                }
                window::latest().and_then(window::close)
            }
            Message::ResizeWindow(dir) => {
                window::latest().and_then(move |id| window::drag_resize(id, dir))
            }
            Message::WindowResized(size) => {
                self.window_size = size;
                let w = size.width as i32;
                let h = size.height as i32;
                let r = self.corner_radius as i32;
                Task::batch([
                    window::latest()
                        .and_then(window::is_maximized)
                        .map(Message::WindowMaximizedState),
                    blur::apply_window_blur(w, h, r, self.palette.is_dark, Message::BlurApplied),
                ])
            }
            Message::WindowMaximizedState(maxed) => {
                if self.is_maximized == maxed {
                    return Task::none();
                }
                self.is_maximized = maxed;
                self.corner_radius = if maxed { 0.0 } else { 12.0 };
                blur::apply_window_blur(
                    self.window_size.width as i32,
                    self.window_size.height as i32,
                    self.corner_radius as i32,
                    self.palette.is_dark,
                    Message::BlurApplied,
                )
            }
            Message::BlurApplied | Message::NoOp => Task::none(),

            Message::SelectPage(page) => {
                if self.page == Page::Settings && page != Page::Settings {
                    self.finalize_proxy_url();
                }
                if page != Page::Settings {
                    self.last_non_settings_page = page;
                }
                self.page = page;
                self.account_popover_open = false;
                self.servers_popover_open = false;
                Task::none()
            }
            Message::SelectInstance(id) => {
                if self.page == Page::Settings {
                    self.finalize_proxy_url();
                }
                self.page = Page::Workspace;
                self.last_non_settings_page = Page::Workspace;
                self.account_popover_open = false;
                self.servers_popover_open = false;
                self.selected_instance_id = Some(id.clone());
                self.config.selected_instance_id = Some(id);
                self.reset_browse_state();
                self.persist_config();
                self.sync_options_loader_draft();
                let mut tasks = vec![self.spawn_refresh_selected_instance()];
                if let Some(inst) = self.selected_instance().cloned()
                    && inst.config.loader != LoaderKind::Vanilla
                {
                    tasks.push(self.ensure_loader_versions_task(
                        inst.config.loader,
                        inst.config.mc_version,
                    ));
                }
                Task::batch(tasks)
            }
            Message::SelectHomeInstance(id) => {
                self.account_popover_open = false;
                self.servers_popover_open = false;
                self.selected_instance_id = Some(id.clone());
                self.config.selected_instance_id = Some(id);
                self.reset_browse_state();
                self.persist_config();
                self.sync_options_loader_draft();
                self.spawn_refresh_selected_instance()
            }
            Message::ToggleHomeBgPaused => {
                self.home_bg_paused = !self.home_bg_paused;
                Task::none()
            }
            Message::SelectInstanceTab(tab) => {
                self.instance_tab = tab;
                self.reset_browse_state();
                let mut tasks = vec![self.spawn_refresh_selected_instance()];
                if tab == InstanceTab::Options
                    && let Some(inst) = self.selected_instance().cloned()
                {
                    self.sync_options_loader_draft();
                    if inst.config.loader != LoaderKind::Vanilla {
                        tasks.push(self.ensure_loader_versions_task(
                            inst.config.loader,
                            inst.config.mc_version,
                        ));
                    }
                }
                Task::batch(tasks)
            }
            Message::SidebarFilterChanged(q) => {
                self.sidebar_filter = q;
                Task::none()
            }
            Message::CycleInstanceSort => {
                self.instance_sort = match self.instance_sort {
                    InstanceSort::LastPlayed => InstanceSort::Name,
                    InstanceSort::Name => InstanceSort::Playtime,
                    InstanceSort::Playtime => InstanceSort::LastPlayed,
                };
                self.sort_instances();
                Task::none()
            }
            Message::RefreshAll => {
                self.instances = scan_instances(&self.paths);
                self.sort_instances();
                let next_selected = self
                    .selected_instance_id
                    .clone()
                    .filter(|id| self.instances.iter().any(|i| &i.config.id == id))
                    .or_else(|| self.instances.first().map(|i| i.config.id.clone()));
                let selection_changed = next_selected != self.selected_instance_id;
                if selection_changed {
                    self.selected_instance_id = next_selected.clone();
                    self.config.selected_instance_id = next_selected;
                    self.reset_browse_state();
                    self.persist_config();
                }
                self.sync_options_loader_draft();
                self.installed_themes =
                    list_installed_themes(&self.paths.nightclient_themes_dir());
                let mut tasks = vec![self.spawn_refresh_selected_instance()];
                if selection_changed
                    && let Some(inst) = self.selected_instance().cloned()
                    && inst.config.loader != LoaderKind::Vanilla
                {
                    tasks.push(self.ensure_loader_versions_task(
                        inst.config.loader,
                        inst.config.mc_version,
                    ));
                }
                Task::batch(tasks)
            }

            Message::OpenCreateModal => {
                self.account_popover_open = false;
                let form = CreateInstanceForm::default();
                let loader = form.loader;
                let mc = form.mc_version.clone();
                self.modal = Some(ActiveModal::CreateInstance(form));
                self.ensure_loader_versions_task(loader, mc)
            }
            Message::OpenModal(modal) => {
                self.account_popover_open = false;
                let preload = match &modal {
                    ActiveModal::CloneInstance(f) => Some((f.target_loader, f.target_mc.clone())),
                    _ => None,
                };
                self.modal = Some(modal);
                if let Some((loader, mc)) = preload {
                    return self.ensure_loader_versions_task(loader, mc);
                }
                Task::none()
            }
            Message::CloseModal => {
                let was_update_modal = matches!(self.modal, Some(ActiveModal::LauncherUpdate));
                self.modal = None;
                if was_update_modal {
                    self.clear_remote_images_if_unused();
                }
                Task::none()
            }
            Message::RequestDelete(pending) => {
                self.account_popover_open = false;
                self.modal = Some(ActiveModal::ConfirmDelete(pending));
                Task::none()
            }
            Message::ConfirmDeleteExecute => {
                let Some(ActiveModal::ConfirmDelete(pending)) = self.modal.take() else {
                    return Task::none();
                };
                match pending {
                    PendingDelete::Instance { id, .. } => {
                        let Some(dir) = self
                            .instances
                            .iter()
                            .find(|i| i.config.id == id)
                            .map(|i| i.dir.clone())
                        else {
                            return Task::none();
                        };
                        if !self.deleting_instances.insert(id.clone()) {
                            return Task::none();
                        }
                        if self
                            .pending_boot_launch
                            .as_ref()
                            .is_some_and(|(pending_id, _)| pending_id == &id)
                        {
                            self.pending_boot_launch = None;
                        }
                        let had_prepare = if let Some(tok) = self.prepare_cancels.get(&id) {
                            tok.cancel();
                            true
                        } else {
                            false
                        };
                        if let Some(flag) = self.user_stopped_flags.get(&id) {
                            flag.store(true, Ordering::SeqCst);
                        }
                        let running_pid = self.running_pids.get(&id).copied();
                        if running_pid.is_some() {
                            self.statuses.insert(id.clone(), InstanceStatus::Stopping);
                        }
                        let was_busy = running_pid.is_some() || had_prepare;

                        return Task::perform(
                            async move {
                                if let Some(pid) = running_pid {
                                    let _ = tokio::task::spawn_blocking(move || {
                                        terminate_process(pid, true)
                                    })
                                    .await;
                                }
                                let mut delete_res = {
                                    let d = dir.clone();
                                    tokio::task::spawn_blocking(move || delete_instance(&d))
                                        .await
                                        .unwrap_or_else(|e| Err(std::io::Error::other(e.to_string())))
                                };
                                if delete_res.is_err() && was_busy {
                                    for _ in 0..10 {
                                        tokio::time::sleep(Duration::from_millis(150)).await;
                                        let d = dir.clone();
                                        delete_res = tokio::task::spawn_blocking(move || {
                                            delete_instance(&d)
                                        })
                                        .await
                                        .unwrap_or_else(|e| {
                                            Err(std::io::Error::other(e.to_string()))
                                        });
                                        if delete_res.is_ok() {
                                            break;
                                        }
                                    }
                                }
                                (id, delete_res.map_err(|e| e.to_string()))
                            },
                            |(id, result)| Message::InstanceDeleted { id, result },
                        );
                    }
                    PendingDelete::ContentFile { path, name } => {
                        let Some(inst_dir) = self
                            .selected_instance()
                            .filter(|inst| path.starts_with(&inst.dir))
                            .map(|inst| inst.dir.clone())
                        else {
                            return Task::none();
                        };
                        let delete_res =
                            if std::fs::symlink_metadata(&path).is_ok_and(|m| m.is_dir()) {
                                std::fs::remove_dir_all(&path)
                            } else {
                                delete_mod_file(&path)
                            };
                        match delete_res {
                            Ok(()) => {
                                if let Some(fname) = path.file_name().and_then(|n| n.to_str()) {
                                    let base = fname.strip_suffix(".disabled").unwrap_or(fname);
                                    let mut reg = ContentRegistry::load(&inst_dir);
                                    let before = reg.entries.len();
                                    reg.entries.retain(|_, entry| {
                                        let entry_base = entry
                                            .filename
                                            .strip_suffix(".disabled")
                                            .unwrap_or(&entry.filename);
                                        entry_base != base
                                    });
                                    if reg.entries.len() != before {
                                        let _ = reg.save(&inst_dir);
                                    }
                                }
                                let msg = self.tr_fmt("toast.file_deleted", &[("name", &name)]);
                                self.show_toast(msg, false);
                                return self.spawn_refresh_selected_instance();
                            }
                            Err(e) => {
                                let msg =
                                    self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                                self.show_toast(msg, true);
                            }
                        }
                    }
                    PendingDelete::Screenshot { path, name } => {
                        if !self
                            .selected_instance()
                            .is_some_and(|inst| path.starts_with(&inst.dir))
                        {
                            return Task::none();
                        }
                        match std::fs::remove_file(&path) {
                            Ok(()) => {
                                let msg = self.tr_fmt("toast.file_deleted", &[("name", &name)]);
                                self.show_toast(msg, false);
                                return self.spawn_refresh_selected_instance();
                            }
                            Err(e) => {
                                let msg =
                                    self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                                self.show_toast(msg, true);
                            }
                        }
                    }
                    PendingDelete::Account { id, .. } => {
                        let secrets = SecretStore::new(self.paths.vault_file());
                        remove_account_secrets(&secrets, &id);
                        self.account_book.accounts.retain(|a| a.id != id);
                        self.avatar_handles.remove(&id);
                        let avatar_tasks: Vec<Task<Message>> = self
                            .sync_refreshed_accounts_from_disk()
                            .into_iter()
                            .map(|acc| self.spawn_avatar_fetch_task(acc))
                            .collect();
                        if self.account_book.active_account_id.as_deref() == Some(id.as_str()) {
                            self.account_book.active_account_id =
                                self.account_book.accounts.first().map(|a| a.id.clone());
                        }
                        let _ = save_accounts(&self.paths, &self.account_book);
                        self.show_toast(self.tr("toast.account_deleted").to_string(), false);
                        if !avatar_tasks.is_empty() {
                            return Task::batch(avatar_tasks);
                        }
                    }
                }
                Task::none()
            }
            Message::InstanceDeleted { id, result } => {
                self.deleting_instances.remove(&id);
                match result {
                    Ok(()) => {
                        self.active_launch_runs.remove(&id);
                        if let Some(tok) = self.prepare_cancels.remove(&id) {
                            tok.cancel();
                        }
                        self.running_pids.remove(&id);
                        self.running_has_nightclient.remove(&id);
                        self.running_started.remove(&id);
                        self.user_stopped_flags.remove(&id);
                        self.statuses.remove(&id);
                        self.logs.remove(&id);
                        self.servers.remove(&id);
                        self.launch_locks.remove(&id);
                        self.instances.retain(|i| i.config.id != id);
                        let selection_changed =
                            self.selected_instance_id.as_deref() == Some(id.as_str());
                        if selection_changed {
                            self.selected_instance_id =
                                self.instances.first().map(|i| i.config.id.clone());
                            self.config.selected_instance_id = self.selected_instance_id.clone();
                            self.reset_browse_state();
                            self.persist_config();
                        }
                        self.sync_options_loader_draft();
                        self.show_toast(self.tr("toast.instance_deleted").to_string(), false);
                        let mut tasks = vec![self.spawn_refresh_selected_instance()];
                        if selection_changed
                            && let Some(inst) = self.selected_instance().cloned()
                            && inst.config.loader != LoaderKind::Vanilla
                        {
                            tasks.push(self.ensure_loader_versions_task(
                                inst.config.loader,
                                inst.config.mc_version,
                            ));
                        }
                        Task::batch(tasks)
                    }
                    Err(e) => {
                        if !self.running_pids.contains_key(&id)
                            && self
                                .prepare_cancels
                                .get(&id)
                                .is_some_and(CancellationToken::is_cancelled)
                        {
                            self.prepare_cancels.remove(&id);
                            self.active_launch_runs.remove(&id);
                            self.user_stopped_flags.remove(&id);
                            if self.instances.iter().any(|i| i.config.id == id) {
                                self.statuses.insert(id, InstanceStatus::Idle);
                            }
                        }
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                        self.show_toast(msg, true);
                        Task::none()
                    }
                }
            }
            Message::ToggleAccountPopover => {
                self.account_popover_open = !self.account_popover_open;
                Task::none()
            }
            Message::CloseAccountPopover => {
                self.account_popover_open = false;
                Task::none()
            }

            Message::CreateFormName(name) => {
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.name = name;
                }
                Task::none()
            }
            Message::CreateFormToggleVersionList => {
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.version_expanded = !f.version_expanded;
                }
                Task::none()
            }
            Message::CreateFormCloseVersionList => {
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.version_expanded = false;
                }
                Task::none()
            }
            Message::CreateFormVersionFilter(q) => {
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.version_filter = q;
                }
                Task::none()
            }
            Message::CreateFormShowSnapshots(show) => {
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.show_snapshots = show;
                }
                Task::none()
            }
            Message::CreateFormMcVersion(mc) => {
                let eligible = self.is_visuals_eligible(LoaderKind::Fabric, &mc);
                let mut fetch_pair = None;
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.mc_version = mc.clone();
                    f.version_expanded = false;
                    f.loader_version = None;
                    if !eligible || f.loader != LoaderKind::Fabric {
                        f.nightclient_enabled = false;
                    }
                    if f.loader != LoaderKind::Vanilla {
                        fetch_pair = Some((f.loader, mc));
                    }
                }
                if let Some((loader, ver)) = fetch_pair {
                    return self.ensure_loader_versions_task(loader, ver);
                }
                Task::none()
            }
            Message::CreateFormLoader(loader) => {
                let mut fetch_pair = None;
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.loader = loader;
                    f.loader_version = None;
                    if loader != LoaderKind::Fabric {
                        f.nightclient_enabled = false;
                    }
                    if loader != LoaderKind::Vanilla {
                        fetch_pair = Some((loader, f.mc_version.clone()));
                    }
                }
                if let Some((l, ver)) = fetch_pair {
                    return self.ensure_loader_versions_task(l, ver);
                }
                Task::none()
            }
            Message::CreateFormLoaderVersionLabel(label) => {
                let auto_label = self.tr("options.loader_auto").to_string();
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.loader_version = if label == auto_label { None } else { Some(label) };
                }
                Task::none()
            }
            Message::CreateFormNightClient(enabled) => {
                let eligible = if let Some(ActiveModal::CreateInstance(f)) = &self.modal {
                    self.is_visuals_eligible(f.loader, &f.mc_version)
                } else {
                    false
                };
                if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                    f.nightclient_enabled = enabled && eligible;
                }
                Task::none()
            }
            Message::SubmitCreateInstance => {
                let Some(ActiveModal::CreateInstance(form)) = self.modal.clone() else {
                    return Task::none();
                };
                if form.version_expanded {
                    if let Some(ActiveModal::CreateInstance(f)) = &mut self.modal {
                        f.version_expanded = false;
                    }
                    return Task::none();
                }
                let name = if form.name.trim().is_empty() {
                    format!("{} {}", form.loader.display_name(), form.mc_version)
                } else {
                    form.name.trim().to_string()
                };
                let loader_version = form.loader_version.or_else(|| {
                    self.loader_versions_cache
                        .get(&(form.loader, form.mc_version.clone()))
                        .and_then(|list| {
                            list.iter()
                                .find(|o| o.recommended)
                                .or_else(|| list.first())
                                .map(|o| o.version.clone())
                        })
                });
                let nightclient_enabled =
                    form.nightclient_enabled && self.is_visuals_eligible(form.loader, &form.mc_version);
                let params = CreateInstanceParams {
                    name,
                    mc_version: form.mc_version,
                    loader: form.loader,
                    loader_version,
                    group: None,
                    nightclient_enabled,
                };
                match create_instance(&self.paths, params) {
                    Ok(mut rec) => {
                        if rec.config.nightclient_enabled {
                            let local_override = std::env::var("NIGHTLAUNCHER_LOCAL_JAR")
                                .ok()
                                .filter(|s| !s.trim().is_empty())
                                .map(PathBuf::from);
                            if let Some(jar_path) = find_cached_jar(
                                &self.paths,
                                &self.night_manifest,
                                self.config.nightclient_channel,
                                &rec.config.mc_version,
                                local_override.as_deref(),
                            ) && let Ok(name) = install_mod_jar(&jar_path, &rec.dir, None)
                            {
                                rec.config.nightclient_managed_jar = Some(name);
                                let _ = save_instance_config(&rec.dir, &rec.config);
                            }
                        }
                        let id = rec.config.id.clone();
                        self.instances.insert(0, rec);
                        self.sort_instances();
                        self.selected_instance_id = Some(id.clone());
                        self.config.selected_instance_id = Some(id);
                        self.modal = None;
                        self.page = Page::Workspace;
                        self.last_non_settings_page = Page::Workspace;
                        self.reset_browse_state();
                        self.persist_config();
                        self.sync_options_loader_draft();
                        self.show_toast(self.tr("toast.instance_created").to_string(), false);
                        return self.spawn_refresh_selected_instance();
                    }
                    Err(e) => {
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                        self.show_toast(msg, true);
                    }
                }
                Task::none()
            }

            Message::LoaderVersionsLoaded {
                loader,
                mc_version,
                result,
            } => {
                self.loader_versions_loading
                    .remove(&(loader, mc_version.clone()));
                if let Ok(list) = result {
                    self.loader_versions_cache.insert((loader, mc_version), list);
                }
                Task::none()
            }

            Message::OptionsDraftLoader(loader) => {
                let mut fetch_pair = None;
                if let Some(inst) = self.selected_instance().cloned() {
                    let next_ver = if loader == inst.config.loader {
                        inst.config.loader_version.clone()
                    } else {
                        None
                    };
                    self.options_loader_draft = Some((inst.config.id.clone(), loader, next_ver));
                    if loader != LoaderKind::Vanilla {
                        fetch_pair = Some((loader, inst.config.mc_version));
                    }
                }
                if let Some((l, ver)) = fetch_pair {
                    return self.ensure_loader_versions_task(l, ver);
                }
                Task::none()
            }
            Message::OptionsDraftLoaderVersionLabel(label) => {
                let auto_label = self.tr("options.loader_auto").to_string();
                if let Some((_, _, ref mut ver)) = self.options_loader_draft {
                    *ver = if label == auto_label { None } else { Some(label) };
                }
                Task::none()
            }
            Message::ApplyOptionsLoader(id) => {
                if let Some((draft_id, loader, ver)) = self.options_loader_draft.clone()
                    && draft_id == id
                    && let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id)
                {
                    let resolved = if loader == LoaderKind::Vanilla {
                        None
                    } else {
                        ver.or_else(|| {
                            self.loader_versions_cache
                                .get(&(loader, inst.config.mc_version.clone()))
                                .and_then(|list| {
                                    list.iter()
                                        .find(|o| o.recommended)
                                        .or_else(|| list.first())
                                        .map(|o| o.version.clone())
                                })
                        })
                    };
                    if loader != LoaderKind::Fabric {
                        inst.config.nightclient_enabled = false;
                        remove_all_nightclient_mods(
                            &inst.dir,
                            inst.config.nightclient_managed_jar.as_deref(),
                        );
                        inst.config.nightclient_managed_jar = None;
                    }
                    if let Err(e) = switch_instance_loader(inst, loader, resolved) {
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                        self.show_toast(msg, true);
                    } else {
                        self.sync_options_loader_draft();
                        self.show_toast(self.tr("toast.loader_updated").to_string(), false);
                        return self.spawn_refresh_selected_instance();
                    }
                }
                Task::none()
            }

            Message::RenameDraftChanged(draft) => {
                if let Some(ActiveModal::RenameInstance {
                    draft: ref mut d, ..
                }) = self.modal
                {
                    *d = draft;
                }
                Task::none()
            }
            Message::SubmitRename => {
                let Some(ActiveModal::RenameInstance { id, draft }) = self.modal.clone() else {
                    return Task::none();
                };
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    match rename_instance(inst, &draft) {
                        Ok(()) => {
                            self.modal = None;
                            self.sort_instances();
                            self.show_toast(self.tr("toast.instance_renamed").to_string(), false);
                        }
                        Err(e) => {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::CloneFormName(name) => {
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.new_name = name;
                }
                Task::none()
            }
            Message::CloneFormToggleVersionList => {
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.version_expanded = !f.version_expanded;
                }
                Task::none()
            }
            Message::CloneFormCloseVersionList => {
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.version_expanded = false;
                }
                Task::none()
            }
            Message::CloneFormVersionFilter(q) => {
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.version_filter = q;
                }
                Task::none()
            }
            Message::CloneFormShowSnapshots(show) => {
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.show_snapshots = show;
                }
                Task::none()
            }
            Message::CloneFormMc(mc) => {
                let mut fetch_pair = None;
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.target_mc = mc.clone();
                    f.version_expanded = false;
                    f.target_loader_version = None;
                    if f.target_loader != LoaderKind::Vanilla {
                        fetch_pair = Some((f.target_loader, mc));
                    }
                }
                if let Some((l, ver)) = fetch_pair {
                    return self.ensure_loader_versions_task(l, ver);
                }
                Task::none()
            }
            Message::CloneFormLoader(loader) => {
                let mut fetch_pair = None;
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.target_loader = loader;
                    f.target_loader_version = None;
                    if loader != LoaderKind::Vanilla {
                        fetch_pair = Some((loader, f.target_mc.clone()));
                    }
                }
                if let Some((l, ver)) = fetch_pair {
                    return self.ensure_loader_versions_task(l, ver);
                }
                Task::none()
            }
            Message::CloneFormLoaderVersionLabel(label) => {
                let auto_label = self.tr("options.loader_auto").to_string();
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.target_loader_version = if label == auto_label { None } else { Some(label) };
                }
                Task::none()
            }
            Message::CloneFormMigrateMods(v) => {
                if let Some(ActiveModal::CloneInstance(f)) = &mut self.modal {
                    f.migrate_mods = v;
                }
                Task::none()
            }
            Message::SubmitCloneInstance => {
                let Some(ActiveModal::CloneInstance(form)) = self.modal.clone() else {
                    return Task::none();
                };
                let Some(source) = self
                    .instances
                    .iter()
                    .find(|i| i.config.id == form.source_id)
                    .cloned()
                else {
                    return Task::none();
                };
                self.modal = None;
                let paths = self.paths.clone();
                let net = self.net.clone();
                let resolved_lv = form.target_loader_version.or_else(|| {
                    self.loader_versions_cache
                        .get(&(form.target_loader, form.target_mc.clone()))
                        .and_then(|list| {
                            list.iter()
                                .find(|o| o.recommended)
                                .or_else(|| list.first())
                                .map(|o| o.version.clone())
                        })
                });
                Task::perform(
                    async move {
                        let copy_verbatim = !form.migrate_mods
                            || (source.config.mc_version == form.target_mc
                                && source.config.loader == form.target_loader);
                        let source_dir = source.dir.clone();
                        let target_mc = form.target_mc.clone();
                        let target_loader = form.target_loader;
                        let migrate_mods = form.migrate_mods;
                        let new_inst = tokio::task::spawn_blocking(move || {
                            let mut inst = clone_instance(
                                &paths,
                                &source,
                                form.new_name,
                                Some(form.target_mc),
                                Some(form.target_loader),
                                copy_verbatim,
                            )
                            .map_err(|e| e.to_string())?;
                            if resolved_lv.is_some() {
                                let _ = switch_instance_loader(
                                    &mut inst,
                                    form.target_loader,
                                    resolved_lv,
                                );
                            }
                            Ok::<InstanceRecord, String>(inst)
                        })
                        .await
                        .map_err(|e| e.to_string())??;
                        if migrate_mods && !copy_verbatim {
                            let cancel = CancellationToken::new();
                            let _ = migrate_mods_to_version(
                                &net,
                                &source_dir,
                                &new_inst.dir,
                                &target_mc,
                                target_loader.id(),
                                &cancel,
                            )
                            .await;
                        }
                        Ok(new_inst)
                    },
                    Message::CloneFinished,
                )
            }
            Message::CloneFinished(res) => {
                match res {
                    Ok(rec) => {
                        let id = rec.config.id.clone();
                        self.instances.insert(0, rec);
                        self.sort_instances();
                        self.selected_instance_id = Some(id.clone());
                        self.config.selected_instance_id = Some(id);
                        self.reset_browse_state();
                        self.persist_config();
                        self.sync_options_loader_draft();
                        self.show_toast(self.tr("toast.instance_created").to_string(), false);
                        return self.spawn_refresh_selected_instance();
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }

            Message::OpenInstanceFolder(id) => {
                self.modal = None;
                if let Some(inst) = self.instances.iter().find(|i| i.config.id == id) {
                    open_detached(inst.dir.as_os_str());
                }
                Task::none()
            }
            Message::OpenInstanceModsFolder(id) => {
                if let Some(inst) = self.instances.iter().find(|i| i.config.id == id) {
                    let mods_dir = inst.dir.join("mods");
                    let _ = std::fs::create_dir_all(&mods_dir);
                    open_detached(mods_dir.as_os_str());
                }
                Task::none()
            }
            Message::ToggleInstanceVisuals(id, enabled) => {
                let eligible = self
                    .instances
                    .iter()
                    .find(|i| i.config.id == id)
                    .is_some_and(|i| self.is_visuals_eligible(i.config.loader, &i.config.mc_version));
                let active = enabled && eligible;
                let local_override = std::env::var("NIGHTLAUNCHER_LOCAL_JAR")
                    .ok()
                    .filter(|s| !s.trim().is_empty())
                    .map(PathBuf::from);
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    inst.config.nightclient_enabled = active;
                    if active {
                        if let Some(jar_path) = find_cached_jar(
                            &self.paths,
                            &self.night_manifest,
                            self.config.nightclient_channel,
                            &inst.config.mc_version,
                            local_override.as_deref(),
                        ) && let Ok(name) = install_mod_jar(
                            &jar_path,
                            &inst.dir,
                            inst.config.nightclient_managed_jar.as_deref(),
                        ) {
                            inst.config.nightclient_managed_jar = Some(name);
                        }
                    } else {
                        remove_all_nightclient_mods(
                            &inst.dir,
                            inst.config.nightclient_managed_jar.as_deref(),
                        );
                        inst.config.nightclient_managed_jar = None;
                    }
                    let _ = save_instance_config(&inst.dir, &inst.config);
                }
                self.spawn_refresh_selected_instance()
            }
            Message::ToggleInstanceSharedProfile(id, shared) => {
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    inst.config.nightclient_shared_profile = shared;
                    let _ = save_instance_config(&inst.dir, &inst.config);
                }
                Task::none()
            }
            Message::ToggleInstanceTurbo(id, turbo) => {
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    inst.config.turbo_mode = turbo;
                    inst.config.turbo_mode_override = Some(turbo);
                    let _ = save_instance_config(&inst.dir, &inst.config);
                }
                Task::none()
            }
            Message::UpgradeInstanceFabric(id, version) => {
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    let _ = switch_instance_loader(inst, LoaderKind::Fabric, Some(version));
                    self.sync_options_loader_draft();
                    self.show_toast(self.tr("toast.loader_updated").to_string(), false);
                }
                Task::none()
            }
            Message::SetInstanceMemory(id, mem) => {
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    inst.config.memory_mb_override = mem;
                    let _ = save_instance_config(&inst.dir, &inst.config);
                }
                Task::none()
            }
            Message::SetInstanceJavaLabel(id, label) => {
                let path = self.resolve_java_label_to_path(&label);
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    inst.config.java_path_override = path;
                    let _ = save_instance_config(&inst.dir, &inst.config);
                }
                Task::none()
            }
            Message::SetInstanceProfile(id, prof) => {
                if let Some(inst) = self.instances.iter_mut().find(|i| i.config.id == id) {
                    inst.config.performance_profile_override = prof;
                    let _ = save_instance_config(&inst.dir, &inst.config);
                }
                Task::none()
            }
            Message::RepairInstance(id) => {
                self.modal = None;
                self.start_launch_or_repair(id, None, true)
            }
            Message::ExportInstanceMrpack(id) => {
                self.modal = None;
                let Some(inst) = self.instances.iter().find(|i| i.config.id == id).cloned() else {
                    return Task::none();
                };
                let default_name = format!("{}.mrpack", inst.config.name);
                Task::perform(
                    async move {
                        let picked = rfd::AsyncFileDialog::new()
                            .add_filter("Modrinth Modpack", &["mrpack"])
                            .set_file_name(default_name)
                            .save_file()
                            .await
                            .map(|f| f.path().to_path_buf());
                        (id, picked)
                    },
                    |(id, path)| Message::ExportMrpackPicked(id, path),
                )
            }
            Message::ExportMrpackPicked(id, dest) => {
                if let Some(dest) = dest
                    && let Some(inst) = self.instances.iter().find(|i| i.config.id == id).cloned()
                {
                    return Task::perform(
                        async move {
                            tokio::task::spawn_blocking(move || {
                                export_mrpack(
                                    &inst.dir,
                                    &inst.config.name,
                                    &inst.config.mc_version,
                                    inst.config.loader.id(),
                                    inst.config.loader_version.as_deref(),
                                    &dest,
                                )
                                .map(|()| dest)
                                .map_err(|e| e.to_string())
                            })
                            .await
                            .unwrap_or_else(|e| Err(e.to_string()))
                        },
                        Message::ExportMrpackFinished,
                    );
                }
                Task::none()
            }
            Message::ExportMrpackFinished(res) => {
                match res {
                    Ok(dest) => {
                        let msg = self.tr_fmt(
                            "toast.mrpack_exported",
                            &[("path", &dest.display().to_string())],
                        );
                        self.show_toast(msg, false);
                    }
                    Err(e) => {
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                        self.show_toast(msg, true);
                    }
                }
                Task::none()
            }
            Message::ImportMrpackPick => Task::perform(
                async move {
                    rfd::AsyncFileDialog::new()
                        .add_filter("Modrinth Modpack", &["mrpack"])
                        .pick_file()
                        .await
                        .map(|f| f.path().to_path_buf())
                },
                Message::ImportMrpackPicked,
            ),
            Message::ImportMrpackPicked(path) => {
                if let Some(path) = path {
                    self.modal = None;
                    return self.spawn_mrpack_import(path);
                }
                Task::none()
            }
            Message::MrpackImported(res) => self.handle_mrpack_imported(res),

            Message::LaunchInstance { id, quick_play } => {
                self.modal = None;
                self.servers_popover_open = false;
                self.start_launch_or_repair(id, quick_play, false)
            }
            Message::CancelPrepare(id) => {
                if let Some(tok) = self.prepare_cancels.remove(&id) {
                    tok.cancel();
                    self.active_launch_runs.remove(&id);
                    if let Some(flag) = self.user_stopped_flags.remove(&id) {
                        flag.store(true, Ordering::SeqCst);
                    }
                    if self.instances.iter().any(|i| i.config.id == id) {
                        self.statuses.insert(id, InstanceStatus::Idle);
                    }
                }
                Task::none()
            }
            Message::StopInstance { id, force } => {
                if let Some(flag) = self.user_stopped_flags.get(&id) {
                    flag.store(true, Ordering::SeqCst);
                }
                if let Some(&pid) = self.running_pids.get(&id) {
                    terminate_process(pid, force);
                    self.statuses.insert(id, InstanceStatus::Stopping);
                }
                Task::none()
            }
            Message::Tick => {
                self.tick_now = Instant::now();
                Task::none()
            }
            Message::DismissCrash(id) => {
                if matches!(self.statuses.get(&id), Some(InstanceStatus::Crashed { .. })) {
                    self.statuses.insert(id, InstanceStatus::Idle);
                }
                Task::none()
            }
            Message::LaunchStreamBatch(events) => {
                let mut should_refresh = false;
                let mut sync_accounts_from_disk = false;
                for tagged in events {
                    let run_id = tagged.run_id;
                    let ev = tagged.event;
                    let ev_instance_id = launch_event_instance_id(&ev);
                    let is_active_run = self.active_launch_runs.get(ev_instance_id) == Some(&run_id)
                        && self.instances.iter().any(|i| i.config.id == ev_instance_id);
                    if !is_active_run {
                        if let LaunchEvent::Started { pid, .. } = ev
                            && pid > 0
                        {
                            drop(tokio::task::spawn_blocking(move || {
                                terminate_process(pid, true);
                            }));
                        }
                        continue;
                    }

                    match ev {
                        LaunchEvent::Progress {
                            instance_id,
                            stage,
                            progress,
                        } => {
                            if self.prepare_cancels.contains_key(&instance_id) {
                                self.statuses.insert(
                                    instance_id,
                                    InstanceStatus::Preparing { stage, progress },
                                );
                            }
                        }
                        LaunchEvent::LogLine { instance_id, line } => {
                            let buf = self.logs.entry(instance_id).or_default();
                            buf.push(line);
                            if buf.len() > 2500 {
                                let drop_n = buf.len() - 2500;
                                buf.drain(0..drop_n);
                            }
                        }
                        LaunchEvent::Started { instance_id, pid } => {
                            sync_accounts_from_disk = true;
                            self.prepare_cancels.remove(&instance_id);
                            self.running_pids.insert(instance_id.clone(), pid);
                            if let Some(inst) = self
                                .instances
                                .iter_mut()
                                .find(|i| i.config.id == instance_id)
                            {
                                if inst.config.nightclient_enabled
                                    && let Some(disk) = read_json_with_backup::<InstanceConfig>(
                                        &inst.dir.join(nl_core::instance::INSTANCE_FILE_NAME),
                                    )
                                    && let Some(jar) = disk.nightclient_managed_jar
                                {
                                    inst.config.nightclient_managed_jar = Some(jar);
                                }
                                let compat = evaluate_compatibility(
                                    &self.night_manifest,
                                    self.config.nightclient_channel,
                                    &inst.config.mc_version,
                                    inst.config.loader.id(),
                                    inst.config.loader_version.as_deref(),
                                );
                                let has_nc = (inst.config.nightclient_enabled
                                    && compat == VisualsCompatibility::Ready)
                                    || has_nightclient_mod(&inst.dir);
                                if has_nc {
                                    self.running_has_nightclient.insert(instance_id.clone());
                                }
                            }
                            let now = Instant::now();
                            self.tick_now = now;
                            self.running_started.insert(instance_id.clone(), now);
                            self.statuses.insert(
                                instance_id,
                                InstanceStatus::Running {
                                    pid,
                                    started_at: chrono::Utc::now(),
                                },
                            );
                        }
                        LaunchEvent::Exited {
                            instance_id,
                            exit_code,
                            playtime_secs,
                            diagnosis,
                        } => {
                            sync_accounts_from_disk = true;
                            self.active_launch_runs.remove(&instance_id);
                            self.prepare_cancels.remove(&instance_id);
                            self.running_pids.remove(&instance_id);
                            self.running_has_nightclient.remove(&instance_id);
                            self.running_started.remove(&instance_id);
                            self.user_stopped_flags.remove(&instance_id);
                            let mut sync_draft = false;
                            if let Some(inst) = self
                                .instances
                                .iter_mut()
                                .find(|i| i.config.id == instance_id)
                            {
                                let disk_cfg = read_json_with_backup::<InstanceConfig>(
                                    &inst.dir.join(nl_core::instance::INSTANCE_FILE_NAME),
                                );
                                inst.config.playtime_secs =
                                    inst.config.playtime_secs.saturating_add(playtime_secs);
                                inst.config.last_played_at = Some(chrono::Utc::now());
                                if let Some(disk) = disk_cfg {
                                    let loader_unset = inst
                                        .config
                                        .loader_version
                                        .as_deref()
                                        .map(str::trim)
                                        .is_none_or(str::is_empty);
                                    if inst.config.loader == disk.loader
                                        && inst.config.loader != LoaderKind::Vanilla
                                        && loader_unset
                                        && disk.loader_version.is_some()
                                    {
                                        inst.config.loader_version = disk.loader_version;
                                        sync_draft = self.selected_instance_id.as_deref()
                                            == Some(instance_id.as_str());
                                    }
                                    if inst.config.nightclient_enabled
                                        && let Some(jar) = disk.nightclient_managed_jar
                                    {
                                        inst.config.nightclient_managed_jar = Some(jar);
                                    }
                                    if disk.playtime_secs > inst.config.playtime_secs {
                                        inst.config.playtime_secs = disk.playtime_secs;
                                    }
                                    if disk.last_played_at > inst.config.last_played_at {
                                        inst.config.last_played_at = disk.last_played_at;
                                    }
                                }
                                let _ = save_instance_config(&inst.dir, &inst.config);
                            }
                            if sync_draft {
                                self.sync_options_loader_draft();
                            }
                            if let Some(diag) = diagnosis {
                                self.statuses.insert(
                                    instance_id.clone(),
                                    InstanceStatus::Crashed {
                                        exit_code,
                                        diagnosis: diag,
                                    },
                                );
                            } else {
                                self.statuses.insert(instance_id.clone(), InstanceStatus::Idle);
                            }
                            if self.selected_instance_id.as_deref() == Some(instance_id.as_str()) {
                                should_refresh = true;
                            }
                        }
                        LaunchEvent::RepairCompleted { instance_id, .. } => {
                            self.active_launch_runs.remove(&instance_id);
                            self.prepare_cancels.remove(&instance_id);
                            self.user_stopped_flags.remove(&instance_id);
                            self.statuses.insert(instance_id, InstanceStatus::Idle);
                            self.show_toast(self.tr("toast.repair_complete").to_string(), false);
                        }
                        LaunchEvent::Failed {
                            instance_id,
                            message,
                        } => {
                            sync_accounts_from_disk = true;
                            self.active_launch_runs.remove(&instance_id);
                            self.prepare_cancels.remove(&instance_id);
                            self.running_pids.remove(&instance_id);
                            self.running_has_nightclient.remove(&instance_id);
                            self.running_started.remove(&instance_id);
                            self.user_stopped_flags.remove(&instance_id);
                            self.statuses.insert(instance_id, InstanceStatus::Idle);
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &message)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                let mut tasks = Vec::new();
                if sync_accounts_from_disk {
                    for acc in self.sync_refreshed_accounts_from_disk() {
                        tasks.push(self.spawn_avatar_fetch_task(acc));
                    }
                }
                if should_refresh {
                    tasks.push(self.spawn_refresh_selected_instance());
                }
                if tasks.is_empty() {
                    Task::none()
                } else {
                    Task::batch(tasks)
                }
            }
            Message::UploadCrashLog(id) => {
                let text = self
                    .logs
                    .get(&id)
                    .map(|l| l.join("\n"))
                    .unwrap_or_default();
                let net = self.net.clone();
                Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        upload_to_mclogs(&net, &text, &cancel)
                            .await
                            .map_err(|e| e.to_string())
                    },
                    Message::CrashLogUploaded,
                )
            }
            Message::CrashLogUploaded(res) => {
                match res {
                    Ok(url) => {
                        copy_text_to_clipboard(&url);
                        let msg = self.tr_fmt("toast.logs_uploaded", &[("url", &url)]);
                        self.show_toast(msg, false);
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::ApplyCrashFix(id, fix) => match fix {
                CrashFixAction::IncreaseMemory { target_mb } => {
                    self.statuses.insert(id.clone(), InstanceStatus::Idle);
                    self.update(Message::SetInstanceMemory(id, Some(target_mb)))
                }
                CrashFixAction::InstallAndUseJava { major } => {
                    self.statuses.insert(id.clone(), InstanceStatus::Idle);
                    self.spawn_install_java(major, Some(id))
                }
                CrashFixAction::RemoveDuplicateNightClient => {
                    if let Some(inst) = self.instances.iter().find(|i| i.config.id == id) {
                        for dup in detect_duplicate_nightclient_jars(&inst.dir) {
                            let _ = std::fs::remove_file(dup);
                        }
                    }
                    self.statuses.insert(id, InstanceStatus::Idle);
                    self.spawn_refresh_selected_instance()
                }
                CrashFixAction::InstallMod { mod_id } => {
                    self.statuses.insert(id, InstanceStatus::Idle);
                    self.update(Message::BrowseInstallProject(mod_id, ContentKind::Mod))
                }
                CrashFixAction::OpenModsFolder => {
                    self.update(Message::OpenInstanceModsFolder(id))
                }
            },

            Message::InstanceDataRefreshed(snap) => {
                if snap.seq != self.refresh_seq
                    || self.selected_instance_id.as_deref() != Some(snap.instance_id.as_str())
                {
                    return Task::none();
                }
                self.loaded_content_instance_id = Some(snap.instance_id.clone());
                self.installed_mods = snap.mods;
                self.installed_packs = snap.packs;
                self.installed_shaders = snap.shaders;
                self.screenshots = snap.screenshots;
                self.installed_registry_ids = snap.registry_ids;
                self.servers.insert(snap.instance_id.clone(), snap.servers);

                if let Some(rec) = self
                    .instances
                    .iter_mut()
                    .find(|i| i.config.id == snap.instance_id)
                {
                    rec.mod_count = self.installed_mods.len();
                    rec.resource_pack_count = self.installed_packs.len();
                    rec.shader_count = self.installed_shaders.len();
                    rec.screenshot_count = self.screenshots.len();
                }
                Task::none()
            }
            Message::DroppedFilesProcessed(summary) => {
                let mut tasks: Vec<Task<Message>> = summary
                    .mrpacks
                    .into_iter()
                    .map(|p| self.spawn_mrpack_import(p))
                    .collect();

                if let Some((th_id, th_name)) = summary.installed_theme {
                    self.installed_themes =
                        list_installed_themes(&self.paths.nightclient_themes_dir());
                    self.config.active_theme_id = th_id;
                    self.refresh_palette();
                    self.persist_config();
                    let msg = self.tr_fmt("toast.theme_imported", &[("name", &th_name)]);
                    self.show_toast(msg, false);
                }

                if let Some(err) = summary.first_error {
                    let msg = self.tr_fmt("toast.error_prefix", &[("err", &err)]);
                    self.show_toast(msg, true);
                } else if summary.added_names.len() == 1 {
                    let msg = self.tr_fmt(
                        "toast.mod_installed",
                        &[("name", &summary.added_names[0])],
                    );
                    self.show_toast(msg, false);
                } else if summary.added_names.len() > 1 {
                    let count = summary.added_names.len().to_string();
                    let msg = self.tr_fmt("toast.files_added", &[("count", &count)]);
                    self.show_toast(msg, false);
                } else if summary.missing_instance {
                    self.show_toast(self.tr("toast.drop_no_instance").to_string(), true);
                } else if summary.unsupported_count > 0 && tasks.is_empty() {
                    self.show_toast(self.tr("toast.drop_unsupported").to_string(), true);
                }

                if !summary.added_names.is_empty() {
                    tasks.push(self.spawn_refresh_selected_instance());
                }
                Task::batch(tasks)
            }
            Message::ContentFilterChanged(q) => {
                self.content_filter = q;
                Task::none()
            }
            Message::ToggleModRowHover(file) => {
                self.hovered_content_file = file;
                Task::none()
            }
            Message::ToggleContentFile(path) => {
                if !self
                    .selected_instance()
                    .is_some_and(|inst| path.starts_with(&inst.dir))
                {
                    return Task::none();
                }
                if let Err(e) = toggle_mod_enabled(&path) {
                    let msg = self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                    self.show_toast(msg, true);
                }
                self.spawn_refresh_selected_instance()
            }
            Message::ImportContentFilePick(id) => Task::perform(
                async move {
                    let files = rfd::AsyncFileDialog::new()
                        .add_filter("Minecraft Content", &["jar", "zip", "mrpack", "nc"])
                        .pick_files()
                        .await
                        .unwrap_or_default()
                        .into_iter()
                        .map(|f| f.path().to_path_buf())
                        .collect();
                    (id, files)
                },
                |(id, files)| Message::ImportContentFilesPicked(id, files),
            ),
            Message::ImportContentFilesPicked(id, files) => {
                if !files.is_empty() {
                    return self.handle_dropped_paths(Some(&id), files);
                }
                Task::none()
            }
            Message::CheckContentUpdates(id) => {
                if self.checking_updates {
                    return Task::none();
                }
                let Some(inst) = self.instances.iter().find(|i| i.config.id == id).cloned() else {
                    return Task::none();
                };
                self.checking_updates = true;
                let net = self.net.clone();
                Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        let candidates = check_mod_updates(
                            &net,
                            &inst.dir,
                            &inst.config.mc_version,
                            inst.config.loader.id(),
                            &cancel,
                        )
                        .await
                        .map_err(|e| e.to_string())?;
                        let mut updated = 0usize;
                        for cand in candidates {
                            if let Ok(installed_files) = install_modrinth_project(
                                &net,
                                &inst.dir,
                                &cand.project_id,
                                ContentKind::Mod,
                                &inst.config.mc_version,
                                inst.config.loader.id(),
                                &cancel,
                            )
                            .await
                            {
                                let old_name = &cand.current_filename;
                                let same_name = installed_files.iter().any(|f| {
                                    if cfg!(any(target_os = "windows", target_os = "macos")) {
                                        f.eq_ignore_ascii_case(old_name)
                                    } else {
                                        f == old_name
                                    }
                                });
                                if !old_name.is_empty()
                                    && !installed_files.is_empty()
                                    && !same_name
                                {
                                    let _ = tokio::fs::remove_file(
                                        inst.dir.join("mods").join(old_name),
                                    )
                                    .await;
                                }
                                updated += 1;
                            }
                        }
                        Ok(updated)
                    },
                    Message::ContentUpdatesFinished,
                )
            }
            Message::ContentUpdatesFinished(res) => {
                self.checking_updates = false;
                match res {
                    Ok(0) => {
                        self.show_toast(self.tr("toast.mods_up_to_date").to_string(), false);
                    }
                    Ok(n) => {
                        let msg = self.tr_fmt("toast.mods_updated", &[("count", &n.to_string())]);
                        self.show_toast(msg, false);
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                self.spawn_refresh_selected_instance()
            }
            Message::InstallFpsPack(id) => {
                if self.installing_fps_pack {
                    return Task::none();
                }
                let Some(inst) = self.instances.iter().find(|i| i.config.id == id).cloned() else {
                    return Task::none();
                };
                self.installing_fps_pack = true;
                let net = self.net.clone();
                Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        let (installed, _skipped) = install_optimization_pack(
                            &net,
                            &inst.dir,
                            &inst.config.mc_version,
                            inst.config.loader.id(),
                            &cancel,
                        )
                        .await;
                        installed
                    },
                    Message::FpsPackFinished,
                )
            }
            Message::FpsPackFinished(files) => {
                self.installing_fps_pack = false;
                let msg = self.tr_fmt(
                    "toast.fps_pack_installed",
                    &[("count", &files.len().to_string())],
                );
                self.show_toast(msg, false);
                self.spawn_refresh_selected_instance()
            }

            Message::SetBrowseModrinth(active) => {
                self.browse_detail_seq = self.browse_detail_seq.wrapping_add(1);
                self.browse_content_active = active;
                self.browse_detail = None;
                self.browse_detail_loading = false;
                self.browse_detail_blocks.clear();
                self.browse_detail_versions.clear();
                self.browse_detail_versions_loading = false;
                self.browse_detail_expanded.clear();
                self.clear_remote_images_if_unused();
                if !active {
                    self.browse_seq = self.browse_seq.wrapping_add(1);
                    self.browse_loading = false;
                    self.content_filter.clear();
                    return self.spawn_refresh_selected_instance();
                } else if self.browse_hits.is_empty() {
                    return self.trigger_modrinth_search();
                }
                Task::none()
            }
            Message::BrowseQueryChanged(q) => {
                self.browse_query = q;
                Task::none()
            }
            Message::BrowseSortChanged(sort) => {
                self.browse_sort = sort;
                self.trigger_modrinth_search()
            }
            Message::BrowseSearchSubmit => self.trigger_modrinth_search(),
            Message::BrowseSearchFinished(seq, res) => {
                if seq != self.browse_seq || !self.browse_content_active {
                    return Task::none();
                }
                self.browse_loading = false;
                match res {
                    Ok(hits) => {
                        let mut icon_tasks = Vec::new();
                        for hit in hits.iter().take(18) {
                            if let Some(ref url) = hit.icon_url
                                && !self.project_icons.contains_key(&hit.project_id)
                            {
                                let net = self.net.clone();
                                let cache_dir = self.paths.icons_cache_dir();
                                let pid = hit.project_id.clone();
                                let icon_url = url.clone();
                                icon_tasks.push(Task::perform(
                                    async move {
                                        let cancel = CancellationToken::new();
                                        let p = fetch_project_icon(
                                            &net, &cache_dir, &pid, &icon_url, &cancel,
                                        )
                                        .await;
                                        (pid, p)
                                    },
                                    |(pid, p)| Message::ProjectIconLoaded(pid, p),
                                ));
                            }
                        }
                        self.browse_hits = hits;
                        return Task::batch(icon_tasks);
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::ProjectIconLoaded(pid, path) => {
                if let Some(p) = path {
                    self.project_icons.insert(pid, p);
                }
                Task::none()
            }
            Message::BrowseOpenProject(pid) => {
                self.browse_detail_seq = self.browse_detail_seq.wrapping_add(1);
                let detail_seq = self.browse_detail_seq;
                self.browse_detail = None;
                self.browse_detail_loading = false;
                self.clear_remote_images_if_unused();
                self.browse_detail_loading = true;
                self.browse_detail_blocks.clear();
                self.browse_detail_versions.clear();
                self.browse_detail_versions_loading = true;
                self.browse_detail_expanded.clear();
                self.browse_detail_gallery_idx = 0;
                self.browse_detail_tab = ModDetailsTab::Description;

                let net_d = self.net.clone();
                let pid_d = pid.clone();
                let detail_task = Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        get_project_details(&net_d, &pid_d, &cancel)
                            .await
                            .map_err(|e| e.to_string())
                    },
                    move |res| Message::BrowseProjectLoaded(detail_seq, res),
                );

                let kind = self.current_content_kind();
                let (mc_ver, loader) = self
                    .selected_instance()
                    .map(|i| {
                        let l = if i.config.loader == LoaderKind::Vanilla {
                            None
                        } else {
                            Some(i.config.loader.id().to_string())
                        };
                        (Some(i.config.mc_version.clone()), l)
                    })
                    .unwrap_or((None, None));
                let net_v = self.net.clone();
                let pid_v = pid.clone();
                let versions_task = Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        let res = fetch_project_versions(
                            &net_v,
                            &pid_v,
                            kind,
                            mc_ver.as_deref(),
                            loader.as_deref(),
                            &cancel,
                        )
                        .await
                        .map_err(|e| e.to_string());
                        (pid_v, res)
                    },
                    move |(p, res)| Message::BrowseVersionsLoaded(detail_seq, p, res),
                );

                Task::batch([detail_task, versions_task])
            }
            Message::BrowseProjectLoaded(seq, res) => {
                if seq != self.browse_detail_seq || !self.browse_content_active {
                    return Task::none();
                }
                self.browse_detail_loading = false;
                match res {
                    Ok(detail) => {
                        let blocks = parse_modrinth_markdown(&detail.body);
                        let mut urls_to_fetch: Vec<String> = Vec::new();
                        if let Some(ref icon_url) = detail.icon_url {
                            urls_to_fetch.push(icon_url.clone());
                        }
                        for g in detail.gallery.iter().take(10) {
                            if !urls_to_fetch.contains(&g.url) {
                                urls_to_fetch.push(g.url.clone());
                            }
                        }
                        for url in extract_image_urls(&blocks) {
                            if !urls_to_fetch.contains(&url) {
                                urls_to_fetch.push(url);
                            }
                        }
                        self.browse_detail_blocks = blocks;
                        self.browse_detail = Some(detail);
                        let tasks = self.queue_remote_image_fetches(urls_to_fetch);
                        return Task::batch(tasks);
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::BrowseVersionsLoaded(seq, pid, res) => {
                if seq != self.browse_detail_seq || !self.browse_content_active {
                    return Task::none();
                }
                self.browse_detail_versions_loading = false;
                if self
                    .browse_detail
                    .as_ref()
                    .is_none_or(|d| d.id == pid || d.slug == pid)
                    && let Ok(versions) = res
                {
                    self.browse_detail_versions = versions;
                }
                Task::none()
            }
            Message::BrowseSelectDetailTab(tab) => {
                self.browse_detail_tab = tab;
                match tab {
                    ModDetailsTab::Gallery => self.queue_browse_detail_gallery_fetches(),
                    ModDetailsTab::Description => {
                        let urls = extract_image_urls(&self.browse_detail_blocks);
                        Task::batch(self.queue_remote_image_fetches(urls))
                    }
                    ModDetailsTab::Versions => Task::none(),
                }
            }
            Message::BrowseSelectGalleryIndex(idx) => {
                self.browse_detail_gallery_idx = idx;
                self.queue_browse_detail_gallery_fetches()
            }
            Message::BrowseToggleMarkdownDetails(id) => {
                if !self.browse_detail_expanded.remove(&id) {
                    self.browse_detail_expanded.insert(id);
                }
                Task::none()
            }
            Message::RemoteImageLoaded(url, loaded) => {
                self.remote_images_inflight.remove(&url);
                let still_needed = self.browse_detail.is_some()
                    || self.browse_detail_loading
                    || matches!(self.modal, Some(ActiveModal::LauncherUpdate));
                if !still_needed {
                    return Task::none();
                }
                if let Some((bytes, width, height)) = loaded {
                    self.insert_remote_image(
                        url,
                        RemoteImage {
                            handle: image::Handle::from_bytes(bytes),
                            width,
                            height,
                        },
                    );
                }
                Task::none()
            }
            Message::BrowseCloseProject => {
                self.browse_detail_seq = self.browse_detail_seq.wrapping_add(1);
                self.browse_detail = None;
                self.browse_detail_loading = false;
                self.browse_detail_blocks.clear();
                self.browse_detail_versions.clear();
                self.browse_detail_versions_loading = false;
                self.browse_detail_expanded.clear();
                self.browse_detail_gallery_idx = 0;
                self.browse_detail_tab = ModDetailsTab::Description;
                self.clear_remote_images_if_unused();
                Task::none()
            }
            Message::BrowseInstallProject(pid, kind) => {
                if self.installing_projects.get(&pid).copied().unwrap_or(false) {
                    return Task::none();
                }
                let Some(inst) = self.selected_instance().cloned() else {
                    return Task::none();
                };
                self.mark_installing_keys(std::slice::from_ref(&pid));
                let net = self.net.clone();
                if kind == ContentKind::Modpack {
                    let cache_dir = self.paths.cache_dir();
                    let paths = self.paths.clone();
                    let pid_clone = pid.clone();
                    let pid_done = pid;
                    return Task::perform(
                        async move {
                            let cancel = CancellationToken::new();
                            let mrpack = download_modpack_mrpack(
                                &net,
                                &cache_dir,
                                &pid_clone,
                                None,
                                &cancel,
                            )
                            .await
                            .map_err(|e| e.to_string())?;
                            let rec =
                                import_mrpack_into_new_instance(&net, &paths, &mrpack, &cancel)
                                    .await;
                            let _ = std::fs::remove_file(&mrpack);
                            rec
                        },
                        move |res| Message::ModpackBrowseInstallFinished(pid_done, res),
                    );
                }

                let pid_out = pid.clone();
                Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        let res = install_modrinth_project(
                            &net,
                            &inst.dir,
                            &pid,
                            kind,
                            &inst.config.mc_version,
                            inst.config.loader.id(),
                            &cancel,
                        )
                        .await
                        .map_err(|e| e.to_string());
                        (vec![pid_out], res)
                    },
                    |(keys, res)| Message::BrowseInstallFinished(keys, res),
                )
            }
            Message::BrowseInstallVersion {
                project_id,
                version,
                kind,
            } => {
                if self
                    .installing_projects
                    .get(&version.id)
                    .copied()
                    .unwrap_or(false)
                {
                    return Task::none();
                }
                let Some(inst) = self.selected_instance().cloned() else {
                    return Task::none();
                };
                let keys = if project_id == version.id {
                    vec![project_id]
                } else {
                    vec![project_id, version.id.clone()]
                };
                self.mark_installing_keys(&keys);
                let net = self.net.clone();
                Task::perform(
                    async move {
                        let cancel = CancellationToken::new();
                        let res = install_modrinth_version(
                            &net,
                            &inst.dir,
                            &version,
                            kind,
                            &inst.config.mc_version,
                            inst.config.loader.id(),
                            &cancel,
                        )
                        .await
                        .map_err(|e| e.to_string());
                        (keys, res)
                    },
                    |(keys, res)| Message::BrowseInstallFinished(keys, res),
                )
            }
            Message::BrowseInstallFinished(keys, res) => {
                self.unmark_installing_keys(&keys);
                match res {
                    Ok(files) => {
                        if let Some(first) = files.first() {
                            let msg = self.tr_fmt("toast.mod_installed", &[("name", first)]);
                            self.show_toast(msg, false);
                        }
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                self.spawn_refresh_selected_instance()
            }
            Message::ModpackBrowseInstallFinished(pid, res) => {
                self.unmark_installing_keys(&[pid]);
                self.handle_mrpack_imported(res)
            }
            Message::MarkdownLinkClicked(url) => {
                open_url_safe(url);
                Task::none()
            }

            Message::RefreshScreenshots => self.spawn_refresh_selected_instance(),
            Message::StepLightboxScreenshot(delta) => {
                if let Some(ActiveModal::ScreenshotLightbox(ref current)) = self.modal
                    && !self.screenshots.is_empty()
                    && let Some(idx) = self.screenshots.iter().position(|s| &s.path == current)
                {
                    let len = self.screenshots.len() as isize;
                    let next = ((idx as isize + delta).rem_euclid(len)) as usize;
                    self.modal = Some(ActiveModal::ScreenshotLightbox(
                        self.screenshots[next].path.clone(),
                    ));
                }
                Task::none()
            }
            Message::CopyScreenshot(path) => Task::perform(
                async move {
                    tokio::task::spawn_blocking(move || copy_image_to_clipboard(&path))
                        .await
                        .unwrap_or_else(|e| Err(e.to_string()))
                },
                Message::CopyScreenshotFinished,
            ),
            Message::CopyScreenshotFinished(res) => {
                match res {
                    Ok(()) => self.show_toast(self.tr("toast.copied").to_string(), false),
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::OpenScreenshotsFolder(id) => {
                if let Some(inst) = self.instances.iter().find(|i| i.config.id == id) {
                    let dir = inst.dir.join("screenshots");
                    let _ = std::fs::create_dir_all(&dir);
                    open_detached(dir.as_os_str());
                }
                Task::none()
            }
            Message::ConsoleFilterChanged(q) => {
                self.console_filter = q;
                Task::none()
            }
            Message::ClearConsole(id) => {
                self.logs.remove(&id);
                Task::none()
            }
            Message::CopyConsole(id) => {
                let text = self
                    .logs
                    .get(&id)
                    .map(|l| l.join("\n"))
                    .unwrap_or_default();
                copy_text_to_clipboard(&text);
                self.show_toast(self.tr("toast.copied").to_string(), false);
                Task::none()
            }

            Message::SelectNcTheme(id) => {
                self.config.active_theme_id = id;
                self.refresh_palette();
                self.persist_config();
                Task::none()
            }
            Message::ToggleSyncUiWithTheme(enabled) => {
                self.config.sync_ui_with_nc_theme = enabled;
                self.refresh_palette();
                self.persist_config();
                Task::none()
            }
            Message::ImportNcThemePick => Task::perform(
                async move {
                    rfd::AsyncFileDialog::new()
                        .add_filter("NightClient Theme", &["nc"])
                        .pick_file()
                        .await
                        .map(|f| f.path().to_path_buf())
                },
                Message::ImportNcThemePicked,
            ),
            Message::ImportNcThemePicked(path) => {
                if let Some(path) = path {
                    match install_nc_theme_file(&path, &self.paths.nightclient_themes_dir()) {
                        Ok(th) => {
                            let name = th.name.clone();
                            self.installed_themes =
                                list_installed_themes(&self.paths.nightclient_themes_dir());
                            self.config.active_theme_id = th.id;
                            self.refresh_palette();
                            self.persist_config();
                            let msg = self.tr_fmt("toast.theme_imported", &[("name", &name)]);
                            self.show_toast(msg, false);
                        }
                        Err(e) => {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::DeepLinkThemeInstalled(res) => {
                match res {
                    Ok(th) => {
                        let name = th.name.clone();
                        self.installed_themes =
                            list_installed_themes(&self.paths.nightclient_themes_dir());
                        self.config.active_theme_id = th.id;
                        self.refresh_palette();
                        self.persist_config();
                        let msg = self.tr_fmt("toast.theme_imported", &[("name", &name)]);
                        self.show_toast(msg, false);
                    }
                    Err(e) => {
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                        self.show_toast(msg, true);
                    }
                }
                Task::none()
            }

            Message::SelectAccount(id) => {
                let avatar_tasks: Vec<Task<Message>> = self
                    .sync_refreshed_accounts_from_disk()
                    .into_iter()
                    .map(|acc| self.spawn_avatar_fetch_task(acc))
                    .collect();
                self.account_book.active_account_id = Some(id);
                let _ = save_accounts(&self.paths, &self.account_book);
                self.account_popover_open = false;
                if avatar_tasks.is_empty() {
                    Task::none()
                } else {
                    Task::batch(avatar_tasks)
                }
            }
            Message::OfflineNameChanged(name) => {
                self.offline_name_input = name;
                Task::none()
            }
            Message::SubmitOfflineAccount => {
                match create_offline_account(&self.offline_name_input) {
                    Ok(acc) => {
                        let name = acc.username.clone();
                        let acc_clone = acc.clone();
                        let extra_avatars = self.upsert_account(acc);
                        self.offline_name_input.clear();
                        self.account_popover_open = false;
                        let msg = self.tr_fmt("toast.account_added", &[("name", &name)]);
                        self.show_toast(msg, false);
                        let mut tasks = vec![self.spawn_avatar_fetch_task(acc_clone)];
                        tasks.extend(
                            extra_avatars
                                .into_iter()
                                .map(|a| self.spawn_avatar_fetch_task(a)),
                        );
                        return Task::batch(tasks);
                    }
                    Err(e) => {
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &e.to_string())]);
                        self.show_toast(msg, true);
                    }
                }
                Task::none()
            }
            Message::StartMicrosoftBrowserLogin => {
                let Some(cid) = resolve_client_id(self.config.ms_client_id.as_deref()) else {
                    self.show_toast(self.tr("toast.ms_client_id_missing").to_string(), true);
                    return Task::none();
                };
                if let Some(prev) = self.ms_login_cancel.take() {
                    prev.cancel();
                }
                self.ms_login_seq = self.ms_login_seq.wrapping_add(1).max(1);
                let seq = self.ms_login_seq;
                self.account_popover_open = false;
                self.ms_login_busy = true;
                self.device_code_prompt = None;
                let cancel = CancellationToken::new();
                self.ms_login_cancel = Some(cancel.clone());
                let net = self.net.clone();
                let secrets = SecretStore::new(self.paths.vault_file());
                Task::perform(
                    async move {
                        run_pkce_browser_login(
                            &net,
                            &secrets,
                            &cid,
                            |url| {
                                open_detached(url);
                            },
                            &cancel,
                        )
                        .await
                        .map_err(|e| e.to_string())
                    },
                    move |res| Message::MicrosoftLoginFinished(seq, res),
                )
            }
            Message::StartMicrosoftDeviceLogin => {
                let Some(cid) = resolve_client_id(self.config.ms_client_id.as_deref()) else {
                    self.show_toast(self.tr("toast.ms_client_id_missing").to_string(), true);
                    return Task::none();
                };
                if let Some(prev) = self.ms_login_cancel.take() {
                    prev.cancel();
                }
                self.ms_login_seq = self.ms_login_seq.wrapping_add(1).max(1);
                let seq = self.ms_login_seq;
                self.account_popover_open = false;
                self.ms_login_busy = true;
                self.device_code_prompt = None;
                let cancel = CancellationToken::new();
                self.ms_login_cancel = Some(cancel.clone());
                let net = self.net.clone();
                Task::perform(
                    async move {
                        start_device_code_login(&net, &cid, &cancel)
                            .await
                            .map_err(|e| e.to_string())
                    },
                    move |res| Message::DeviceCodeReady(seq, res),
                )
            }
            Message::CancelMicrosoftLogin => {
                self.ms_login_seq = self.ms_login_seq.wrapping_add(1);
                if let Some(c) = self.ms_login_cancel.take() {
                    c.cancel();
                }
                self.ms_login_busy = false;
                self.device_code_prompt = None;
                Task::none()
            }
            Message::DeviceCodeReady(seq, res) => {
                if seq != self.ms_login_seq || !self.ms_login_busy {
                    return Task::none();
                }
                match res {
                    Ok(prompt) => {
                        let Some(cancel) = self
                            .ms_login_cancel
                            .clone()
                            .filter(|c| !c.is_cancelled())
                        else {
                            self.ms_login_busy = false;
                            self.device_code_prompt = None;
                            return Task::none();
                        };
                        let Some(cid) = resolve_client_id(self.config.ms_client_id.as_deref())
                        else {
                            self.ms_login_busy = false;
                            self.device_code_prompt = None;
                            self.ms_login_cancel = None;
                            return Task::none();
                        };
                        self.device_code_prompt = Some(prompt.clone());
                        let net = self.net.clone();
                        let secrets = SecretStore::new(self.paths.vault_file());
                        Task::perform(
                            async move {
                                complete_device_code_login(&net, &secrets, &cid, &prompt, &cancel)
                                    .await
                                    .map_err(|e| e.to_string())
                            },
                            move |res| Message::MicrosoftLoginFinished(seq, res),
                        )
                    }
                    Err(e) => {
                        self.ms_login_busy = false;
                        self.device_code_prompt = None;
                        self.ms_login_cancel = None;
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                        Task::none()
                    }
                }
            }
            Message::MicrosoftLoginFinished(seq, res) => {
                if seq != self.ms_login_seq {
                    return Task::none();
                }
                self.ms_login_busy = false;
                self.device_code_prompt = None;
                self.ms_login_cancel = None;
                match res {
                    Ok((acc, backend)) => {
                        self.secret_backend = backend;
                        let name = acc.username.clone();
                        let acc_clone = acc.clone();
                        let extra_avatars = self.upsert_account(acc);
                        let msg = self.tr_fmt("toast.account_added", &[("name", &name)]);
                        self.show_toast(msg, false);
                        let mut tasks = vec![self.spawn_avatar_fetch_task(acc_clone)];
                        tasks.extend(
                            extra_avatars
                                .into_iter()
                                .map(|a| self.spawn_avatar_fetch_task(a)),
                        );
                        return Task::batch(tasks);
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::AvatarLoaded(id, bytes) => {
                if let Some(bytes) = bytes {
                    self.avatar_handles
                        .insert(id, image::Handle::from_bytes(bytes));
                }
                Task::none()
            }

            Message::SelectLocale(meta) => {
                let actual = self.i18n.set_locale(&meta.code);
                self.config.locale = actual;
                self.persist_config();
                Task::none()
            }
            Message::SetThemeMode(mode) => {
                self.config.theme_mode = mode;
                self.refresh_palette();
                self.persist_config();
                blur::apply_window_blur(
                    self.window_size.width as i32,
                    self.window_size.height as i32,
                    self.corner_radius as i32,
                    self.palette.is_dark,
                    Message::BlurApplied,
                )
            }
            Message::SetDefaultMemoryMb(mb) => {
                self.config.default_memory_mb = mb;
                self.persist_config();
                Task::none()
            }
            Message::SetDefaultProfile(prof) => {
                self.config.performance_profile = prof;
                self.persist_config();
                Task::none()
            }
            Message::ToggleDefaultTurbo(turbo) => {
                self.config.default_turbo_mode = turbo;
                self.persist_config();
                Task::none()
            }
            Message::SetDefaultJavaLabel(label) => {
                self.config.default_java_path = self.resolve_java_label_to_path(&label);
                self.persist_config();
                Task::none()
            }
            Message::SetExtraJvmArgs(args) => {
                self.config.extra_jvm_args = args;
                self.persist_config();
                Task::none()
            }
            Message::SetExtraGameArgs(args) => {
                self.config.extra_game_args = args;
                self.persist_config();
                Task::none()
            }
            #[cfg(target_os = "linux")]
            Message::SetGpuPreference(gpu) => {
                self.config.gpu_preference = gpu;
                self.persist_config();
                Task::none()
            }
            #[cfg(target_os = "linux")]
            Message::ToggleGamemode(v) => {
                self.config.use_gamemode = v;
                self.persist_config();
                Task::none()
            }
            #[cfg(target_os = "linux")]
            Message::ToggleMangohud(v) => {
                self.config.use_mangohud = v;
                self.persist_config();
                Task::none()
            }
            Message::ToggleMinimizeOnLaunch(v) => {
                self.config.minimize_on_launch = v;
                self.persist_config();
                Task::none()
            }
            Message::ToggleDiscordRpc(v) => {
                self.config.discord_rpc_enabled = v;
                self.persist_config();
                Task::none()
            }
            Message::ToggleHomeAnimatedBackground(v) => {
                self.config.home_animated_background = v;
                if v {
                    self.home_bg_paused = false;
                }
                self.persist_config();
                Task::none()
            }
            Message::SetNightClientChannel(ch) => {
                if self.config.nightclient_channel == ch {
                    return Task::none();
                }
                if self.config.net.proxy_url != self.applied_proxy_url {
                    self.apply_pending_proxy_url();
                }
                self.config.nightclient_channel = ch;
                self.persist_config();
                self.last_github_fetch = None;
                self.launcher_update = None;
                self.update_changelog_blocks.clear();
                self.update_changelog_expanded.clear();
                self.spawn_github_releases_check(false, true)
            }
            Message::CheckLauncherUpdates(manual) => {
                if self.config.net.proxy_url != self.applied_proxy_url {
                    self.apply_pending_proxy_url();
                }
                self.spawn_github_releases_check(manual, manual)
            }
            Message::GitHubReleasesLoaded {
                seq,
                channel,
                bundle,
                manual,
            } => {
                if seq != self.github_fetch_seq || channel != self.config.nightclient_channel {
                    return Task::none();
                }
                self.checking_launcher_update = false;
                self.github_fetch_cancel = None;
                if bundle.fetched_online {
                    self.last_github_fetch = Some(Instant::now());
                    self.night_manifest = bundle.manifest;
                    self.launcher_update = bundle.launcher_update;
                    self.update_changelog_expanded.clear();
                    self.update_changelog_blocks = match &self.launcher_update {
                        Some(info) if !info.changelog.trim().is_empty() => {
                            parse_modrinth_markdown(&info.changelog)
                        }
                        _ => Vec::new(),
                    };
                } else if self
                    .night_manifest
                    .channels
                    .get(self.config.nightclient_channel.key())
                    .is_none_or(|r| r.jar_url.trim().is_empty())
                {
                    self.night_manifest = bundle.manifest;
                }
                if manual {
                    if !bundle.fetched_online {
                        self.show_toast(self.tr("toast.update_offline").to_string(), true);
                    } else if let Some(ref info) = self.launcher_update {
                        if info.is_update_available {
                            if self.config.dismissed_update_tag.as_deref()
                                == Some(info.tag_name.as_str())
                            {
                                self.config.dismissed_update_tag = None;
                                self.persist_config();
                            }
                            let msg = self.tr_fmt(
                                "toast.update_found",
                                &[("version", &info.latest_version)],
                            );
                            self.show_toast(msg, false);
                            self.modal = Some(ActiveModal::LauncherUpdate);
                        } else {
                            let msg = self.tr_fmt(
                                "toast.update_up_to_date",
                                &[("version", self.launcher_version())],
                            );
                            self.show_toast(msg, false);
                        }
                    } else {
                        let msg = self.tr_fmt(
                            "toast.update_up_to_date",
                            &[("version", self.launcher_version())],
                        );
                        self.show_toast(msg, false);
                    }
                }
                let mut tasks = Vec::new();
                if matches!(self.modal, Some(ActiveModal::LauncherUpdate))
                    && !self.update_changelog_blocks.is_empty()
                {
                    let urls = extract_image_urls(&self.update_changelog_blocks);
                    tasks.extend(self.queue_remote_image_fetches(urls));
                }
                if let Some((id, quick_play)) = self.pending_boot_launch.take() {
                    tasks.push(self.start_launch_or_repair(id, quick_play, false));
                }
                Task::batch(tasks)
            }
            Message::OpenLauncherUpdateModal => {
                self.account_popover_open = false;
                self.launcher_update_error = None;
                self.modal = Some(ActiveModal::LauncherUpdate);
                let mut tasks = Vec::new();
                if !self.update_changelog_blocks.is_empty() {
                    let urls = extract_image_urls(&self.update_changelog_blocks);
                    tasks.extend(self.queue_remote_image_fetches(urls));
                }
                if self.launcher_update.is_none() && !self.checking_launcher_update {
                    tasks.push(self.spawn_github_releases_check(false, false));
                }
                Task::batch(tasks)
            }
            Message::DismissLauncherUpdate(tag) => {
                self.config.dismissed_update_tag = Some(tag);
                self.persist_config();
                if matches!(self.modal, Some(ActiveModal::LauncherUpdate)) {
                    self.modal = None;
                    self.clear_remote_images_if_unused();
                }
                Task::none()
            }
            Message::ToggleChangelogDetails(idx) => {
                if !self.update_changelog_expanded.remove(&idx) {
                    self.update_changelog_expanded.insert(idx);
                }
                Task::none()
            }
            Message::StartLauncherUpdate => {
                if self.installing_launcher_update {
                    return Task::none();
                }
                let Some(info) = self.launcher_update.clone() else {
                    return Task::none();
                };
                self.installing_launcher_update = true;
                self.launcher_update_progress = 0.0;
                self.launcher_update_error = None;
                let cancel = CancellationToken::new();
                self.update_cancel = Some(cancel.clone());
                let net = self.net.clone();
                Task::stream(iced::stream::channel(
                    32,
                    move |mut output: iced::futures::channel::mpsc::Sender<Message>| async move {
                        let mut last_pct: i32 = -1;
                        let res = download_and_apply_launcher_update(
                            &net,
                            &info,
                            &cancel,
                            |done, total| {
                                let frac = if total > 0 {
                                    (done as f32 / total as f32).clamp(0.0, 1.0)
                                } else {
                                    0.0
                                };
                                let pct = (frac * 100.0) as i32;
                                if pct != last_pct {
                                    last_pct = pct;
                                    let _ = output.try_send(Message::LauncherUpdateProgress(frac));
                                }
                            },
                        )
                        .await
                        .map_err(|e| e.to_string());
                        let _ = output.send(Message::LauncherUpdateFinished(res)).await;
                    },
                ))
            }
            Message::LauncherUpdateProgress(frac) => {
                self.launcher_update_progress = frac.clamp(0.0, 1.0);
                Task::none()
            }
            Message::LauncherUpdateFinished(res) => {
                self.installing_launcher_update = false;
                self.update_cancel = None;
                match res {
                    Ok(exe) => match std::process::Command::new(&exe)
                        .arg("--restarted")
                        .spawn()
                    {
                        Ok(_) => std::process::exit(0),
                        Err(spawn_err) => {
                            let err = format!(
                                "Update installed, but failed to restart {}: {spawn_err}",
                                exe.display()
                            );
                            self.launcher_update_error = Some(err.clone());
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &err)]);
                            self.show_toast(msg, true);
                            Task::none()
                        }
                    },
                    Err(err) => {
                        self.launcher_update_error = Some(err.clone());
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &err)]);
                        self.show_toast(msg, true);
                        Task::none()
                    }
                }
            }
            Message::SetProxyUrl(url) => {
                let trimmed = url.trim().to_string();
                let next_proxy = if trimmed.is_empty() {
                    None
                } else {
                    Some(trimmed)
                };
                if self.config.net.proxy_url == next_proxy {
                    return Task::none();
                }
                self.config.net.proxy_url = next_proxy;
                self.proxy_apply_seq = self.proxy_apply_seq.wrapping_add(1).max(1);
                let seq = self.proxy_apply_seq;
                Task::perform(
                    async move {
                        tokio::time::sleep(Duration::from_millis(350)).await;
                        seq
                    },
                    Message::ApplyProxyUrl,
                )
            }
            Message::ApplyProxyUrl(seq) => {
                if seq == self.proxy_apply_seq {
                    self.apply_pending_proxy_url();
                }
                Task::none()
            }
            Message::InstallJavaMajor(major) => self.spawn_install_java(major, None),
            Message::JavaInstalled {
                major,
                assign_instance_id,
                result,
            } => {
                self.installing_java_major = None;
                match result {
                    Ok(rt) => {
                        let rt_path = rt.path.to_string_lossy().to_string();
                        if !self.java_runtimes.iter().any(|r| r.path == rt.path) {
                            self.java_runtimes.push(rt);
                            self.java_runtimes.sort_by_key(|a| std::cmp::Reverse(a.major));
                        }
                        if let Some(inst_id) = assign_instance_id
                            && let Some(inst) =
                                self.instances.iter_mut().find(|i| i.config.id == inst_id)
                        {
                            inst.config.java_path_override = Some(rt_path);
                            let _ = save_instance_config(&inst.dir, &inst.config);
                        }
                        let msg = self.tr_fmt(
                            "toast.java_installed",
                            &[("major", &major.to_string())],
                        );
                        self.show_toast(msg, false);
                    }
                    Err(e) => {
                        if !e.eq_ignore_ascii_case("login cancelled") {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::InstallDesktopShortcut => {
                if let Ok(exe) = std::env::current_exe() {
                    match install_app_shortcut(&exe, APP_ICON_PNG) {
                        Ok(_) => {
                            self.show_toast(self.tr("toast.shortcut_installed").to_string(), false);
                        }
                        Err(e) => {
                            let msg = self.tr_fmt("toast.error_prefix", &[("err", &e)]);
                            self.show_toast(msg, true);
                        }
                    }
                }
                Task::none()
            }
            Message::OpenDataFolder => {
                open_detached(self.paths.root.as_os_str());
                Task::none()
            }
            Message::OpenLocalesFolder => {
                let dir = self.paths.locales_dir();
                let _ = std::fs::create_dir_all(&dir);
                open_detached(dir.as_os_str());
                Task::none()
            }

            Message::JavaScanned(runtimes) => {
                self.java_runtimes = runtimes;
                Task::none()
            }
            Message::MojangVersionsLoaded(res) => {
                self.mojang_loading = false;
                if let Ok(versions) = res {
                    self.mojang_versions = versions;
                }
                Task::none()
            }
            Message::SystemEvent(ev) => match ev {
                Event::Window(window::Event::Resized(size)) => {
                    self.update(Message::WindowResized(size))
                }
                Event::Window(window::Event::Focused) => {
                    if self
                        .last_focus_refresh
                        .is_none_or(|prev| prev.elapsed() >= Duration::from_millis(1500))
                    {
                        self.last_focus_refresh = Some(Instant::now());
                        return self.spawn_refresh_selected_instance();
                    }
                    Task::none()
                }
                Event::Window(window::Event::FileHovered(_)) => {
                    self.dragging_files = true;
                    Task::none()
                }
                Event::Window(window::Event::FilesHoveredLeft) => {
                    self.dragging_files = false;
                    Task::none()
                }
                Event::Window(window::Event::FileDropped(path)) => {
                    self.dragging_files = false;
                    self.handle_dropped_paths(None, vec![path])
                }
                Event::Keyboard(keyboard::Event::KeyPressed {
                    key: keyboard::Key::Named(keyboard::key::Named::ArrowLeft),
                    ..
                }) => {
                    if self.welcome.is_some() {
                        return Task::none();
                    }
                    if matches!(self.modal, Some(ActiveModal::ScreenshotLightbox(_))) {
                        return self.update(Message::StepLightboxScreenshot(-1));
                    }
                    if self.modal.is_none()
                        && !self.account_popover_open
                        && !self.servers_popover_open
                        && self.page == Page::Workspace
                        && self.browse_content_active
                        && self.browse_detail_tab == ModDetailsTab::Gallery
                        && let Some(ref d) = self.browse_detail
                        && d.gallery.len() > 1
                    {
                        let len = d.gallery.len();
                        let next = (self.browse_detail_gallery_idx + len - 1) % len;
                        self.browse_detail_gallery_idx = next;
                        return self.queue_browse_detail_gallery_fetches();
                    }
                    Task::none()
                }
                Event::Keyboard(keyboard::Event::KeyPressed {
                    key: keyboard::Key::Named(keyboard::key::Named::ArrowRight),
                    ..
                }) => {
                    if self.welcome.is_some() {
                        return Task::none();
                    }
                    if matches!(self.modal, Some(ActiveModal::ScreenshotLightbox(_))) {
                        return self.update(Message::StepLightboxScreenshot(1));
                    }
                    if self.modal.is_none()
                        && !self.account_popover_open
                        && !self.servers_popover_open
                        && self.page == Page::Workspace
                        && self.browse_content_active
                        && self.browse_detail_tab == ModDetailsTab::Gallery
                        && let Some(ref d) = self.browse_detail
                        && d.gallery.len() > 1
                    {
                        let len = d.gallery.len();
                        let next = (self.browse_detail_gallery_idx + 1) % len;
                        self.browse_detail_gallery_idx = next;
                        return self.queue_browse_detail_gallery_fetches();
                    }
                    Task::none()
                }
                Event::Keyboard(keyboard::Event::KeyPressed {
                    key: keyboard::Key::Named(keyboard::key::Named::Escape),
                    ..
                }) => {
                    if self.welcome.is_some() {
                        return Task::none();
                    }
                    if self.modal.is_some() {
                        let was_update_modal =
                            matches!(self.modal, Some(ActiveModal::LauncherUpdate));
                        self.modal = None;
                        if was_update_modal {
                            self.clear_remote_images_if_unused();
                        }
                    } else if self.ms_login_busy {
                        return self.update(Message::CancelMicrosoftLogin);
                    } else if self.servers_popover_open {
                        self.servers_popover_open = false;
                    } else if self.account_popover_open {
                        self.account_popover_open = false;
                    } else if self.page == Page::Settings {
                        self.finalize_proxy_url();
                        self.page = self.last_non_settings_page;
                    } else if self.page == Page::Workspace
                        && (self.browse_detail.is_some() || self.browse_detail_loading)
                    {
                        return self.update(Message::BrowseCloseProject);
                    } else if self.page == Page::Workspace && self.browse_content_active {
                        return self.update(Message::SetBrowseModrinth(false));
                    }
                    Task::none()
                }
                _ => Task::none(),
            },
            #[cfg(target_os = "linux")]
            Message::WaylandDnd(ev) => match ev {
                smithay_clipboard::WaylandDndEvent::Hovered => {
                    self.dragging_files = true;
                    Task::none()
                }
                smithay_clipboard::WaylandDndEvent::Left => {
                    self.dragging_files = false;
                    Task::none()
                }
                smithay_clipboard::WaylandDndEvent::Dropped(paths) => {
                    self.dragging_files = false;
                    self.handle_dropped_paths(None, paths)
                }
            },
            Message::CopyText(s) => {
                copy_text_to_clipboard(&s);
                self.show_toast(self.tr("toast.copied").to_string(), false);
                Task::none()
            }
            Message::OpenUrl(url) => {
                open_url_safe(url);
                Task::none()
            }
            Message::DismissToast => {
                self.toast = None;
                Task::none()
            }

            Message::ToggleServersPopover => {
                self.account_popover_open = false;
                self.servers_popover_open = !self.servers_popover_open;
                Task::none()
            }
            Message::CloseServersPopover => {
                self.servers_popover_open = false;
                Task::none()
            }

            Message::OpenMigrationWizard => {
                if self
                    .welcome
                    .as_ref()
                    .is_some_and(|w| matches!(w.step, WelcomeStep::Importing { .. }))
                {
                    return Task::none();
                }
                if self.page == Page::Settings {
                    self.finalize_proxy_url();
                }
                self.account_popover_open = false;
                self.servers_popover_open = false;
                self.modal = None;
                self.welcome_scan_seq = self.welcome_scan_seq.wrapping_add(1).max(1);
                self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1).max(1);
                self.welcome_browse_busy = false;
                let seq = self.welcome_scan_seq;
                let mut st = WelcomeState::intro();
                st.step = WelcomeStep::Scanning;
                self.welcome = Some(st);
                Task::perform(
                    async move {
                        tokio::task::spawn_blocking(discover_external_launchers)
                            .await
                            .unwrap_or_default()
                    },
                    move |detected| Message::WelcomeScanFinished(seq, detected),
                )
            }
            Message::WelcomeBackToIntro => {
                if let Some(ref mut w) = self.welcome
                    && !matches!(w.step, WelcomeStep::Importing { .. })
                {
                    self.welcome_scan_seq = self.welcome_scan_seq.wrapping_add(1);
                    self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1);
                    self.welcome_browse_busy = false;
                    w.step = WelcomeStep::Intro;
                }
                Task::none()
            }
            Message::WelcomeSkip => {
                if self
                    .welcome
                    .as_ref()
                    .is_some_and(|w| matches!(w.step, WelcomeStep::Importing { .. }))
                {
                    return Task::none();
                }
                self.welcome_scan_seq = self.welcome_scan_seq.wrapping_add(1);
                self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1);
                self.welcome_browse_busy = false;
                self.welcome = None;
                if !self.config.onboarding_completed {
                    self.config.onboarding_completed = true;
                    self.persist_config();
                }
                Task::none()
            }
            Message::WelcomeStartScan => {
                let Some(ref mut w) = self.welcome else {
                    return Task::none();
                };
                if !matches!(w.step, WelcomeStep::Intro | WelcomeStep::Pick) {
                    return Task::none();
                }
                self.welcome_scan_seq = self.welcome_scan_seq.wrapping_add(1).max(1);
                self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1);
                self.welcome_browse_busy = false;
                let seq = self.welcome_scan_seq;
                w.step = WelcomeStep::Scanning;
                Task::perform(
                    async move {
                        tokio::task::spawn_blocking(discover_external_launchers)
                            .await
                            .unwrap_or_default()
                    },
                    move |detected| Message::WelcomeScanFinished(seq, detected),
                )
            }
            Message::WelcomeScanFinished(seq, detected) => {
                if seq != self.welcome_scan_seq {
                    return Task::none();
                }
                if let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Scanning)
                {
                    w.detected = detected;
                    w.selected_launcher = if w.detected.is_empty() { None } else { Some(0) };
                    w.selected_profile = w
                        .detected
                        .first()
                        .and_then(|l| if l.profiles.is_empty() { None } else { Some(0) });
                    w.sync_selection_from_current();
                    w.step = WelcomeStep::Pick;
                }
                Task::none()
            }
            Message::WelcomeBrowseFolder => {
                if self.welcome_browse_busy
                    || !self
                        .welcome
                        .as_ref()
                        .is_some_and(|w| matches!(w.step, WelcomeStep::Pick))
                {
                    return Task::none();
                }
                self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1).max(1);
                let seq = self.welcome_browse_seq;
                self.welcome_browse_busy = true;
                Task::perform(
                    async move {
                        rfd::AsyncFileDialog::new()
                            .pick_folder()
                            .await
                            .map(|h| h.path().to_path_buf())
                    },
                    move |path| Message::WelcomeFolderPicked(seq, path),
                )
            }
            Message::WelcomeFolderPicked(seq, path) => {
                if seq != self.welcome_browse_seq {
                    return Task::none();
                }
                if !self
                    .welcome
                    .as_ref()
                    .is_some_and(|w| matches!(w.step, WelcomeStep::Pick))
                {
                    self.welcome_browse_busy = false;
                    return Task::none();
                }
                let Some(path) = path else {
                    self.welcome_browse_busy = false;
                    return Task::none();
                };
                Task::perform(
                    async move {
                        tokio::task::spawn_blocking(move || inspect_custom_folder(&path))
                            .await
                            .ok()
                            .flatten()
                    },
                    move |found| Message::WelcomeFolderInspected(seq, found),
                )
            }
            Message::WelcomeFolderInspected(seq, found) => {
                if seq != self.welcome_browse_seq {
                    return Task::none();
                }
                self.welcome_browse_busy = false;
                if let Some(det) = found
                    && let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Pick)
                {
                    let idx = w.detected.len();
                    w.detected.push(det);
                    w.selected_launcher = Some(idx);
                    w.selected_profile = w
                        .detected
                        .get(idx)
                        .and_then(|l| if l.profiles.is_empty() { None } else { Some(0) });
                    w.sync_selection_from_current();
                }
                Task::none()
            }
            Message::WelcomeSelectLauncher(idx) => {
                if let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Pick)
                    && idx < w.detected.len()
                {
                    w.selected_launcher = Some(idx);
                    w.selected_profile = if w.detected[idx].profiles.is_empty() {
                        None
                    } else {
                        Some(0)
                    };
                    w.sync_selection_from_current();
                }
                Task::none()
            }
            Message::WelcomeSelectProfile(pi) => {
                if let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Pick)
                    && let Some(li) = w.selected_launcher
                    && let Some(launcher) = w.detected.get(li)
                    && pi < launcher.profiles.len()
                {
                    w.selected_profile = Some(pi);
                    w.sync_selection_from_current();
                }
                Task::none()
            }
            Message::WelcomeCustomNameChanged(name) => {
                if let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Pick)
                {
                    w.selection.custom_name = name;
                }
                Task::none()
            }
            Message::WelcomeToggleOption(key) => {
                if let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Pick)
                {
                    match key {
                        "mods" => w.selection.copy_mods = !w.selection.copy_mods,
                        "config" => w.selection.copy_config = !w.selection.copy_config,
                        "resourcepacks" => {
                            w.selection.copy_resourcepacks = !w.selection.copy_resourcepacks;
                        }
                        "shaderpacks" => {
                            w.selection.copy_shaderpacks = !w.selection.copy_shaderpacks;
                        }
                        "options" => w.selection.copy_options_txt = !w.selection.copy_options_txt,
                        "servers" => w.selection.copy_servers_dat = !w.selection.copy_servers_dat,
                        "saves" => w.selection.copy_saves = !w.selection.copy_saves,
                        "screenshots" => {
                            w.selection.copy_screenshots = !w.selection.copy_screenshots;
                        }
                        "nightclient" => {
                            w.selection.enable_nightclient = !w.selection.enable_nightclient;
                        }
                        _ => {}
                    }
                }
                Task::none()
            }
            Message::WelcomeStartImport => {
                let Some((prof, mut sel)) = self
                    .welcome
                    .as_ref()
                    .filter(|w| matches!(w.step, WelcomeStep::Pick))
                    .and_then(|w| {
                        let prof = w
                            .selected_launcher
                            .and_then(|li| w.detected.get(li))
                            .and_then(|l| w.selected_profile.and_then(|pi| l.profiles.get(pi)))
                            .cloned()?;
                        Some((prof, w.selection.clone()))
                    })
                else {
                    return Task::none();
                };
                if !self.is_visuals_eligible(prof.loader, &prof.mc_version) {
                    sel.enable_nightclient = false;
                }
                let display_name = if sel.custom_name.trim().is_empty() {
                    prof.name.clone()
                } else {
                    sel.custom_name.trim().to_string()
                };
                self.welcome_scan_seq = self.welcome_scan_seq.wrapping_add(1);
                self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1);
                self.welcome_browse_busy = false;
                self.welcome_import_seq = self.welcome_import_seq.wrapping_add(1).max(1);
                let seq = self.welcome_import_seq;
                if let Some(ref mut w) = self.welcome {
                    w.step = WelcomeStep::Importing { name: display_name };
                }
                let paths = self.paths.clone();
                Task::perform(
                    async move {
                        tokio::task::spawn_blocking(move || {
                            execute_migration(&paths, &prof, &sel).map_err(|e| e.to_string())
                        })
                        .await
                        .unwrap_or_else(|e| Err(e.to_string()))
                    },
                    move |res| Message::WelcomeImportFinished(seq, res),
                )
            }
            Message::WelcomeImportFinished(seq, res) => {
                if seq != self.welcome_import_seq {
                    return Task::none();
                }
                match res {
                    Ok((rec, report)) => {
                        let id = rec.config.id.clone();
                        self.instances.insert(0, rec);
                        self.sort_instances();
                        self.selected_instance_id = Some(id.clone());
                        self.config.selected_instance_id = Some(id.clone());
                        self.config.onboarding_completed = true;
                        self.reset_browse_state();
                        self.persist_config();
                        self.sync_options_loader_draft();
                        if let Some(ref mut w) = self.welcome {
                            w.last_imported_id = Some(id);
                            w.step = WelcomeStep::Done(report);
                        }
                        self.spawn_refresh_selected_instance()
                    }
                    Err(err) => {
                        if let Some(ref mut w) = self.welcome {
                            w.step = WelcomeStep::Pick;
                        }
                        let msg = self.tr_fmt("toast.error_prefix", &[("err", &err)]);
                        self.show_toast(msg, true);
                        Task::none()
                    }
                }
            }
            Message::WelcomeImportAnother => {
                if let Some(ref mut w) = self.welcome
                    && matches!(w.step, WelcomeStep::Done(_))
                {
                    w.step = WelcomeStep::Pick;
                }
                Task::none()
            }
            Message::WelcomeFinish => {
                if self
                    .welcome
                    .as_ref()
                    .is_some_and(|w| matches!(w.step, WelcomeStep::Importing { .. }))
                {
                    return Task::none();
                }
                self.welcome_scan_seq = self.welcome_scan_seq.wrapping_add(1);
                self.welcome_browse_seq = self.welcome_browse_seq.wrapping_add(1);
                self.welcome_browse_busy = false;
                self.welcome = None;
                self.page = Page::Home;
                self.last_non_settings_page = Page::Home;
                if !self.config.onboarding_completed {
                    self.config.onboarding_completed = true;
                    self.persist_config();
                }
                self.spawn_refresh_selected_instance()
            }
        }
    }

    fn upsert_account(&mut self, acc: Account) -> Vec<Account> {
        let mut refreshed = self.sync_refreshed_accounts_from_disk();
        let id = acc.id.clone();
        refreshed.retain(|a| a.id != id);
        if let Some(existing) = self.account_book.accounts.iter_mut().find(|a| a.id == id) {
            *existing = acc;
        } else {
            self.account_book.accounts.push(acc);
        }
        self.account_book.active_account_id = Some(id);
        let _ = save_accounts(&self.paths, &self.account_book);
        refreshed
    }

    fn sync_refreshed_accounts_from_disk(&mut self) -> Vec<Account> {
        let disk_book = load_accounts(&self.paths);
        merge_refreshed_account_book(&mut self.account_book, &disk_book)
    }

    fn spawn_avatar_fetch_task(&self, acc: Account) -> Task<Message> {
        let net = self.net.clone();
        let skins = self.paths.skins_cache_dir();
        let id = acc.id.clone();
        Task::perform(
            async move {
                let cancel = CancellationToken::new();
                let p = fetch_avatar_png(&net, &skins, &acc, &cancel).await;
                let bytes = match p {
                    Some(path) => tokio::task::spawn_blocking(move || std::fs::read(&path).ok())
                        .await
                        .ok()
                        .flatten(),
                    None => None,
                };
                (id, bytes)
            },
            |(id, bytes)| Message::AvatarLoaded(id, bytes),
        )
    }

    fn start_launch_or_repair(
        &mut self,
        id: String,
        quick_play: Option<String>,
        repair_only: bool,
    ) -> Task<Message> {
        if self.deleting_instances.contains(&id)
            || self.statuses.get(&id).is_some_and(InstanceStatus::is_busy)
            || self.prepare_cancels.contains_key(&id)
            || self.running_pids.contains_key(&id)
        {
            return Task::none();
        }
        let Some(inst) = self.instances.iter().find(|i| i.config.id == id).cloned() else {
            return Task::none();
        };
        if self
            .pending_boot_launch
            .as_ref()
            .is_some_and(|(pending_id, _)| pending_id == &id)
        {
            self.pending_boot_launch = None;
        }
        let Some(acc) = self.active_account().cloned() else {
            self.account_popover_open = true;
            self.show_toast(self.tr("toast.no_account").to_string(), true);
            return Task::none();
        };

        let active_nc_theme_path = self
            .installed_themes
            .iter()
            .find(|t| t.id == self.config.active_theme_id)
            .and_then(|t| t.path.clone());

        self.next_launch_run_id = self.next_launch_run_id.wrapping_add(1).max(1);
        let run_id = self.next_launch_run_id;
        self.active_launch_runs.insert(id.clone(), run_id);

        let cancel = CancellationToken::new();
        self.prepare_cancels.insert(id.clone(), cancel.clone());
        self.statuses.insert(
            id.clone(),
            InstanceStatus::Preparing {
                stage: LaunchStage::CheckingJava,
                progress: 0.0,
            },
        );
        let user_stopped = Arc::new(AtomicBool::new(false));
        self.user_stopped_flags
            .insert(id.clone(), user_stopped.clone());
        self.logs.entry(id.clone()).or_default().clear();

        let launch_lock = self
            .launch_locks
            .entry(id.clone())
            .or_insert_with(|| Arc::new(tokio::sync::Mutex::new(())))
            .clone();

        let paths = self.paths.clone();
        let net = self.net.clone();
        let mut launch_config = self.config.clone();
        launch_config.net.proxy_url = self.applied_proxy_url.clone();
        let mut req = LaunchRequest {
            instance: inst,
            account: acc,
            config: launch_config,
            night_manifest: self.night_manifest.clone(),
            options: LaunchOptions {
                quick_play_server: quick_play,
                active_nc_theme_path,
                repair_files: repair_only,
                repair_only,
            },
        };
        let (inner_tx, mut inner_rx) = mpsc::unbounded_channel::<LaunchEvent>();
        let outer_tx = self.launch_tx.clone();
        let cancel_fwd = cancel.clone();
        let user_stopped_fwd = user_stopped.clone();
        tokio::spawn(async move {
            while let Some(ev) = inner_rx.recv().await {
                if cancel_fwd.is_cancelled() {
                    if let LaunchEvent::Started { pid, .. } = &ev {
                        user_stopped_fwd.store(true, Ordering::SeqCst);
                        if *pid > 0 {
                            let kill_pid = *pid;
                            drop(tokio::task::spawn_blocking(move || {
                                terminate_process(kill_pid, true);
                            }));
                        }
                    }
                    continue;
                }
                if outer_tx
                    .send(TaggedLaunchEvent { run_id, event: ev })
                    .is_err()
                {
                    break;
                }
            }
        });

        let nightclient_enabled = req.instance.config.nightclient_enabled;
        let manifest_stale = self.checking_launcher_update
            || self
                .last_github_fetch
                .is_none_or(|t| t.elapsed() >= Duration::from_secs(60));
        let cur_ver = self.launcher_version();
        tokio::spawn(async move {
            let _run_guard = tokio::select! {
                _ = cancel.cancelled() => return,
                guard = launch_lock.lock_owned() => guard,
            };
            if cancel.is_cancelled() {
                return;
            }
            let needs_manifest = !req.options.repair_only
                && req.instance.config.nightclient_enabled
                && (manifest_stale
                    || req
                        .night_manifest
                        .channels
                        .get(req.config.nightclient_channel.key())
                        .is_none_or(|r| r.jar_url.trim().is_empty()));
            if needs_manifest {
                let bundle = fetch_github_releases_bundle(
                    &net,
                    &paths,
                    req.config.nightclient_channel,
                    cur_ver,
                    &cancel,
                )
                .await;
                if cancel.is_cancelled() {
                    return;
                }
                if bundle.fetched_online
                    || req
                        .night_manifest
                        .channels
                        .get(req.config.nightclient_channel.key())
                        .is_none_or(|r| r.jar_url.trim().is_empty())
                {
                    req.night_manifest = bundle.manifest;
                }
            }
            prepare_and_launch_instance(paths, net, req, cancel, user_stopped, inner_tx).await;
        });

        let mut tasks = Vec::new();
        if !repair_only && nightclient_enabled && manifest_stale {
            tasks.push(self.spawn_github_releases_check(false, false));
        }
        if !repair_only && self.config.minimize_on_launch {
            tasks.push(window::latest().and_then(|wid| window::minimize(wid, true)));
        }
        Task::batch(tasks)
    }

    fn trigger_modrinth_search(&mut self) -> Task<Message> {
        self.browse_seq = self.browse_seq.wrapping_add(1);
        let seq = self.browse_seq;
        self.browse_loading = true;
        let kind = self.current_content_kind();
        let query_text = self.browse_query.clone();
        let sort = self.browse_sort;
        let (mc_ver, loader) = self
            .selected_instance()
            .map(|i| {
                let l = if i.config.loader == LoaderKind::Vanilla {
                    None
                } else {
                    Some(i.config.loader.id().to_string())
                };
                (Some(i.config.mc_version.clone()), l)
            })
            .unwrap_or((None, None));
        let net = self.net.clone();
        Task::perform(
            async move {
                let cancel = CancellationToken::new();
                search_modrinth(
                    &net,
                    &ModrinthSearchQuery {
                        query: query_text,
                        kind,
                        mc_version: mc_ver,
                        loader,
                        sort,
                        limit: 24,
                        offset: 0,
                    },
                    &cancel,
                )
                .await
                .map_err(|e| e.to_string())
            },
            move |res| Message::BrowseSearchFinished(seq, res),
        )
    }

    fn handle_dropped_paths(
        &mut self,
        explicit_instance_id: Option<&str>,
        files: Vec<PathBuf>,
    ) -> Task<Message> {
        if files.is_empty() {
            return Task::none();
        }
        let target_inst_dir = match explicit_instance_id {
            Some(id) => self
                .instances
                .iter()
                .find(|i| i.config.id == id && !self.deleting_instances.contains(&i.config.id))
                .map(|i| i.dir.clone()),
            None => self
                .selected_instance()
                .filter(|i| !self.deleting_instances.contains(&i.config.id))
                .map(|i| i.dir.clone()),
        };
        let themes_dir = self.paths.nightclient_themes_dir();

        Task::perform(
            async move {
                tokio::task::spawn_blocking(move || {
                    process_dropped_files(target_inst_dir.as_deref(), &themes_dir, files)
                })
                .await
                .unwrap_or_default()
            },
            Message::DroppedFilesProcessed,
        )
    }

    fn spawn_mrpack_import(&self, mrpack_path: PathBuf) -> Task<Message> {
        let net = self.net.clone();
        let paths = self.paths.clone();
        Task::perform(
            async move {
                let cancel = CancellationToken::new();
                import_mrpack_into_new_instance(&net, &paths, &mrpack_path, &cancel).await
            },
            Message::MrpackImported,
        )
    }

    fn queue_browse_detail_gallery_fetches(&mut self) -> Task<Message> {
        let Some(ref detail) = self.browse_detail else {
            return Task::none();
        };
        if detail.gallery.is_empty() {
            return Task::none();
        }
        let total = detail.gallery.len();
        let start = self.browse_detail_gallery_idx.min(total - 1);
        let count = total.min(10);
        let urls: Vec<String> = (0..count)
            .map(|offset| detail.gallery[(start + offset) % total].url.clone())
            .collect();
        Task::batch(self.queue_remote_image_fetches(urls))
    }

    fn queue_remote_image_fetches(&mut self, urls: Vec<String>) -> Vec<Task<Message>> {
        let mut tasks = Vec::new();
        for url in urls {
            let trimmed = url.trim();
            if !(trimmed.starts_with("https://") || trimmed.starts_with("http://")) {
                continue;
            }
            let lower = trimmed.to_ascii_lowercase();
            if lower.ends_with(".svg")
                || lower.contains(".svg?")
                || lower.ends_with(".gif")
                || lower.contains(".gif?")
            {
                continue;
            }
            if self.remote_images.contains_key(&url) {
                if let Some(pos) = self.remote_images_order.iter().position(|u| u == &url) {
                    self.remote_images_order.remove(pos);
                }
                self.remote_images_order.push_back(url);
                continue;
            }
            if tasks.len() >= 24 {
                continue;
            }
            if !self.remote_images_inflight.insert(url.clone()) {
                continue;
            }
            let net = self.net.clone();
            let cache_dir = self.paths.thumbnails_cache_dir();
            let u = url.clone();
            tasks.push(Task::perform(
                async move {
                    let cancel = CancellationToken::new();
                    let path = fetch_remote_image(&net, &cache_dir, &u, 960, &cancel).await;
                    let loaded = match path {
                        Some(p) => tokio::task::spawn_blocking(move || {
                            let bytes = std::fs::read(&p).ok()?;
                            let (w, h) = ::image::ImageReader::new(std::io::Cursor::new(&bytes))
                                .with_guessed_format()
                                .ok()
                                .and_then(|r| r.into_dimensions().ok())
                                .unwrap_or((0, 0));
                            Some((bytes, w, h))
                        })
                        .await
                        .ok()
                        .flatten(),
                        None => None,
                    };
                    (u, loaded)
                },
                |(u, loaded)| Message::RemoteImageLoaded(u, loaded),
            ));
        }
        tasks
    }

    pub fn installed_project_ids(&self) -> BTreeSet<String> {
        let mut ids: BTreeSet<String> = self
            .installed_mods
            .iter()
            .chain(self.installed_packs.iter())
            .chain(self.installed_shaders.iter())
            .filter(|f| !f.mod_id.is_empty())
            .map(|f| f.mod_id.clone())
            .collect();
        ids.extend(self.installed_registry_ids.iter().cloned());
        ids
    }
}

fn process_dropped_files(
    target_inst_dir: Option<&Path>,
    themes_dir: &Path,
    files: Vec<PathBuf>,
) -> DroppedFilesSummary {
    let mut summary = DroppedFilesSummary::default();

    for path in files {
        match classify_dropped_file(&path) {
            DroppedFileAction::ImportMrpack => summary.mrpacks.push(path),
            DroppedFileAction::InstallNightTheme => match install_nc_theme_file(&path, themes_dir) {
                Ok(th) => {
                    summary.installed_theme = Some((th.id, th.name));
                }
                Err(e) => {
                    if summary.first_error.is_none() {
                        summary.first_error = Some(e);
                    }
                }
            },
            DroppedFileAction::InstallMod => {
                install_dropped_into_subdir(target_inst_dir, "mods", &path, &mut summary);
            }
            DroppedFileAction::InstallResourcePack => {
                install_dropped_into_subdir(target_inst_dir, "resourcepacks", &path, &mut summary);
            }
            DroppedFileAction::InstallShaderPack => {
                install_dropped_into_subdir(target_inst_dir, "shaderpacks", &path, &mut summary);
            }
            DroppedFileAction::Unsupported => {
                summary.unsupported_count += 1;
            }
        }
    }

    summary
}

fn install_dropped_into_subdir(
    target_inst_dir: Option<&Path>,
    subdir: &str,
    src: &Path,
    summary: &mut DroppedFilesSummary,
) {
    let Some(inst_dir) = target_inst_dir else {
        summary.missing_instance = true;
        return;
    };
    let Some(fname) = src.file_name() else {
        return;
    };
    let dir = inst_dir.join(subdir);
    if let Err(e) = std::fs::create_dir_all(&dir) {
        if summary.first_error.is_none() {
            summary.first_error = Some(e.to_string());
        }
        return;
    }
    let dst = dir.join(fname);

    if let (Ok(cs), Ok(cd)) = (std::fs::canonicalize(src), std::fs::canonicalize(&dst))
        && cs == cd
    {
        summary.added_names.push(fname.to_string_lossy().to_string());
        return;
    }

    let copy_res = if src.is_dir() {
        copy_dir_all(src, &dst)
    } else {
        std::fs::copy(src, &dst).map(|_| ())
    };

    match copy_res {
        Ok(()) => summary.added_names.push(fname.to_string_lossy().to_string()),
        Err(e) => {
            if summary.first_error.is_none() {
                summary.first_error = Some(e.to_string());
            }
        }
    }
}

fn copy_dir_all(src: &Path, dst: &Path) -> std::io::Result<()> {
    std::fs::create_dir_all(dst)?;
    for entry in std::fs::read_dir(src)? {
        let entry = entry?;
        let ty = entry.file_type()?;
        let target = dst.join(entry.file_name());
        if ty.is_dir() {
            copy_dir_all(&entry.path(), &target)?;
        } else if ty.is_file() {
            std::fs::copy(entry.path(), target)?;
        }
    }
    Ok(())
}

async fn import_mrpack_into_new_instance(
    net: &NetClient,
    paths: &LauncherPaths,
    mrpack_path: &Path,
    cancel: &CancellationToken,
) -> Result<InstanceRecord, String> {
    let fallback_name = mrpack_path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Imported Pack")
        .to_string();
    let mut rec = create_instance(
        paths,
        CreateInstanceParams {
            name: fallback_name,
            mc_version: "1.21.4".into(),
            loader: LoaderKind::Fabric,
            loader_version: None,
            group: None,
            nightclient_enabled: false,
        },
    )
    .map_err(|e| e.to_string())?;
    let summary = match import_mrpack(net, mrpack_path, &rec.dir, cancel, |_| {}).await {
        Ok(s) => s,
        Err(e) => {
            let _ = delete_instance(&rec.dir);
            return Err(e.to_string());
        }
    };
    rec.config.name = summary.name;
    rec.config.mc_version = summary.mc_version;
    rec.config.loader = LoaderKind::from_id(&summary.loader);
    rec.config.loader_version = summary.loader_version;
    if let Err(e) = save_instance_config(&rec.dir, &rec.config) {
        let _ = delete_instance(&rec.dir);
        return Err(e.to_string());
    }
    Ok(rec)
}

fn scan_simple_pack_dir(dir: &Path) -> Vec<InstalledMod> {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for entry in entries.flatten() {
        let path = entry.path();
        let is_dir = path.is_dir();
        let is_file = !is_dir && path.is_file();
        if !is_dir && !is_file {
            continue;
        }
        let filename = entry.file_name().to_string_lossy().to_string();
        if filename.starts_with('.') {
            continue;
        }
        let enabled = !filename.ends_with(".disabled");
        let clean = filename.strip_suffix(".disabled").unwrap_or(&filename);
        if clean.is_empty() {
            continue;
        }
        let name = if is_dir {
            clean.to_string()
        } else {
            if !clean.to_ascii_lowercase().ends_with(".zip") {
                continue;
            }
            clean[..clean.len() - 4].to_string()
        };
        let file_size = if is_file {
            entry.metadata().map(|m| m.len()).unwrap_or(0)
        } else {
            0
        };
        out.push(InstalledMod {
            mod_id: String::new(),
            name,
            version: String::new(),
            description: String::new(),
            authors: String::new(),
            filename,
            path,
            enabled,
            file_size,
            icon_path: None,
        });
    }
    out.sort_by_key(|a| a.name.to_lowercase());
    out
}

fn open_url_safe(url: String) {
    let trimmed = url.trim();
    if trimmed.starts_with("https://") || trimmed.starts_with("http://") {
        open_detached(trimmed.to_string());
    }
}

fn open_detached(target: impl Into<std::ffi::OsString>) {
    let owned = target.into();
    let _ = std::thread::Builder::new()
        .name("open-detached".to_string())
        .spawn(move || {
            let _ = open::that_detached(owned);
        });
}

fn filter_system_event(
    ev: Event,
    status: iced::event::Status,
    _window: window::Id,
) -> Option<Message> {
    match ev {
        Event::Window(
            window::Event::Resized(_)
            | window::Event::Focused
            | window::Event::FileHovered(_)
            | window::Event::FilesHoveredLeft
            | window::Event::FileDropped(_),
        ) => Some(Message::SystemEvent(ev)),
        Event::Keyboard(keyboard::Event::KeyPressed {
            key:
                keyboard::Key::Named(
                    keyboard::key::Named::Escape
                    | keyboard::key::Named::ArrowLeft
                    | keyboard::key::Named::ArrowRight,
                ),
            ..
        }) if status == iced::event::Status::Ignored => Some(Message::SystemEvent(ev)),
        _ => None,
    }
}

fn copy_text_to_clipboard(text: &str) {
    let owned = text.to_string();
    let _ = std::thread::Builder::new()
        .name("clipboard-copy".to_string())
        .spawn(move || {
            copy_text_to_clipboard_blocking(&owned);
        });
}

fn copy_text_to_clipboard_blocking(text: &str) {
    #[cfg(target_os = "linux")]
    {
        use std::io::Write;
        use std::process::{Command, Stdio};
        let try_cmd = |prog: &str, args: &[&str]| -> bool {
            let Ok(mut child) = Command::new(prog)
                .args(args)
                .stdin(Stdio::piped())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .spawn()
            else {
                return false;
            };
            let write_ok = child
                .stdin
                .take()
                .is_some_and(|mut stdin| stdin.write_all(text.as_bytes()).is_ok());
            if !write_ok {
                let _ = child.kill();
                let _ = child.wait();
                return false;
            }
            let deadline = Instant::now() + Duration::from_secs(2);
            loop {
                match child.try_wait() {
                    Ok(Some(status)) => return status.success(),
                    Ok(None) => {
                        if Instant::now() >= deadline {
                            return true;
                        }
                        std::thread::sleep(Duration::from_millis(15));
                    }
                    Err(_) => return false,
                }
            }
        };
        let has_wayland = std::env::var_os("WAYLAND_DISPLAY")
            .is_some_and(|v| !v.is_empty() && v.to_str().is_none_or(|s| !s.trim().is_empty()));
        if has_wayland && try_cmd("wl-copy", &[]) {
            return;
        }
        if !try_cmd("xclip", &["-selection", "clipboard"]) {
            let _ = try_cmd("xsel", &["--clipboard", "--input"]);
        }
    }
    #[cfg(target_os = "macos")]
    {
        use std::io::Write;
        use std::process::{Command, Stdio};
        if let Ok(mut child) = Command::new("pbcopy")
            .stdin(Stdio::piped())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn()
        {
            if let Some(mut stdin) = child.stdin.take() {
                let _ = stdin.write_all(text.as_bytes());
            }
            let _ = child.wait();
        }
    }
    #[cfg(target_os = "windows")]
    {
        set_windows_clipboard_unicode(text);
    }
}

#[cfg(target_os = "windows")]
fn set_windows_clipboard_unicode(text: &str) {
    use core::ffi::c_void;
    const CF_UNICODETEXT: u32 = 13;
    const GMEM_MOVEABLE: u32 = 0x0002;
    #[link(name = "user32")]
    unsafe extern "system" {
        fn OpenClipboard(hwnd: *mut c_void) -> i32;
        fn EmptyClipboard() -> i32;
        fn SetClipboardData(format: u32, mem: *mut c_void) -> *mut c_void;
        fn CloseClipboard() -> i32;
    }
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn GlobalAlloc(flags: u32, bytes: usize) -> *mut c_void;
        fn GlobalLock(mem: *mut c_void) -> *mut c_void;
        fn GlobalUnlock(mem: *mut c_void) -> i32;
        fn GlobalFree(mem: *mut c_void) -> *mut c_void;
    }
    let wide: Vec<u16> = text.encode_utf16().chain(std::iter::once(0)).collect();
    let bytes = wide.len().saturating_mul(2);
    unsafe {
        let mut opened = false;
        for _ in 0..5 {
            if OpenClipboard(std::ptr::null_mut()) != 0 {
                opened = true;
                break;
            }
            std::thread::sleep(Duration::from_millis(15));
        }
        if !opened {
            return;
        }
        if EmptyClipboard() == 0 {
            CloseClipboard();
            return;
        }
        let hmem = GlobalAlloc(GMEM_MOVEABLE, bytes);
        if hmem.is_null() {
            CloseClipboard();
            return;
        }
        let ptr = GlobalLock(hmem) as *mut u16;
        if ptr.is_null() {
            GlobalFree(hmem);
            CloseClipboard();
            return;
        }
        std::ptr::copy_nonoverlapping(wide.as_ptr(), ptr, wide.len());
        GlobalUnlock(hmem);
        if SetClipboardData(CF_UNICODETEXT, hmem).is_null() {
            GlobalFree(hmem);
        }
        CloseClipboard();
    }
}

const MAX_REMOTE_IMAGES_CACHED: usize = 32;
const MAX_DEEP_LINK_THEME_BYTES: usize = 2 * 1024 * 1024;

async fn install_theme_from_deep_link(
    net: NetClient,
    paths: LauncherPaths,
    payload: String,
) -> Result<InstalledNcTheme, String> {
    let trimmed = payload.trim();
    if trimmed.is_empty() {
        return Err("Empty theme link".to_string());
    }
    let target = if trimmed.starts_with("https://") || trimmed.starts_with("http://") {
        trimmed.to_string()
    } else {
        percent_decode(trimmed)
    };

    let themes_dir = paths.nightclient_themes_dir();
    if target.starts_with("https://") || target.starts_with("http://") {
        let cancel = CancellationToken::new();
        let bytes = net
            .fetch_bytes(&target, &cancel)
            .await
            .map_err(|e| e.to_string())?;
        if bytes.is_empty() {
            return Err("Downloaded theme file is empty".to_string());
        }
        if bytes.len() > MAX_DEEP_LINK_THEME_BYTES {
            return Err("Theme file exceeds 2 MiB size limit".to_string());
        }
        let content =
            String::from_utf8(bytes).map_err(|_| "Theme file is not valid UTF-8".to_string())?;
        validate_nc_theme_source(&content)?;
        let filename = theme_filename_from_url(&target, &content);
        let stage_dir = paths
            .cache_dir()
            .join(format!("theme-import-{}", uuid::Uuid::new_v4().simple()));
        tokio::task::spawn_blocking(move || {
            std::fs::create_dir_all(&stage_dir).map_err(|e| e.to_string())?;
            let staged_path = stage_dir.join(&filename);
            let res = std::fs::write(&staged_path, content.as_bytes())
                .map_err(|e| e.to_string())
                .and_then(|()| install_nc_theme_file(&staged_path, &themes_dir));
            let _ = std::fs::remove_dir_all(&stage_dir);
            res
        })
        .await
        .map_err(|e| e.to_string())?
    } else {
        let local_str = strip_file_uri_prefix(&target).unwrap_or(&target);
        let local_path = PathBuf::from(local_str);
        tokio::task::spawn_blocking(move || {
            if !local_path.is_file() {
                return Err("Theme file does not exist".to_string());
            }
            let is_nc = local_path
                .extension()
                .and_then(|e| e.to_str())
                .is_some_and(|e| e.eq_ignore_ascii_case("nc"));
            if !is_nc {
                return Err("Theme file must have a .nc extension".to_string());
            }
            let meta = std::fs::metadata(&local_path).map_err(|e| e.to_string())?;
            if meta.len() > MAX_DEEP_LINK_THEME_BYTES as u64 {
                return Err("Theme file exceeds 2 MiB size limit".to_string());
            }
            let content = std::fs::read_to_string(&local_path).map_err(|e| e.to_string())?;
            validate_nc_theme_source(&content)?;
            install_nc_theme_file(&local_path, &themes_dir)
        })
        .await
        .map_err(|e| e.to_string())?
    }
}

fn validate_nc_theme_source(content: &str) -> Result<(), String> {
    let has_defaults = content.lines().any(|raw_line| {
        let line = raw_line.split("//").next().unwrap_or("").trim();
        line.starts_with("defaults") && line.contains('{')
    });
    if !has_defaults {
        return Err("Invalid NightClient theme file: missing defaults block".to_string());
    }
    Ok(())
}

fn theme_filename_from_url(url: &str, content: &str) -> String {
    let without_query = url.split(['?', '#']).next().unwrap_or("");
    let path_only = without_query
        .strip_prefix("https://")
        .or_else(|| without_query.strip_prefix("http://"))
        .and_then(|after_scheme| after_scheme.split_once('/').map(|(_, p)| p))
        .unwrap_or("");
    let raw_seg = path_only
        .rsplit('/')
        .next()
        .map(percent_decode)
        .unwrap_or_default();
    let mut base = sanitize_filename(&raw_seg);
    if base.is_empty() || base == "instance" {
        let parsed_name = parse_nc_tokens(content).theme_name;
        let sanitized_name = sanitize_filename(&parsed_name);
        base = if sanitized_name.is_empty() || sanitized_name == "instance" {
            "imported-theme".to_string()
        } else {
            sanitized_name
        };
    }
    if let Some((stem, _)) = base
        .rsplit_once('.')
        .filter(|(s, ext)| !s.is_empty() && ext.eq_ignore_ascii_case("nc"))
    {
        format!("{stem}.nc")
    } else {
        format!("{base}.nc")
    }
}

fn strip_file_uri_prefix(raw: &str) -> Option<&str> {
    let rest = raw
        .strip_prefix("file://localhost")
        .or_else(|| raw.strip_prefix("file://"))?;
    let bytes = rest.as_bytes();
    if bytes.len() >= 3
        && bytes[0] == b'/'
        && bytes[1].is_ascii_alphabetic()
        && bytes[2] == b':'
    {
        Some(&rest[1..])
    } else {
        Some(rest)
    }
}

fn percent_decode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%'
            && i + 2 < bytes.len()
            && let (Some(hi), Some(lo)) = (hex_nibble(bytes[i + 1]), hex_nibble(bytes[i + 2]))
        {
            out.push((hi << 4) | lo);
            i += 3;
        } else {
            out.push(bytes[i]);
            i += 1;
        }
    }
    String::from_utf8(out).unwrap_or_else(|_| input.to_string())
}

fn hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn merge_refreshed_account_book(
    local_book: &mut AccountBook,
    disk_book: &AccountBook,
) -> Vec<Account> {
    let mut avatar_refresh = Vec::new();
    for local in &mut local_book.accounts {
        let Some(disk) = disk_book
            .accounts
            .iter()
            .find(|a| a.id == local.id && a.kind == local.kind)
        else {
            continue;
        };
        let fresher_token = disk.token_expires_at > local.token_expires_at;
        let fresher_used = disk.last_used_at > local.last_used_at;
        let not_older_token = disk.token_expires_at >= local.token_expires_at;
        if fresher_token || (fresher_used && not_older_token) {
            let skin_changed = disk.skin_url != local.skin_url
                || (disk.skin_url.is_none() && disk.username != local.username);
            local.username.clone_from(&disk.username);
            local.skin_url.clone_from(&disk.skin_url);
            if fresher_token {
                local.token_expires_at = disk.token_expires_at;
            }
            if fresher_used {
                local.last_used_at = disk.last_used_at;
            }
            if skin_changed {
                avatar_refresh.push(local.clone());
            }
        }
    }
    avatar_refresh
}

fn launch_event_instance_id(ev: &LaunchEvent) -> &str {
    match ev {
        LaunchEvent::Progress { instance_id, .. }
        | LaunchEvent::LogLine { instance_id, .. }
        | LaunchEvent::RepairCompleted { instance_id, .. }
        | LaunchEvent::Started { instance_id, .. }
        | LaunchEvent::Exited { instance_id, .. }
        | LaunchEvent::Failed { instance_id, .. } => instance_id.as_str(),
    }
}

#[derive(Clone)]
struct LaunchStreamKey(
    usize,
    Arc<Mutex<Option<mpsc::UnboundedReceiver<TaggedLaunchEvent>>>>,
);

impl std::hash::Hash for LaunchStreamKey {
    fn hash<H: std::hash::Hasher>(&self, state: &mut H) {
        self.0.hash(state);
    }
}

fn build_launch_stream(
    key: &LaunchStreamKey,
) -> iced::futures::stream::BoxStream<'static, Message> {
    let rx_opt = key.1.lock().ok().and_then(|mut g| g.take());
    Box::pin(iced::stream::channel(
        64,
        move |mut output: iced::futures::channel::mpsc::Sender<Message>| async move {
            if let Some(mut rx) = rx_opt {
                while let Some(first) = rx.recv().await {
                    let is_log = matches!(first.event, LaunchEvent::LogLine { .. });
                    let mut batch = vec![first];

                    if is_log {
                        let deadline = tokio::time::Instant::now() + Duration::from_millis(50);
                        while batch.len() < 128 {
                            match rx.try_recv() {
                                Ok(ev) => {
                                    let stop = !matches!(ev.event, LaunchEvent::LogLine { .. });
                                    batch.push(ev);
                                    if stop {
                                        break;
                                    }
                                }
                                Err(mpsc::error::TryRecvError::Empty) => {
                                    match tokio::time::timeout_at(deadline, rx.recv()).await {
                                        Ok(Some(ev)) => {
                                            let stop =
                                                !matches!(ev.event, LaunchEvent::LogLine { .. });
                                            batch.push(ev);
                                            if stop {
                                                break;
                                            }
                                        }
                                        Ok(None) | Err(_) => break,
                                    }
                                }
                                Err(mpsc::error::TryRecvError::Disconnected) => break,
                            }
                        }
                    } else {
                        while batch.len() < 64 {
                            match rx.try_recv() {
                                Ok(ev) => batch.push(ev),
                                Err(_) => break,
                            }
                        }
                    }

                    let _ = output.send(Message::LaunchStreamBatch(batch)).await;
                }
            }
            std::future::pending::<()>().await;
        },
    ))
}

#[cfg(target_os = "linux")]
#[derive(Clone)]
struct DndStreamKey(
    usize,
    Arc<Mutex<Option<mpsc::UnboundedReceiver<smithay_clipboard::WaylandDndEvent>>>>,
);

#[cfg(target_os = "linux")]
impl std::hash::Hash for DndStreamKey {
    fn hash<H: std::hash::Hasher>(&self, state: &mut H) {
        self.0.hash(state);
    }
}

#[cfg(target_os = "linux")]
fn build_dnd_stream(
    key: &DndStreamKey,
) -> iced::futures::stream::BoxStream<'static, Message> {
    let rx_opt = key.1.lock().ok().and_then(|mut g| g.take());
    Box::pin(iced::stream::channel(
        32,
        move |mut output: iced::futures::channel::mpsc::Sender<Message>| async move {
            if let Some(mut rx) = rx_opt {
                while let Some(ev) = rx.recv().await {
                    let _ = output.send(Message::WaylandDnd(ev)).await;
                }
            }
            std::future::pending::<()>().await;
        },
    ))
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::{Duration as ChronoDuration, Utc};
    use nl_auth::AccountKind;

    #[test]
    fn merge_refreshed_account_book_updates_fresher_metadata_and_flags_skin_change() {
        let old_exp = Utc::now() - ChronoDuration::hours(1);
        let new_exp = Utc::now() + ChronoDuration::hours(24);
        let used_now = Utc::now();

        let mut local_book = AccountBook {
            schema_version: 1,
            active_account_id: Some("other".to_string()),
            accounts: vec![Account {
                id: "ms-1".to_string(),
                username: "OldName".to_string(),
                kind: AccountKind::Microsoft,
                added_at: old_exp,
                last_used_at: None,
                skin_url: Some("https://textures.minecraft.net/old.png".to_string()),
                token_expires_at: Some(old_exp),
            }],
        };

        let disk_book = AccountBook {
            schema_version: 1,
            active_account_id: Some("ms-1".to_string()),
            accounts: vec![Account {
                id: "ms-1".to_string(),
                username: "NewName".to_string(),
                kind: AccountKind::Microsoft,
                added_at: old_exp,
                last_used_at: Some(used_now),
                skin_url: Some("https://textures.minecraft.net/new.png".to_string()),
                token_expires_at: Some(new_exp),
            }],
        };

        let refreshed = merge_refreshed_account_book(&mut local_book, &disk_book);
        assert_eq!(refreshed.len(), 1);
        assert_eq!(refreshed[0].id, "ms-1");
        assert_eq!(local_book.active_account_id.as_deref(), Some("other"));
        assert_eq!(local_book.accounts[0].username, "NewName");
        assert_eq!(
            local_book.accounts[0].skin_url.as_deref(),
            Some("https://textures.minecraft.net/new.png")
        );
        assert_eq!(local_book.accounts[0].token_expires_at, Some(new_exp));
        assert_eq!(local_book.accounts[0].last_used_at, Some(used_now));

        let stale_disk = AccountBook {
            schema_version: 1,
            active_account_id: Some("ms-1".to_string()),
            accounts: vec![Account {
                id: "ms-1".to_string(),
                username: "StaleName".to_string(),
                kind: AccountKind::Microsoft,
                added_at: old_exp,
                last_used_at: Some(used_now + ChronoDuration::seconds(5)),
                skin_url: Some("https://textures.minecraft.net/stale.png".to_string()),
                token_expires_at: Some(old_exp),
            }],
        };
        let stale_refreshed = merge_refreshed_account_book(&mut local_book, &stale_disk);
        assert!(stale_refreshed.is_empty());
        assert_eq!(local_book.accounts[0].username, "NewName");
        assert_eq!(local_book.accounts[0].token_expires_at, Some(new_exp));
    }
}
