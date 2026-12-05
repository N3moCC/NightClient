use fs2::FileExt;
use std::fs::{self, File, OpenOptions};
use std::path::{Path, PathBuf};
use thiserror::Error;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MojangOs {
    Linux,
    Windows,
    Osx,
}

impl MojangOs {
    pub fn as_mojang_str(self) -> &'static str {
        match self {
            MojangOs::Linux => "linux",
            MojangOs::Windows => "windows",
            MojangOs::Osx => "osx",
        }
    }

    pub fn as_adoptium_str(self) -> &'static str {
        match self {
            MojangOs::Linux => "linux",
            MojangOs::Windows => "windows",
            MojangOs::Osx => "mac",
        }
    }

    pub fn classpath_separator(self) -> &'static str {
        match self {
            MojangOs::Windows => ";",
            MojangOs::Linux | MojangOs::Osx => ":",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CpuArch {
    X86_64,
    Aarch64,
    X86,
}

impl CpuArch {
    pub fn as_adoptium_str(self) -> &'static str {
        match self {
            CpuArch::X86_64 => "x64",
            CpuArch::Aarch64 => "aarch64",
            CpuArch::X86 => "x32",
        }
    }

    pub fn as_mojang_arch(self) -> &'static str {
        match self {
            CpuArch::X86_64 => "x64",
            CpuArch::Aarch64 => "arm64",
            CpuArch::X86 => "x86",
        }
    }
}

pub fn current_mojang_os() -> MojangOs {
    #[cfg(target_os = "windows")]
    {
        MojangOs::Windows
    }
    #[cfg(target_os = "macos")]
    {
        MojangOs::Osx
    }
    #[cfg(not(any(target_os = "windows", target_os = "macos")))]
    {
        MojangOs::Linux
    }
}

pub fn current_arch() -> CpuArch {
    #[cfg(target_arch = "aarch64")]
    {
        CpuArch::Aarch64
    }
    #[cfg(target_arch = "x86")]
    {
        CpuArch::X86
    }
    #[cfg(not(any(target_arch = "aarch64", target_arch = "x86")))]
    {
        CpuArch::X86_64
    }
}

pub struct InstanceLock {
    _file: File,
}

impl InstanceLock {
    pub fn acquire(lock_path: &Path) -> std::io::Result<Option<Self>> {
        if let Some(parent) = lock_path.parent() {
            fs::create_dir_all(parent)?;
        }
        let file = OpenOptions::new()
            .create(true)
            .read(true)
            .write(true)
            .truncate(false)
            .open(lock_path)?;
        match file.try_lock_exclusive() {
            Ok(()) => Ok(Some(Self { _file: file })),
            Err(err) if is_lock_contended(&err) => Ok(None),
            Err(err) => Err(err),
        }
    }
}

fn is_lock_contended(err: &std::io::Error) -> bool {
    err.kind() == std::io::ErrorKind::WouldBlock
        || err
            .raw_os_error()
            .is_some_and(|code| Some(code) == fs2::lock_contended_error().raw_os_error())
}

#[derive(Debug, Error)]
#[error("insufficient disk space: need {needed_mb} MB, available {available_mb} MB")]
pub struct DiskSpaceError {
    pub needed_mb: u64,
    pub available_mb: u64,
}

pub fn available_disk_bytes(path: &Path) -> Option<u64> {
    let probe = if path.exists() {
        path.to_path_buf()
    } else {
        path.ancestors()
            .find(|a| a.exists())
            .map(Path::to_path_buf)?
    };
    fs2::available_space(&probe).ok()
}

pub fn check_disk_space(path: &Path, required_bytes: u64) -> Result<(), DiskSpaceError> {
    if required_bytes == 0 {
        return Ok(());
    }
    if let Some(avail) = available_disk_bytes(path)
        && avail < required_bytes
    {
        return Err(DiskSpaceError {
            needed_mb: required_bytes / (1024 * 1024),
            available_mb: avail / (1024 * 1024),
        });
    }
    Ok(())
}

pub fn total_memory_mb() -> u64 {
    #[cfg(target_os = "linux")]
    {
        if let Ok(content) = fs::read_to_string("/proc/meminfo")
            && let Some(total) = linux_memory_mb(&content, "MemTotal:").filter(|mb| *mb > 0)
        {
            return total;
        }
        8192
    }
    #[cfg(target_os = "macos")]
    {
        let mut cmd = std::process::Command::new("sysctl");
        cmd.args(["-n", "hw.memsize"]);
        if let Ok(out) = cmd.output()
            && let Ok(s) = String::from_utf8(out.stdout)
            && let Ok(bytes) = s.trim().parse::<u64>()
        {
            return bytes / (1024 * 1024);
        }
        8192
    }
    #[cfg(target_os = "windows")]
    {
        windows_memory_mb().map(|(total, _)| total).unwrap_or(8192)
    }
    #[cfg(not(any(target_os = "linux", target_os = "macos", target_os = "windows")))]
    {
        8192
    }
}

pub fn available_memory_mb() -> Option<u64> {
    #[cfg(target_os = "linux")]
    {
        let memory_info = fs::read_to_string("/proc/meminfo").ok()?;
        linux_memory_mb(&memory_info, "MemAvailable:")
    }
    #[cfg(target_os = "windows")]
    {
        windows_memory_mb().map(|(_, available)| available)
    }
    #[cfg(not(any(target_os = "linux", target_os = "windows")))]
    {
        None
    }
}

#[cfg(target_os = "linux")]
fn linux_memory_mb(memory_info: &str, field: &str) -> Option<u64> {
    let record = memory_info.lines().find_map(|line| line.strip_prefix(field))?;
    let mut fields = record.split_whitespace();
    let kb = fields.next()?.parse::<u64>().ok()?;
    (fields.next()? == "kB").then_some(kb / 1024)
}

#[cfg(target_os = "windows")]
fn windows_memory_mb() -> Option<(u64, u64)> {
    #[repr(C)]
    struct MemoryStatusEx {
        dw_length: u32,
        dw_memory_load: u32,
        ull_total_phys: u64,
        ull_avail_phys: u64,
        ull_total_page_file: u64,
        ull_avail_page_file: u64,
        ull_total_virtual: u64,
        ull_avail_virtual: u64,
        ull_avail_extended_virtual: u64,
    }
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn GlobalMemoryStatusEx(lp_buffer: *mut MemoryStatusEx) -> i32;
    }
    let mut st = MemoryStatusEx {
        dw_length: std::mem::size_of::<MemoryStatusEx>() as u32,
        dw_memory_load: 0,
        ull_total_phys: 0,
        ull_avail_phys: 0,
        ull_total_page_file: 0,
        ull_avail_page_file: 0,
        ull_total_virtual: 0,
        ull_avail_virtual: 0,
        ull_avail_extended_virtual: 0,
    };
    let ok = unsafe { GlobalMemoryStatusEx(&mut st) };
    (ok != 0 && st.ull_total_phys >= 1024 * 1024).then_some((
        st.ull_total_phys / (1024 * 1024),
        st.ull_avail_phys / (1024 * 1024),
    ))
}

#[cfg(any(
    target_os = "linux",
    target_os = "macos",
    target_os = "windows",
    test
))]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ClipboardImageFormat {
    Png,
    Jpeg,
    Webp,
    Gif,
    Bmp,
}

#[cfg(any(
    target_os = "linux",
    target_os = "macos",
    target_os = "windows",
    test
))]
impl ClipboardImageFormat {
    fn from_bytes(bytes: &[u8]) -> Option<Self> {
        if bytes.starts_with(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]) {
            Some(Self::Png)
        } else if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
            Some(Self::Jpeg)
        } else if bytes.len() >= 12 && bytes.starts_with(b"RIFF") && &bytes[8..12] == b"WEBP" {
            Some(Self::Webp)
        } else if bytes.starts_with(b"GIF87a") || bytes.starts_with(b"GIF89a") {
            Some(Self::Gif)
        } else if bytes.len() >= 14 && bytes.starts_with(b"BM") {
            Some(Self::Bmp)
        } else {
            None
        }
    }

    #[cfg(any(target_os = "linux", test))]
    fn mime_type(self) -> &'static str {
        match self {
            Self::Png => "image/png",
            Self::Jpeg => "image/jpeg",
            Self::Webp => "image/webp",
            Self::Gif => "image/gif",
            Self::Bmp => "image/bmp",
        }
    }
}

#[cfg(any(target_os = "macos", target_os = "windows", test))]
fn detect_image_format_from_file(path: &Path) -> Result<ClipboardImageFormat, String> {
    use std::io::Read;

    let mut file = File::open(path).map_err(|e| e.to_string())?;
    let mut header = [0u8; 16];
    let mut read_len = 0;
    while read_len < header.len() {
        match file.read(&mut header[read_len..]) {
            Ok(0) => break,
            Ok(n) => read_len += n,
            Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(e.to_string()),
        }
    }
    ClipboardImageFormat::from_bytes(&header[..read_len])
        .ok_or_else(|| format!("Unsupported image format: {}", path.display()))
}

pub fn copy_image_to_clipboard(image_path: &Path) -> Result<(), String> {
    if !image_path.is_file() {
        return Err(format!("Image not found: {}", image_path.display()));
    }
    #[cfg(target_os = "linux")]
    {
        use std::io::Write;
        use std::process::{Command, Stdio};
        use std::time::{Duration, Instant};

        let bytes = fs::read(image_path).map_err(|e| e.to_string())?;
        let format = ClipboardImageFormat::from_bytes(&bytes)
            .ok_or_else(|| format!("Unsupported image format: {}", image_path.display()))?;
        let mime = format.mime_type();

        if std::env::var("WAYLAND_DISPLAY").is_ok()
            && let Ok(mut child) = Command::new("wl-copy")
                .args(["--type", mime])
                .stdin(Stdio::piped())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .spawn()
        {
            if let Some(mut stdin) = child.stdin.take() {
                let _ = stdin.write_all(&bytes);
            }
            let deadline = Instant::now() + Duration::from_secs(2);
            loop {
                match child.try_wait() {
                    Ok(Some(status)) => {
                        if status.success() {
                            return Ok(());
                        }
                        break;
                    }
                    Ok(None) => {
                        if Instant::now() >= deadline {
                            return Ok(());
                        }
                        std::thread::sleep(Duration::from_millis(15));
                    }
                    Err(_) => break,
                }
            }
        }
        let xclip_path =
            fs::canonicalize(image_path).unwrap_or_else(|_| image_path.to_path_buf());
        let status = Command::new("xclip")
            .args(["-selection", "clipboard", "-t", mime, "-i"])
            .arg(xclip_path)
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status()
            .map_err(|_| "Install wl-copy (Wayland) or xclip (X11) to copy images".to_string())?;
        if status.success() {
            Ok(())
        } else {
            Err("Clipboard command failed".to_string())
        }
    }
    #[cfg(target_os = "macos")]
    {
        const MACOS_COPY_PNG_SCRIPT: &str = "\
use framework \"Foundation\"
use framework \"AppKit\"
set env to current application's NSProcessInfo's processInfo()'s environment()
set imagePath to env's objectForKey:\"NL_CLIPBOARD_IMAGE_PATH\"
if imagePath is missing value then error \"Missing image path\"
set pngData to current application's NSData's dataWithContentsOfFile:imagePath
if pngData is missing value then error \"Failed to read image\"
set itemObj to current application's NSPasteboardItem's alloc()'s init()
if not ((itemObj's setData:pngData forType:\"public.png\") as boolean) then error \"Failed to prepare clipboard data\"
set pb to current application's NSPasteboard's generalPasteboard()
pb's clearContents()
if not ((pb's writeObjects:{itemObj}) as boolean) then error \"Failed to write clipboard\"";

        const MACOS_COPY_CONVERT_TO_PNG_SCRIPT: &str = "\
use framework \"Foundation\"
use framework \"AppKit\"
set env to current application's NSProcessInfo's processInfo()'s environment()
set imagePath to env's objectForKey:\"NL_CLIPBOARD_IMAGE_PATH\"
if imagePath is missing value then error \"Missing image path\"
set img to current application's NSImage's alloc()'s initWithContentsOfFile:imagePath
if img is missing value then error \"Failed to load image\"
set tiffData to img's TIFFRepresentation()
if tiffData is missing value then error \"Failed to convert image\"
set rep to current application's NSBitmapImageRep's imageRepWithData:tiffData
if rep is missing value then error \"Failed to decode bitmap\"
set pngData to rep's representationUsingType:4 |properties|:(current application's NSDictionary's dictionary())
if pngData is missing value then error \"Failed to encode PNG\"
set itemObj to current application's NSPasteboardItem's alloc()'s init()
if not ((itemObj's setData:pngData forType:\"public.png\") as boolean) then error \"Failed to prepare clipboard data\"
set pb to current application's NSPasteboard's generalPasteboard()
pb's clearContents()
if not ((pb's writeObjects:{itemObj}) as boolean) then error \"Failed to write clipboard\"";

        let format = detect_image_format_from_file(image_path)?;
        let canonical_path =
            fs::canonicalize(image_path).unwrap_or_else(|_| image_path.to_path_buf());
        let script = match format {
            ClipboardImageFormat::Png => MACOS_COPY_PNG_SCRIPT,
            ClipboardImageFormat::Jpeg
            | ClipboardImageFormat::Webp
            | ClipboardImageFormat::Gif
            | ClipboardImageFormat::Bmp => MACOS_COPY_CONVERT_TO_PNG_SCRIPT,
        };
        let status = std::process::Command::new("osascript")
            .env("NL_CLIPBOARD_IMAGE_PATH", canonical_path)
            .args(["-e", script])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status()
            .map_err(|e| e.to_string())?;
        if status.success() {
            Ok(())
        } else {
            Err("osascript clipboard copy failed".to_string())
        }
    }
    #[cfg(target_os = "windows")]
    {
        const WINDOWS_COPY_GDI_SCRIPT: &str = "\
            $ErrorActionPreference = 'Stop'; \
            Add-Type -AssemblyName System.Windows.Forms; \
            Add-Type -AssemblyName System.Drawing; \
            $img = [System.Drawing.Image]::FromFile($env:NL_CLIPBOARD_IMAGE_PATH); \
            try { [System.Windows.Forms.Clipboard]::SetImage($img) } finally { $img.Dispose() }";
        const WINDOWS_COPY_WEBP_SCRIPT: &str = "\
            $ErrorActionPreference = 'Stop'; \
            Add-Type -AssemblyName WindowsBase; \
            Add-Type -AssemblyName PresentationCore; \
            $fs = [System.IO.File]::OpenRead($env:NL_CLIPBOARD_IMAGE_PATH); \
            try { \
                $dec = [System.Windows.Media.Imaging.BitmapDecoder]::Create(\
                    $fs, \
                    [System.Windows.Media.Imaging.BitmapCreateOptions]::PreservePixelFormat, \
                    [System.Windows.Media.Imaging.BitmapCacheOption]::OnLoad\
                ); \
                $frame = $dec.Frames[0]; \
                $frame.Freeze(); \
                [System.Windows.Clipboard]::SetImage($frame); \
                [System.Windows.Clipboard]::Flush() \
            } finally { $fs.Dispose() }";

        let format = detect_image_format_from_file(image_path)?;
        let script = match format {
            ClipboardImageFormat::Png
            | ClipboardImageFormat::Jpeg
            | ClipboardImageFormat::Gif
            | ClipboardImageFormat::Bmp => WINDOWS_COPY_GDI_SCRIPT,
            ClipboardImageFormat::Webp => WINDOWS_COPY_WEBP_SCRIPT,
        };
        let mut cmd = std::process::Command::new("powershell");
        crate::process::configure_background_command(&mut cmd);
        let status = cmd
            .env("NL_CLIPBOARD_IMAGE_PATH", image_path)
            .args(["-NoProfile", "-STA", "-Command", script])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status()
            .map_err(|e| e.to_string())?;
        if status.success() {
            Ok(())
        } else {
            Err("Windows clipboard copy failed".to_string())
        }
    }
    #[cfg(not(any(target_os = "linux", target_os = "macos", target_os = "windows")))]
    {
        Err("Clipboard image copy unsupported on this platform".to_string())
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DeepLink {
    LaunchInstance(String),
    JoinServer(String),
    InstallTheme(String),
}

pub fn parse_deep_link(uri: &str) -> Option<DeepLink> {
    let rest = uri.strip_prefix("nightclient://")?;
    let (action, payload) = rest.split_once('/')?;
    let payload = payload.trim();
    if payload.is_empty() {
        return None;
    }
    match action {
        "launch" => Some(DeepLink::LaunchInstance(payload.to_string())),
        "join" => Some(DeepLink::JoinServer(payload.to_string())),
        "theme" => Some(DeepLink::InstallTheme(payload.to_string())),
        _ => None,
    }
}

pub const LINUX_APP_ID: &str = "dev.nightclient.launcher";

#[cfg(any(target_os = "linux", test))]
fn escape_desktop_exec_arg(arg: &str) -> String {
    let mut out = String::with_capacity(arg.len());
    for ch in arg.chars() {
        match ch {
            '\\' => out.push_str(r"\\\\"),
            '"' => out.push_str(r#"\\""#),
            '`' => out.push_str(r"\\`"),
            '$' => out.push_str(r"\\$"),
            '%' => out.push_str("%%"),
            '\n' => out.push_str(r"\n"),
            '\r' => out.push_str(r"\r"),
            '\t' => out.push_str(r"\t"),
            _ => out.push(ch),
        }
    }
    out
}

#[cfg(any(target_os = "macos", all(unix, test)))]
fn replace_symlink(target: &Path, link: &Path) -> std::io::Result<()> {
    if fs::symlink_metadata(link).is_ok()
        && let Err(err) = fs::remove_file(link)
        && err.kind() != std::io::ErrorKind::NotFound
    {
        return Err(err);
    }
    std::os::unix::fs::symlink(target, link)
}

pub fn install_app_shortcut(
    binary_path: &Path,
    icon_png_bytes: &[u8],
) -> Result<PathBuf, String> {
    #[cfg(target_os = "linux")]
    {
        let home = std::env::var("HOME").map_err(|_| "HOME not set".to_string())?;
        let base = PathBuf::from(home).join(".local/share");
        let hicolor_root = base.join("icons/hicolor");
        let icon_dir = hicolor_root.join("256x256/apps");
        let app_dir = base.join("applications");
        fs::create_dir_all(&icon_dir).map_err(|e| e.to_string())?;
        fs::create_dir_all(&app_dir).map_err(|e| e.to_string())?;

        let icon_path = icon_dir.join(format!("{LINUX_APP_ID}.png"));
        let needs_icon = fs::metadata(&icon_path)
            .map(|m| m.len() != icon_png_bytes.len() as u64)
            .unwrap_or(true);
        if needs_icon {
            fs::write(&icon_path, icon_png_bytes).map_err(|e| e.to_string())?;
        }

        let legacy_desktop = app_dir.join("nightclient-launcher.desktop");
        if legacy_desktop.is_file() {
            let _ = fs::remove_file(&legacy_desktop);
        }

        let desktop_path = app_dir.join(format!("{LINUX_APP_ID}.desktop"));
        let exec_bin = escape_desktop_exec_arg(&binary_path.to_string_lossy());
        let content = format!(
            "[Desktop Entry]\n\
             Type=Application\n\
             Name=NightClient Launcher\n\
             Comment=Minecraft instance launcher with integrated NightClient visuals\n\
             Exec=\"{exec_bin}\" %u\n\
             Icon={LINUX_APP_ID}\n\
             Categories=Game;\n\
             Terminal=false\n\
             StartupNotify=true\n\
             StartupWMClass={LINUX_APP_ID}\n\
             MimeType=x-scheme-handler/nightclient;\n"
        );
        let existing = fs::read_to_string(&desktop_path).unwrap_or_default();
        if existing != content {
            fs::write(&desktop_path, content).map_err(|e| e.to_string())?;
        }

        if needs_icon || existing.is_empty() {
            let _ = std::thread::Builder::new()
                .name("desktop-cache-refresh".into())
                .spawn(move || {
                    let _ = std::process::Command::new("gtk-update-icon-cache")
                        .args(["-q", "-t", "-f"])
                        .arg(hicolor_root)
                        .stdin(std::process::Stdio::null())
                        .stdout(std::process::Stdio::null())
                        .stderr(std::process::Stdio::null())
                        .status();
                    let _ = std::process::Command::new("update-desktop-database")
                        .arg("-q")
                        .arg(app_dir)
                        .stdin(std::process::Stdio::null())
                        .stdout(std::process::Stdio::null())
                        .stderr(std::process::Stdio::null())
                        .status();
                });
        }
        Ok(desktop_path)
    }
    #[cfg(target_os = "windows")]
    {
        const WINDOWS_SHORTCUT_SCRIPT: &str = "\
            $ErrorActionPreference = 'Stop'; \
            $ws = New-Object -ComObject WScript.Shell; \
            $s = $ws.CreateShortcut($env:NL_SHORTCUT_LNK); \
            $s.TargetPath = $env:NL_SHORTCUT_EXE; \
            if ($env:NL_SHORTCUT_WORKDIR) { $s.WorkingDirectory = $env:NL_SHORTCUT_WORKDIR }; \
            $s.IconLocation = ([string]$env:NL_SHORTCUT_EXE + ',0'); \
            $s.Description = 'NightClient Launcher'; \
            $s.Save()";

        let _ = icon_png_bytes;
        let appdata = std::env::var("APPDATA").map_err(|_| "APPDATA not set".to_string())?;
        let programs = PathBuf::from(appdata)
            .join("Microsoft")
            .join("Windows")
            .join("Start Menu")
            .join("Programs");
        fs::create_dir_all(&programs).map_err(|e| e.to_string())?;
        let lnk_path = programs.join("NightClient Launcher.lnk");
        let mut cmd = std::process::Command::new("powershell");
        crate::process::configure_background_command(&mut cmd);
        cmd.env("NL_SHORTCUT_LNK", &lnk_path)
            .env("NL_SHORTCUT_EXE", binary_path);
        if let Some(work_dir) = binary_path
            .parent()
            .filter(|p| !p.as_os_str().is_empty())
        {
            cmd.env("NL_SHORTCUT_WORKDIR", work_dir);
        } else {
            cmd.env_remove("NL_SHORTCUT_WORKDIR");
        }
        let status = cmd
            .args(["-NoProfile", "-Command", WINDOWS_SHORTCUT_SCRIPT])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status()
            .map_err(|e| e.to_string())?;
        if status.success() {
            Ok(lnk_path)
        } else {
            Err("Failed to create Windows Start Menu shortcut".to_string())
        }
    }
    #[cfg(target_os = "macos")]
    {
        let _ = icon_png_bytes;
        let home = std::env::var("HOME").map_err(|_| "HOME not set".to_string())?;
        let apps = PathBuf::from(home).join("Applications");
        fs::create_dir_all(&apps).map_err(|e| e.to_string())?;
        let link = apps.join("NightClient Launcher");
        replace_symlink(binary_path, &link).map_err(|e| e.to_string())?;
        Ok(link)
    }
    #[cfg(not(any(target_os = "linux", target_os = "windows", target_os = "macos")))]
    {
        let _ = (binary_path, icon_png_bytes);
        Err("Shortcut installation is unsupported on this OS".to_string())
    }
}

pub fn ensure_linux_desktop_integration(binary_path: &Path, icon_png_bytes: &[u8]) {
    #[cfg(target_os = "linux")]
    {
        let _ = install_app_shortcut(binary_path, icon_png_bytes);
    }
    #[cfg(not(target_os = "linux"))]
    {
        let _ = (binary_path, icon_png_bytes);
    }
}

pub fn install_linux_desktop_entry(
    binary_path: &Path,
    icon_png_bytes: &[u8],
) -> Result<PathBuf, String> {
    install_app_shortcut(binary_path, icon_png_bytes)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[cfg(target_os = "linux")]
    #[test]
    fn parses_available_memory_without_using_swap_or_free_pages() {
        let info = "MemTotal: 16384000 kB\nMemFree: 12800 kB\nMemAvailable: 3145728 kB\nSwapFree: 4194304 kB";
        assert_eq!(linux_memory_mb(info, "MemTotal:"), Some(16000));
        assert_eq!(linux_memory_mb(info, "MemAvailable:"), Some(3072));
        assert_eq!(linux_memory_mb("MemFree: 12800 kB", "MemAvailable:"), None);
        assert_eq!(linux_memory_mb("MemAvailable: 256 MB", "MemAvailable:"), None);
    }

    #[test]
    fn parses_deep_links() {
        assert_eq!(
            parse_deep_link("nightclient://join/mc.holyworld.ru"),
            Some(DeepLink::JoinServer("mc.holyworld.ru".into()))
        );
        assert_eq!(
            parse_deep_link("nightclient://launch/pvp-1.21.4"),
            Some(DeepLink::LaunchInstance("pvp-1.21.4".into()))
        );
        assert_eq!(parse_deep_link("https://example.com"), None);
    }

    #[test]
    fn single_instance_lock_prevents_second_acquire() {
        let dir = tempfile::tempdir().unwrap();
        let lock_path = dir.path().join("launcher.lock");
        let first = InstanceLock::acquire(&lock_path).unwrap();
        assert!(first.is_some());
        let second = InstanceLock::acquire(&lock_path).unwrap();
        assert!(second.is_none());
        drop(first);
        let third = InstanceLock::acquire(&lock_path).unwrap();
        assert!(third.is_some());
    }

    #[test]
    fn lock_contention_distinguishes_non_contention_errors() {
        assert!(is_lock_contended(&fs2::lock_contended_error()));
        assert!(is_lock_contended(&std::io::Error::from(
            std::io::ErrorKind::WouldBlock,
        )));
        assert!(!is_lock_contended(&std::io::Error::from(
            std::io::ErrorKind::Unsupported,
        )));
        assert!(!is_lock_contended(&std::io::Error::from(
            std::io::ErrorKind::PermissionDenied,
        )));
        #[cfg(unix)]
        {
            for errno in [libc::EOPNOTSUPP, libc::ENOLCK, libc::ENOSYS, libc::EINVAL] {
                assert!(!is_lock_contended(&std::io::Error::from_raw_os_error(
                    errno,
                )));
            }
        }
    }

    #[test]
    fn detects_clipboard_image_formats_from_magic_bytes() {
        assert_eq!(
            ClipboardImageFormat::from_bytes(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]),
            Some(ClipboardImageFormat::Png)
        );
        assert_eq!(
            ClipboardImageFormat::from_bytes(&[0xFF, 0xD8, 0xFF, 0xE0]),
            Some(ClipboardImageFormat::Jpeg)
        );
        assert_eq!(
            ClipboardImageFormat::from_bytes(b"RIFF\x24\x00\x00\x00WEBPVP8 "),
            Some(ClipboardImageFormat::Webp)
        );
        assert_eq!(
            ClipboardImageFormat::from_bytes(b"GIF89a\x01\x00"),
            Some(ClipboardImageFormat::Gif)
        );
        assert_eq!(
            ClipboardImageFormat::from_bytes(
                b"BM\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00"
            ),
            Some(ClipboardImageFormat::Bmp)
        );
        assert_eq!(ClipboardImageFormat::from_bytes(b"not an image"), None);

        assert_eq!(ClipboardImageFormat::Png.mime_type(), "image/png");
        assert_eq!(ClipboardImageFormat::Jpeg.mime_type(), "image/jpeg");
        assert_eq!(ClipboardImageFormat::Webp.mime_type(), "image/webp");
        assert_eq!(ClipboardImageFormat::Gif.mime_type(), "image/gif");
        assert_eq!(ClipboardImageFormat::Bmp.mime_type(), "image/bmp");

        let dir = tempfile::tempdir().unwrap();
        let jpg_path = dir.path().join("shot.jpg");
        fs::write(&jpg_path, [0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10]).unwrap();
        assert_eq!(
            detect_image_format_from_file(&jpg_path).unwrap(),
            ClipboardImageFormat::Jpeg
        );
        let bad_path = dir.path().join("bad.png");
        fs::write(&bad_path, b"not png").unwrap();
        assert!(detect_image_format_from_file(&bad_path).is_err());
    }

    #[test]
    fn escapes_desktop_exec_arguments() {
        assert_eq!(
            escape_desktop_exec_arg("/usr/local/bin/nightclient"),
            "/usr/local/bin/nightclient"
        );
        assert_eq!(
            escape_desktop_exec_arg("/opt/100% $app/\"my`bin\"\\run"),
            r#"/opt/100%% \\$app/\\"my\\`bin\\"\\\\run"#
        );
        assert_eq!(
            escape_desktop_exec_arg("/tmp/a\nb\rc\td"),
            r"/tmp/a\nb\rc\td"
        );
    }

    #[cfg(unix)]
    #[test]
    fn replace_symlink_overwrites_dangling_symlink() {
        let dir = tempfile::tempdir().unwrap();
        let old_target = dir.path().join("missing-old-binary");
        let new_target = dir.path().join("new-binary");
        fs::write(&new_target, b"bin").unwrap();
        let link = dir.path().join("NightClient Launcher");

        std::os::unix::fs::symlink(old_target, &link).unwrap();
        assert!(!link.exists());
        assert!(fs::symlink_metadata(&link).is_ok());

        replace_symlink(&new_target, &link).unwrap();
        assert_eq!(fs::read_link(&link).unwrap(), new_target);
    }
}
